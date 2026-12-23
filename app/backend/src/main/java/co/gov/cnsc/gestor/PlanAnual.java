package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Cuadre.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Presupuesto.descarga;
import java.util.*;
import java.math.BigDecimal;
import java.time.*;
import java.io.IOException;
import java.security.Principal;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Un corte inmutable por cada revisión que obtiene las dos conformidades. */
@RestController
@RequestMapping("/api/{y}/paa")
class PlanAnual {
 private final Planeacion s;
 private final Gestor auth;
 private final Presupuesto presupuesto;
 private final JdbcTemplate db;
 PlanAnual(Planeacion s,Gestor auth,Presupuesto presupuesto){
  this.s=s;this.auth=auth;this.presupuesto=presupuesto;this.db=s.db;
 }
 @SuppressWarnings("unchecked")
 static Map<String,Object> seccion(Map<String,Object> v,String clave){return (Map<String,Object>)v.get(clave);}
 static Map<String,Object> seleccionar(Map<String,Object> original,String... campos){
  var d=new LinkedHashMap<String,Object>();
  for(String k:campos)if(original.get(k)!=null)d.put(k,original.get(k));
  return d;
 }
 static final class Grupo{
  final Set<String> areas=new TreeSet<>(),ids=new HashSet<>(),rubros=new TreeSet<>();
  BigDecimal k=cero,l=cero;
  Map<String,Object> resumen(String linea){
   return Map.of("linea",linea,"dependencias",String.join(", ",areas),"necesidades",ids.size(),
     "rubros",String.join(", ",rubros),"actual",k,"futura",l,"total",k.add(l));
  }
 }
 static Map<String,Object> consolidar(Map<String,Object> exp,Map<String,Object> inf,List<Map<String,Object>> fichas){
  var n=new HashMap<String,Map<String,Object>>();
  for(var f:fichas)if("PRIORIZADA".equals(f.get("estado")))n.put(texto(f,"id"),f);
  var cuenta=new HashMap<String,Integer>();
  var dis=filas(exp,"distribucion");
  for(var r:dis)cuenta.merge(texto(r,"id"),1,Integer::sum);
  var grupos=new TreeMap<String,Grupo>();var detalle=new ArrayList<Map<String,Object>>();
  BigDecimal k=cero,l=cero,exK=cero,exL=cero;
  for(var r:dis){
   String id=texto(r,"id"),linea=texto(r,"linea");var f=n.get(id);
   validar(f!=null&&texto(f,"revision").equals(texto(r,"revision"))&&!linea.isBlank(),"Actualice las líneas de la conciliación.");
   var actual=pesos(r.get("valor"));var vf=futura(r,f,cuenta.get(id));
   boolean fuera="NO APLICA".equalsIgnoreCase(linea);
   var d=seleccionar(f,"id","revision","area","legado","tipo","objeto","gasto","concepto","mes","duracion","unidad","perfil","prioridad");
   d.putAll(seleccionar(r,"rubro","soporteVF","justificacion","proyecto"));
   d.put("linea",fuera?"NO APLICA":linea);d.put("actual",actual);d.put("futura",vf);d.put("total",actual.add(vf));detalle.add(d);
   if(fuera){exK=exK.add(actual);exL=exL.add(vf);continue;}
   var g=grupos.computeIfAbsent(linea,key->new Grupo());
   g.ids.add(id);g.areas.add(texto(f,"area"));g.rubros.add(texto(r,"rubro"));
   g.k=g.k.add(actual);g.l=g.l.add(vf);k=k.add(actual);l=l.add(vf);
  }
  validar(k.add(exK).compareTo(monto(inf.get("actual")))==0&&l.add(exL).compareTo(monto(inf.get("futura")))==0,
     "El PAA y los importes excluidos deben reproducir los valores K y L de la conciliación.");
  var salida=seleccionar(inf,"huella","conformidades","techos","cuadros");
  salida.put("vigencia",exp.get("vigencia"));salida.put("presupuesto",exp.get("revision"));
  salida.put("actos",filas(exp,"actos").stream().map(a->seleccionar(a,"tipo","instrumento","numero","fecha","sha256")).toList());
  salida.put("cierres",filas(inf,"cierres").stream().map(a->seleccionar(a,"codigo","sigla","nombre","cantidad","id","instante")).toList());
  salida.put("lineas",grupos.entrySet().stream().map(e->e.getValue().resumen(e.getKey())).toList());
  salida.put("detalle",detalle);
  salida.put("valores",Map.of("actual",k,"futura",l,"total",k.add(l),"excluidoActual",exK,"excluidoFuturo",exL,
    "necesidades",n.size(),"cantidad",grupos.size(),"conciliadoActual",k.add(exK),"conciliadoFuturo",l.add(exL)));
  return salida;
 }

