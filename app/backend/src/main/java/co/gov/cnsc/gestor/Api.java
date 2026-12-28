package co.gov.cnsc.gestor;

import java.io.*;
import java.math.BigDecimal;
import java.security.Principal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;

@RestController
@RequestMapping("/api")
class Api {
 final Planeacion s;
 final Gestor auth;
 final JdbcTemplate db;
 Api(Planeacion s,Gestor auth){this.s=s;this.auth=auth;this.db=s.db;}
 @GetMapping("/{y}/contexto") Map<String,Object> contexto(Principal p,@PathVariable int y){
  var u=auth.actor(p);anio(y);if(u.rol().equals("CANDIDATO"))return Map.of("vigencia",y,"areas",List.of(),"rol",u.rol());var e=s.escenario(y);
  var m=new LinkedHashMap<String,Object>();
  m.put("rol",u.rol());m.put("area",u.area());m.put("vigencia",y);m.put("base",e.base());
  m.put("tarifas",e.tarifas());m.put("escenario",e.definido()?Map.of("vigencia",y,"base",e.base(),"incremento",e.incremento(),"referencia",e.referencia()):null);
  m.put("areas",db.queryForList("select codigo,nombre,sigla,legado from area order by codigo"));
  m.put("clasificadores",s.clasificadores);
  return m;
 }
 @PostMapping("/{y}/referencia") @Transactional void tarifas(Principal p,@PathVariable int y,@RequestBody Map<String,Object> d){s.configurar(y,auth.actor(p),d);}
 Actor operativo(Principal p){var u=auth.actor(p);permiso(u.enlace()||u.concilia()||u.rol().equals("CONSOLIDADOR"));return u;}
 @PostMapping("/{y}/calcular") Map<String,Object> calcular(Principal p,@PathVariable int y,@RequestBody Map<String,Object> d){operativo(p);return s.evaluar(d,s.escenario(y));}
 @GetMapping("/{y}/necesidades") List<Map<String,Object>> lista(Principal p,@PathVariable int y){return s.listar(operativo(p),y,false);}
 @GetMapping("/necesidad/{id}") Map<String,Object> detalle(Principal p,@PathVariable long id){
  var f=s.una(operativo(p),id);
  f.put("historia",db.queryForList("select instante,usuario,accion,referencia,revision,detalle->>'nota' as nota,detalle->>'total' as total from bitacora where necesidad=? order by revision desc",id));
  return f;
 }
 @PostMapping("/{y}/guardar") @Transactional Map<String,Object> guardar(Principal p,@PathVariable int y,@RequestBody Map<String,Object> d){
  var u=operativo(p);permiso(u.enlace());s.bloquear(y);
  if(texto(d,"tipo").isBlank()&&(!texto(d,"actual").isBlank()||!texto(d,"futura").isBlank()))validar(false,"Clasifique la necesidad antes de guardar para conservar K y L.");
  var f=s.evaluar(d,s.escenario(y));
  long id;
  if(texto(d,"id").isBlank()){
    id=s.alta(u,y,f,null,null,null);
  }else{
    id=Long.parseLong(texto(d,"id"));var r=s.una(u,id);
    u.areaPropia(texto(r,"area"));conflicto(r.get("vigencia").equals(y)&&texto(r,"revision").equals(texto(d,"revision")));
    permiso(Set.of("BORRADOR","DEVUELTA").contains(r.get("estado")));
    s.actualizar(u,id,(Integer)r.get("revision"),"BORRADOR",f,"EDITAR");
  }
  return s.una(u,id);
 }
 @PostMapping("/necesidad/{id}/accion") @Transactional void actuar(Principal p,@PathVariable long id,@RequestBody Map<String,Object> d){
  var u=operativo(p);var r=s.una(u,id);int y=(int)r.get("vigencia");s.bloquear(y);
  conflicto(texto(r,"revision").equals(texto(d,"revision")));
  String accion=texto(d,"accion"),estado=texto(r,"estado"),destino,nota=texto(d,"nota");
  validar(nota.length()<=2000,"Use una nota de máximo 2000 caracteres.");
  var f=s.evaluar(r,s.escenario(y));
  switch(accion){
   case "ENVIAR","ARCHIVAR" -> {
    u.areaPropia(texto(r,"area"));permiso(Set.of("BORRADOR","DEVUELTA").contains(estado));
    destino=accion.equals("ENVIAR")?"ENVIADA":"ARCHIVADA";
   }
   case "RESTAURAR" -> {u.areaPropia(texto(r,"area"));permiso(estado.equals("ARCHIVADA"));destino="BORRADOR";}
   case "DEVOLVER" -> {
    u.coordina();permiso(estado.equals("ENVIADA")||estado.equals("PRIORIZADA"));
    validar(!nota.isBlank(),"Indique el motivo de la devolución.");destino="DEVUELTA";
   }
   case "PRIORIZAR" -> {u.coordina();permiso(estado.equals("ENVIADA"));destino="PRIORIZADA";}
   default -> throw new IllegalArgumentException("Acción desconocida.");
  }
  if(Set.of("ENVIADA","PRIORIZADA").contains(destino)){
   validar(((List<?>)f.get("errores")).isEmpty(),"Hay campos por revisar. Abra la ficha antes de continuar.");
   if(Boolean.TRUE.equals(f.get("proyectada")))validar(Boolean.TRUE.equals(d.get("aceptaProyeccion")),"Confirme que la tarifa sigue siendo una proyección.");
  }
  f.put("nota",nota);s.actualizar(u,id,(Integer)r.get("revision"),destino,f,accion);
  // Al priorizar una necesidad, se incorpora automáticamente al Plan de necesidades para continuar el trámite.
  if("PRIORIZADA".equals(destino))sincronizarPlan(y,id,texto(r,"area"),f);
 }
 private void sincronizarPlan(int y,long id,String area,Map<String,Object> f){
  var datos=new LinkedHashMap<String,Object>();
  String objeto=texto(f,"objeto");
  datos.put("objeto",objeto);
  datos.put("total",f.getOrDefault("total",0));
  datos.put("actual",f.getOrDefault("actual",0));
  datos.put("futura",f.getOrDefault("futura",0));
  datos.put("saldo",f.getOrDefault("actual",f.getOrDefault("total",0)));
  if(f.get("mensual")!=null)datos.put("mensual",f.get("mensual"));
  if(f.get("duracion")!=null)datos.put("duracion",String.valueOf(f.get("duracion")));
  datos.put("intervalo","MESES".equals(texto(f,"unidad"))?"Mes (s)":"DIAS".equals(texto(f,"unidad"))?"Día (s)":"Año (s)");
  if(f.get("mes")!=null)datos.put("mes",String.valueOf(f.get("mes")));
  for(String k:List.of("idPaa","concepto","proyecto","producto","actividad")){
   String v=texto(f,k);if(!v.isBlank()&&!"N/A".equalsIgnoreCase(v))datos.put(k,v);
  }
  String cat=texto(f,"perfil");if(!cat.isBlank())datos.put("categoria",cat);
  String cont=texto(f,"contratista");if(!cont.isBlank()&&!"N/A".equalsIgnoreCase(cont))datos.put("contratista",cont);
  String pri=PlanNecesidades.sugerirPrioridad(objeto,area);
  String idNec="N-"+id;
  s.db.update("""
    insert into linea_plan (vigencia, id_necesidad, ocurrencia, area, datos, origen, prioridad, activa)
    values (?, ?, 1, ?, ?::jsonb, 'MANUAL', ?, true)
    on conflict (vigencia, id_necesidad, ocurrencia) do update set
      area = excluded.area, datos = excluded.datos, prioridad = coalesce(linea_plan.prioridad, excluded.prioridad),
      activa = true, actualizado = clock_timestamp()
    """,y,idNec,area,s.serializar(datos),pri);
 }
 @GetMapping("/{y}/propuesta") Map<String,Object> propuesta(Principal p,@PathVariable int y){
  var u=operativo(p);u.coordina();
  var filas=s.listar(u,y,true);
  for(var r:filas)for(String campo:List.of("contratista","nota","alertas","errores","observaciones","actualizado","lote","fila"))r.remove(campo);
  return Map.of("esquema","CNSC-F-GF-004/1","vigencia",y,"estado","PROPUESTA","necesidades",filas);
 }
 @PostMapping("/{y}/importar") @Transactional @SuppressWarnings("unchecked")
 Map<String,Object> importar(Principal p,@PathVariable int y,@RequestParam MultipartFile archivo,
                             @RequestParam(defaultValue="") String confirmar,@RequestParam(defaultValue="") String motivo)throws IOException{
  var u=operativo(p);permiso(u.enlace());anio(y);
  validar(Objects.toString(archivo.getOriginalFilename(),"").toLowerCase(Locale.ROOT).endsWith(".xlsx"),"Seleccione un archivo .xlsx.");
  validar(archivo.getSize()<=5*1024*1024,"El avance supera 5 MB.");var bytes=archivo.getBytes();String hash=sha(bytes);var h=Libro.leer(bytes);
  var filas=(List<Map<String,Object>>)h.remove("filas");
  validar(!filas.isEmpty(),"El formato solo tiene ítems y fórmulas. No hay avances que importar.");
  validar(s.corresponde(texto(h,"dependencia"),u.area()),"Seleccione en D7 o E7 la dependencia de su cuenta antes de importar.");
  boolean aplicar=!confirmar.isBlank();if(aplicar)s.bloquear(y);
  var e=s.escenario(y);
  String sello=sha((hash+"|"+u.usuario()+"|"+y+"|"+e.base()+"|"+e.incremento()+"|"+e.definido()).getBytes(StandardCharsets.UTF_8));
  validar(db.queryForObject("select count(*) from lote where vigencia=? and area=? and huella=?",Integer.class,y,u.area(),hash)==0,"Este archivo ya se importó en su dependencia para esa vigencia.");
  var vistos=new HashSet<>(db.queryForList("select huella from necesidad where area=? and vigencia=? and estado<>'ARCHIVADA' and huella is not null",String.class,u.area(),y));
  var salida=new ArrayList<Map<String,Object>>();
  Long lote=null;
  if(aplicar){
   conflicto(sello.equals(confirmar));validar(motivo.strip().length()>=6&&motivo.length()<=500,"Explique el motivo de la carga excepcional.");
   lote=db.queryForObject("insert into lote(area,vigencia,huella,motivo,cabecera,usuario) values (?,?,?,?,?::jsonb,?) returning id",Long.class,u.area(),y,hash,motivo,s.serializar(h),u.usuario());
  }
  int duplicados=0;
  for(var original:filas){
   var d=new TreeMap<>(original);d.remove("avisos");d.remove("fila");
   var huella=sha(s.serializar(d).getBytes(StandardCharsets.UTF_8));
   boolean repetida=!vistos.add(huella);
   var avisos=new ArrayList<>((List<String>)original.getOrDefault("avisos",List.of()));
   d.put("fecha",texto(h,"fecha"));d.put("prioridad",d.getOrDefault("item",original.get("fila")));
   if(!texto(d,"mensual").isEmpty()&&monto(d.get("mensual")).signum()>0){
    d.put("tipo","PERSONAL");
    var matches=e.tarifas().stream().filter(t->monto(t.get("mensual")).compareTo(monto(d.get("mensual")))==0).toList();
    if(matches.size()==1&&e.definido())d.put("perfil",matches.getFirst().get("codigo"));
    else avisos.add("Confirme el perfil y la tarifa en I.");
   }else avisos.add("Seleccione si la necesidad es financiera o tecnológica.");
   if(!texto(d,"proyecto").isBlank()||!texto(d,"actividad").isBlank()||!texto(d,"producto").isBlank())d.put("gasto","INVERSION");
   if(h.get("incremento")!=null&&monto(h.get("incremento")).compareTo(e.incremento())!=0)
    avisos.add("El incremento E8 del libro difiere del configurado. Rige el del sistema.");
   var f=s.evaluar(d,e);
   if(!d.containsKey("tipo")){
    // Mantener K y L manuales mientras el enlace clasifica el registro.
    d.put("tipo","FINANCIERA");f=s.evaluar(d,e);f.put("tipo","");((List<String>)f.get("errores")).add("Confirme el tipo de necesidad.");
   }
   if(repetida){duplicados++;avisos.add("Fila ya registrada. No se volverá a cargar.");}
   else if(aplicar)s.alta(u,y,f,lote,original,huella);
   f.put("avisos",avisos);f.put("fila",original.get("fila"));f.put("repetida",repetida);
   salida.add(f);
  }
  validar(duplicados<salida.size(),"Todas las filas ya están registradas en esta vigencia.");
  h.put("filas",salida);h.put("duplicados",duplicados);h.put("sello",sello);h.put("lote",lote);return h;
 }
}
