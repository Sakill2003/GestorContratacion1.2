package co.gov.cnsc.gestor;

import java.io.*;
import java.security.*;
import java.math.*;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import static co.gov.cnsc.gestor.Gestor.*;

@Service
class Planeacion {
 final JdbcTemplate db;
 final ObjectMapper json;
 final JsonNode catalogo,clasificadores;
 Planeacion(JdbcTemplate db,ObjectMapper json)throws IOException{
  this.db=db; this.json=json;
  catalogo=leer("catalogo.json");clasificadores=leer("clasificadores.json");
 }
 JsonNode leer(String nombre)throws IOException{
  try(var f=new ClassPathResource(nombre).getInputStream()){return json.readTree(f);}
 }
 String serializar(Object o){try{return json.writeValueAsString(o);}catch(IOException e){throw new IllegalArgumentException("El registro no se puede procesar.");}}
 Map<String,Object> mapa(Object o){try{return json.readValue(o.toString(),new TypeReference<>(){});}catch(IOException e){throw new IllegalStateException(e);}}
 static String claveArea(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}","").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]","");}
 boolean corresponde(String nombre,String codigo){
  for(var a:catalogo.path("areas"))if(codigo.equals(a.path("codigo").asText()))
   for(var alias:a.path("alias"))if(claveArea(alias.asText()).equals(claveArea(nombre)))return true;
  return false;
 }
 static String sha(byte[] bytes){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
  catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
 static void anio(int y){validar(y>=2026&&y<=2100,"Seleccione una vigencia entre 2026 y 2100.");}
 static void conflicto(boolean ok){if(!ok)throw new ResponseStatusException(HttpStatus.CONFLICT,"El registro cambió. Actualice la bandeja.");}
 void bloquear(int y){anio(y);db.queryForList("select pg_advisory_xact_lock(75004,?)",y);}
 record Escenario(int vigencia,int base,BigDecimal incremento,String referencia,boolean definido,List<Map<String,Object>> tarifas){}
 Escenario escenario(int y){
  anio(y);var res=db.queryForList("select * from escenario where vigencia=?",y);
  var e=res.isEmpty()?null:res.getFirst();
  int base=e==null?db.queryForObject("select max(vigencia) from tabla where vigencia<=?",Integer.class,y):(Integer)e.get("base");
  return new Escenario(y,base,e==null?BigDecimal.ZERO:(BigDecimal)e.get("incremento"),e==null?"":texto(e,"referencia"),e!=null,
    db.queryForList("select * from tarifa where vigencia=? order by codigo",base));
 }
 static BigDecimal monto(Object val){
  try{var n=new BigDecimal(String.valueOf(val));if(n.scale()>=-15&&n.scale()<=10&&n.precision()<=24)return n;}
  catch(NumberFormatException ignored){}
  throw new IllegalArgumentException("Revise los valores numéricos.");
 }
 void configurar(int y,Actor u,Map<String,Object> d){
  u.admin();bloquear(y);var anterior=escenario(y);
  validar(anterior.base()!=y,"La tabla de esta vigencia ya está registrada.");
  String modo=texto(d,"modo"), ref=texto(d,"referencia");
  validar(ref.length()>=5&&ref.length()<=500,"Registre el acto de adopción o el soporte de la proyección.");
  var tasa=BigDecimal.ZERO;int base=y;
  if(modo.equals("PROYECCION")){
   base=anterior.base();
   tasa=monto(d.get("incremento")).stripTrailingZeros();
   validar(tasa.signum()>=0&&tasa.compareTo(BigDecimal.valueOf(100))<0&&tasa.scale()<=6,"Revise el incremento. Use hasta cuatro decimales porcentuales.");
  }else{
   validar(modo.equals("TABLA")&&d.get("tarifas") instanceof List<?>,"Revise el tipo de tabla.");
   var tarifas=(List<?>)d.get("tarifas"); validar(!tarifas.isEmpty()&&tarifas.size()<=200,"Se requiere un conjunto de perfiles.");
   db.update("insert into tabla(vigencia,fuente,autor) values(?,?,?)",y,ref,u.usuario());
   for(Object o:tarifas){
    validar(o instanceof Map,"Perfil incompleto.");
    var r=json.convertValue(o,new TypeReference<Map<String,Object>>(){});
    var cod=texto(r,"codigo").toUpperCase(Locale.ROOT);var tarifa=monto(r.get("mensual")).stripTrailingZeros();
    validar(cod.matches("[A-Z0-9_.-]{1,15}")&&!texto(r,"perfil").isBlank()&&tarifa.signum()>0&&tarifa.scale()<=0&&tarifa.precision()-tarifa.scale()<=13,"Verifique el código, el perfil y el valor bruto en pesos enteros.");
    db.update("insert into tarifa values (?,?,?,?,?,?,?)",y,cod,texto(r,"perfil"),tarifa.longValueExact(),ref,texto(r,"formacion"),texto(r,"experiencia"));
   }
  }
  db.update("insert into escenario values (?,?,?,?) on conflict(vigencia) do update set base=excluded.base,incremento=excluded.incremento,referencia=excluded.referencia",y,base,tasa,ref);
  db.update("insert into bitacora(usuario,accion,referencia,detalle) values (?,?,?,?::jsonb)",u.usuario(),modo,y+" · "+ref,serializar(Map.of("base",base,"incremento",tasa)));
  var nuevo=escenario(y);
  for(var r:db.queryForList("select id,revision,datos,estado from necesidad where vigencia=? and tipo='PERSONAL' and estado<>'ARCHIVADA' for update",y)){
   var previo=mapa(r.get("datos"));var ficha=evaluar(previo,nuevo);
   ficha.put("nota","Cambió la referencia de honorarios. Revise perfil, importe y distribución antes de enviar.");
   String estado="BORRADOR".equals(r.get("estado"))?"BORRADOR":"DEVUELTA";
   actualizar(u,(Long)r.get("id"),(Integer)r.get("revision"),estado,ficha,"RECALCULO");
  }
 }
 static final List<String> TEXTOS=List.of("fecha","tipo","gasto","rubro","idPaa","idAnterior","objeto","unidad","perfil","actividad","producto","proyecto","concepto","contratista","observaciones");
 static final List<String> NUMEROS=List.of("item","mes","duracion","mensual","actual","futura","directo","indirecto","prioridad");
 @SuppressWarnings("unchecked")
 Map<String,Object> evaluar(Map<String,Object> d,Escenario e){
  Map<String,Object> f=new LinkedHashMap<>();
  for(String k:TEXTOS){
   String s=texto(d,k);
   validar(s.length()<=32767 && !s.contains("\0"),"Campo inválido o demasiado largo.");
   f.put(k,s);
  }
  for(String k:NUMEROS)if(!texto(d,k).isEmpty())f.put(k,monto(d.get(k)));
  if(!"PERSONAL".equals(f.get("tipo")))f.put("perfil","");
  f.putAll(Calculo.evaluar(f,e.definido()?e.tarifas():List.of(),e.vigencia(),e.incremento()));
  var errores=new ArrayList<>((List<String>)f.get("errores"));
  var avisos=new ArrayList<>((List<String>)f.get("alertas"));
  if("PERSONAL".equals(f.get("tipo"))){
   f.put("base",e.definido()?e.base():null);f.put("incremento",e.incremento());f.put("fuente",e.referencia());
  }
  try{LocalDate.parse(texto(f,"fecha"));}catch(Exception ex){errores.add("Indique la fecha de elaboración.");}
  for(String k:List.of("actual","futura","total","directo","indirecto","mensual")){
   if(f.get(k)==null) continue;
   var v=monto(f.get(k));
   if(v.stripTrailingZeros().scale()>0 || v.signum()<0 || v.compareTo(new BigDecimal("9007199254740991"))>0)
    errores.add("Revise "+k+". Para enviar se requieren pesos enteros no negativos.");
  }
  if(texto(f,"objeto").isBlank())errores.add("Describa el objeto.");
  if(texto(f,"rubro").isBlank())errores.add("Indique el rubro.");
  if(texto(f,"concepto").isBlank())errores.add("Indique el concepto del gasto.");
  if(!Set.of("INVERSION","FUNCIONAMIENTO").contains(texto(f,"gasto")))errores.add("Seleccione la clase de gasto.");
  if("INVERSION".equals(f.get("gasto"))&&List.of("actividad","producto","proyecto").stream().anyMatch(k->texto(f,k).isBlank()))
   errores.add("La inversión requiere actividad, producto y proyecto.");
  if(f.get("prioridad")==null||!texto(f,"prioridad").matches("[1-9][0-9]{0,5}"))errores.add("Asigne un orden de prioridad positivo.");
  if(f.get("item")!=null&&!texto(f,"item").matches("[1-9][0-9]{0,8}"))errores.add("Revise la numeración del ítem.");
  if("PERSONAL".equals(f.get("tipo"))&&monto(f.get("mensual")).remainder(BigDecimal.valueOf(1000)).signum()!=0)
    avisos.add("K redondea al millar superior antes de multiplicar. I conserva la tarifa exacta.");
  f.put("errores",errores);f.put("alertas",avisos);return f;
 }
 Map<String,Object> presentar(Map<String,Object> r){
  var f=mapa(r.remove("datos"));f.putAll(r);
  if(f.get("original")!=null)f.put("original",mapa(f.get("original")));
  return f;
 }
 List<Map<String,Object>> listar(Actor u,int y, boolean propuesta){
  return listarFilas(y,u.area(),!u.enlace(),propuesta);
 }
 // El cálculo de la huella institucional debe usar las mismas filas para todas las áreas.
 List<Map<String,Object>> listarParaCuadre(int y){return listarFilas(y,null,true,false);}
 private List<Map<String,Object>> listarFilas(int y,String area,boolean todas,boolean propuesta){
  anio(y);var filas=db.queryForList("""
    select n.id,n.vigencia,n.area,a.legado,n.revision,n.estado,n.lote,n.fila,n.datos,n.actualizado
    from necesidad n join area a on n.area=a.codigo where n.vigencia=? and (n.area=? or ?)
    and (not ? or n.estado='PRIORIZADA') order by n.area, n.actualizado desc,n.id desc
    """,y,area,todas,propuesta);
  return filas.stream().map(this::presentar).toList();
 }
 Map<String,Object> una(Actor u,long id){
  var l=db.queryForList("select id,vigencia,area,revision,estado,lote,fila,datos,original from necesidad where id=? and (area=? or ?)",id,u.area(),!u.enlace());
  permiso(!l.isEmpty());return presentar(l.getFirst());
 }
 long alta(Actor u,int y,Map<String,Object> ficha,Long lote,Map<String,Object> original,String huella){
  permiso(u.enlace());
  long id=db.queryForObject("insert into necesidad(area,vigencia,datos,lote,fila,original,huella) values (?,?,?::jsonb,?,?,?::jsonb,?) returning id",Long.class,
    u.area(),y,serializar(ficha),lote,original==null?null:original.get("fila"),original==null?null:serializar(original),huella);
  evento(u,id,1,"BORRADOR",ficha,lote==null?"CREAR":"IMPORTAR");return id;
 }
 void actualizar(Actor u,long id,int rev,String estado,Map<String,Object> ficha,String accion){
  conflicto(db.update("update necesidad set datos=?::jsonb,estado=?,revision=revision+1,actualizado=now() where id=? and revision=?",serializar(ficha),estado,id,rev)==1);
  evento(u,id,rev+1,estado,ficha,accion);
 }
 void evento(Actor u,long id,int rev,String estado,Map<String,Object> ficha,String accion){
  db.update("insert into bitacora(usuario,accion,referencia,necesidad,revision,detalle) values(?,?,?,?,?,?::jsonb)",u.usuario(),accion,estado,id,rev,serializar(ficha));
 }
}