 // El llamador tiene el bloqueo transaccional de esta vigencia.
 static void conservar(Planeacion s,int y,Map<String,Object> v){
  var inf=seccion(v,"informe");
  if(!"CONCILIADO".equals(inf.get("estado")))return;
  String huella=texto(inf,"huella");
  if(s.db.queryForObject("select exists(select 1 from paa_corte where vigencia=? and huella=?)",Boolean.class,y,huella))return;
  var exp=seccion(v,"expediente");
  var datos=consolidar(exp,inf,s.listarParaCuadre(y));
  s.db.update("""
    insert into paa_corte(vigencia,version,presupuesto,huella,resumen)
    select ?,coalesce(max(version),0)+1,?,?,?::jsonb from paa_corte where vigencia=?
    """,y,exp.get("revision"),huella,s.serializar(datos),y);
 }
 // En bases de 0.12 solo se puede reconstruir el corte que todavía coincide con las dos conformidades.
 @EventListener(ApplicationReadyEvent.class) @Transactional
 public void recuperar(){
  for(Integer y:db.queryForList("""
    select distinct c.vigencia from conformidad c where not exists
     (select 1 from paa_corte p where p.vigencia=c.vigencia and p.huella=c.huella)
    group by c.vigencia,c.huella having count(*)=2 order by c.vigencia
    """,Integer.class)){
   s.bloquear(y);conservar(s,y,presupuesto.vistaInstitucional(y));
  }
 }
 private Map<String,Object> vigente(int y){return seccion(presupuesto.vistaInstitucional(y),"informe");}
 private Map<String,Object> ficha(int y,int version){
  var filas=db.queryForList("select resumen::text from paa_corte where vigencia=? and version=?",String.class,y,version);
  validar(filas.size()==1,"La versión del PAA no pertenece a esta vigencia.");
  var dato=s.mapa(filas.getFirst());dato.put("version",version);
  dato.put("soportes",db.queryForList("""
   select registro,referencia,fecha,usuario,rol,instante,motivo,sha from paa_aprobacion
    where vigencia=? and version=? order by registro desc
   """,y,version));
  return dato;
 }
 private boolean coincide(Map<String,Object> d,Map<String,Object> inf){
  return "CONCILIADO".equals(inf.get("estado"))&&Objects.equals(d.get("huella"),inf.get("huella"));
 }
 @GetMapping @Transactional Map<String,Object> consultar(Principal p,@PathVariable int y,@RequestParam(defaultValue="0") int version){
  var u=auth.actor(p);u.coordina();s.bloquear(y);
  var inf=vigente(y);
  var versiones=db.queryForList("""
   select version,presupuesto,huella,instante,exists(select from paa_aprobacion a
   where a.vigencia=c.vigencia and a.version=c.version) as soportada from paa_corte c
   where vigencia=? order by version desc
   """,y);
  var salida=seleccionar(inf,"estado","alertas","conformidades","actual","futura");
  salida.put("versiones",versiones);
  salida.put("cerradas",filas(inf,"cierres").stream().filter(c->Boolean.TRUE.equals(c.get("lista"))).count());
  salida.put("actos",4-((List<?>)inf.get("faltan")).size());
  if(version==0&&!versiones.isEmpty())version=(Integer)versiones.getFirst().get("version");
  if(version!=0){
   var d=ficha(y,version);d.put("vigente",coincide(d,inf));salida.put("corte",d);
  }
  return salida;
 }
 @GetMapping("/{version}/excel") @Transactional ResponseEntity<byte[]> excel(Principal p,@PathVariable int y,@PathVariable int version)throws IOException{
  auth.actor(p).coordina();s.bloquear(y);
  var d=ficha(y,version);boolean vigente=coincide(d,vigente(y));
  String estado=vigente?"CONCILIADO":"HISTORICO";
  return descarga("PAA-CNSC-"+y+"-v"+version+"-"+estado+".xlsx",
   "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",LibroPaa.generar(d,vigente));
 }
 @PostMapping("/{version}/aprobacion") @Transactional Map<String,Object> registrar(Principal p,@PathVariable int y,@PathVariable int version,
   @RequestParam String huella,@RequestParam int anterior,@RequestParam String referencia,@RequestParam LocalDate fecha,
   @RequestParam String motivo,@RequestParam boolean cotejado,@RequestParam MultipartFile archivo)throws IOException{
  var u=auth.actor(p);permiso(u.concilia());s.bloquear(y);
  var d=ficha(y,version);
  conflicto(coincide(d,vigente(y))&&huella.equals(d.get("huella"))&&anterior==filas(d,"soportes").size());
  validar(cotejado&&referencia.strip().length()>=3&&referencia.length()<=200&&motivo.strip().length()>=6&&motivo.length()<=2000,
     "Registre la referencia del acto y el soporte del cotejo con la versión aprobada.");
  validar(fecha.getYear()>=y-1&&fecha.getYear()<=y&&!fecha.isAfter(LocalDate.now(ZoneId.of("America/Bogota"))),
     "Revise la fecha de aprobación y su vigencia.");
  validar(archivo.getSize()<=15*1024*1024,"Adjunte un PDF de hasta 15 MiB.");
  var pdf=archivo.getBytes();ListaSoportes.validarPdf(pdf);
  var hash=sha(pdf);
  validar(!db.queryForObject("select exists(select from pdf_presupuestal where sha256=? union all select from paa_aprobacion where sha=?)",Boolean.class,hash,hash),
    "El PDF ya figura en el presupuesto o en el historial de aprobaciones. Adjunte el soporte específico del PAA.");
  db.update("""
    insert into paa_aprobacion(vigencia,version,registro,referencia,fecha,usuario,rol,motivo,archivo,sha)
    values(?,?,?,?,?,?,?,?,?,?)
    """,y,version,anterior+1,referencia.strip(),fecha,u.usuario(),u.rol(),motivo.strip(),pdf,hash);
  return consultar(p,y,version);
 }
 @GetMapping("/{version}/aprobacion/{registro}") ResponseEntity<byte[]> pdf(Principal p,@PathVariable int y,@PathVariable int version,@PathVariable int registro){
  auth.actor(p).coordina();anio(y);
  var r=db.queryForList("select archivo from paa_aprobacion where vigencia=? and version=? and registro=? and sha=encode(sha256(archivo),'hex')",byte[].class,y,version,registro);
  validar(r.size()==1,"No se encontró el soporte de esa versión.");
  return descarga("Soporte-PAA-"+y+"-v"+version+"-"+registro+".pdf","application/pdf",r.getFirst());
 }
}
