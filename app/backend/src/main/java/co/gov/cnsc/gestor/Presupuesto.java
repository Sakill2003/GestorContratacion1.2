package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Cuadre.*;
import java.util.*;
import java.security.Principal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.io.*;
import java.time.LocalDate;
import org.springframework.core.env.Environment;
import org.springframework.boot.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/{y}")
class Presupuesto implements ApplicationRunner {
 final JdbcTemplate db;final Planeacion s;final Gestor auth;final String carpeta;
 Presupuesto(Planeacion s,Gestor auth,Environment env){this.s=s;this.db=s.db;this.auth=auth;carpeta=env.getProperty("gestor.fuentes","fuentes");}
 static Map<String,Object> vacio(int y){
  Map<String,Object> r=new LinkedHashMap<>();r.put("vigencia",y);r.put("revision",0);
  r.put("actos",TIPOS.stream().map(t->Map.of("tipo",t,"verificado",false,"partidas",List.of())).toList());
  r.put("distribucion",List.of());r.put("otros",List.of());return r;
 }
 @Override @Transactional public void run(ApplicationArguments args)throws Exception{
  for(int y:List.of(2026,2027)){
   s.bloquear(y);
   if(!leer(y).get("revision").equals(0))continue;
   var exp=vacio(y);var fuente=s.mapa(s.leer("presupuesto"+y+".json"));
   var actos=new ArrayList<>(filas(exp,"actos"));
   for(var a:filas(fuente,"actos")){
    String tipo=texto(a,"tipo"),hash=texto(a,"sha256");
    Path archivo=Path.of(carpeta,""+y,texto(a,"archivo"));
    if(Files.isRegularFile(archivo)){
     byte[] pdf=Files.readAllBytes(archivo);
     validar(sha(pdf).equals(hash),"Difiere el PDF inicial "+tipo+" "+y);
     archivar(y,tipo,hash,pdf,"Cotejo inicial");a.put("verificado",true);
    }else{a.put("verificado",false);a.remove("sha256");}
    actos.set(TIPOS.indexOf(tipo),a);
   }
   exp.put("actos",actos);
   if(y==2026){exp.put("sesion","106");exp.put("fechaSesion","2025-12-31");exp.put("soporte","Memorando 2025RI004310 del 31 de diciembre de 2025");}
   persistir(exp,"Inicial","Apertura de vigencia · sección 3801");
  }
 }
 void persistir(Map<String,Object> exp,String autor,String motivo){
  int rev=((Number)exp.get("revision")).intValue()+1;
  exp.put("revision",rev);
  db.update("insert into expediente_presupuestal(vigencia,revision,datos,autor,motivo) values (?,?,?::jsonb,?,?)",exp.get("vigencia"),rev,s.serializar(exp),autor,motivo);
 }
 Map<String,Object> leer(int y){
  anio(y);var l=db.queryForList("select datos::text from expediente_presupuestal where vigencia=? order by revision desc limit 1",String.class,y);
  return l.isEmpty()?vacio(y):s.mapa(l.getFirst());
 }
 List<Map<String,Object>> cierres(int y){
  return db.queryForList("""
    select a.codigo,a.sigla,a.nombre,coalesce(b.ultima,0) ultima,coalesce(b.n,0) cantidad,
     c.id,c.usuario,c.instante,c.constancia,coalesce(c.ultima=coalesce(b.ultima,0),false) lista
     from area a left join lateral (
       select max(h.id) ultima,count(distinct n.id) filter(where n.estado<>'ARCHIVADA') n
       from necesidad n join bitacora h on h.necesidad=n.id
       where n.area=a.codigo and n.vigencia=? and h.accion<>'PRIORIZAR'
     ) b on true left join lateral (
       select * from cierre_area ca where ca.vigencia=? and ca.area=a.codigo order by id desc limit 1
     ) c on true order by a.codigo
    """,y,y);
 }
 @GetMapping("/cierre") Map<String,Object> propio(Principal p,@PathVariable int y){
  var u=auth.actor(p);permiso(u.enlace());return cierres(y).stream().filter(a->u.area().equals(a.get("codigo"))).findFirst().orElseThrow();
 }
 @PostMapping("/cierre") @Transactional void finalizar(Principal p,@PathVariable int y,@RequestBody Map<String,Object> d){
  s.bloquear(y);var u=auth.actor(p);var reporte=propio(p,y);
  validar(!Boolean.TRUE.equals(reporte.get("lista")),"El área ya cerró su reporte.");
  conflicto(texto(reporte,"ultima").equals(texto(d,"ultima")));
  validar(s.listar(u,y,false).stream().noneMatch(n->Set.of("DEVUELTA","BORRADOR").contains(n.get("estado"))),"Complete o archive los borradores y fichas devueltas.");
  String nota=texto(d,"constancia");validar(nota.length()>=5,"Confirme el reporte de la dependencia.");
  db.update("insert into cierre_area(vigencia,area,ultima,usuario,constancia) values(?,?,?,?,?)",y,u.area(),reporte.get("ultima"),u.usuario(),nota);
 }
 Actor responsable(Principal p){var u=auth.actor(p);permiso(u.concilia());return u;}
 void archivar(int y,String t,String h,byte[] pdf,String autor){
  db.update("insert into pdf_presupuestal(sha256,vigencia,tipo,contenido,autor) values (?,?,?,?,?) on conflict do nothing",h,y,t,pdf,autor);
  validar(existe(y,t,h),"El PDF ya se asoció a otro acto o vigencia.");
 }
 @PostMapping("/pdf/{tipo}") @Transactional Map<String,Object> subir(Principal p,@PathVariable int y,@PathVariable String tipo,@RequestParam MultipartFile archivo)throws IOException{
  var u=responsable(p);anio(y);validar(TIPOS.contains(tipo),"Seleccione el acto.");
  byte[] pdf=archivo.getBytes();
  validar(pdf.length>10&&new String(pdf,0,5,StandardCharsets.US_ASCII).equals("%PDF-")&&
    new String(pdf,Math.max(0,pdf.length-4096),Math.min(pdf.length,4096),StandardCharsets.US_ASCII).contains("%%EOF"),"Se requiere un PDF completo.");
  String hash=sha(pdf);archivar(y,tipo,hash,pdf,u.usuario());
  return Map.of("sha256",hash,"archivo",tipo+"-"+y+".pdf");
 }
 boolean existe(int y,String tipo,String hash){return db.queryForObject("select exists(select 1 from pdf_presupuestal where vigencia=? and tipo=? and sha256=?)",Boolean.class,y,tipo,hash);}
 @GetMapping("/pdf/{hash}") ResponseEntity<byte[]> pdf(Principal p,@PathVariable int y,@PathVariable String hash){
  permiso(!auth.actor(p).rol().equals("CANDIDATO"));var l=db.queryForList("select contenido from pdf_presupuestal where vigencia=? and sha256=?",byte[].class,y,hash);
  validar(!l.isEmpty(),"No existe el documento.");var bytes=l.getFirst();validar(sha(bytes).equals(hash),"La huella del documento cambió.");
  return descarga("CNSC-"+y+"-"+hash.substring(0,10)+".pdf","application/pdf",bytes);
 }
 static ResponseEntity<byte[]> descarga(String nombre,String mime,byte[] datos){
  return ResponseEntity.ok().header("Content-Disposition","attachment; filename=\""+nombre+"\"").contentType(MediaType.parseMediaType(mime)).body(datos);
 }

 Map<String,Object> vista(int y,Actor u){
  u.coordina();return vistaInstitucional(y);
 }
 // Solo para controles del servidor. No devolver el detalle institucional al enlace.
 Map<String,Object> vistaInstitucional(int y){
  var exp=leer(y);var cierres=cierres(y);var ns=s.listarParaCuadre(y);
  var inf=comparar(y,exp,ns,cierres);
  String firma=y+"/"+exp.get("revision")+"/"+cierres.stream().map(m->texto(m,"id")+":"+texto(m,"ultima")).toList()+"/"+
    ns.stream().map(n->texto(n,"id")+":"+texto(n,"revision")).toList();
  var huella=sha(firma.getBytes(StandardCharsets.UTF_8));
  var vistos=db.queryForList("select usuario,rol,soporte,instante from conformidad where vigencia=? and huella=? order by instante",y,huella);
  inf.put("conformidades",vistos);inf.put("huella",huella);
  inf.put("estado",vistos.size()==2&&Boolean.TRUE.equals(inf.get("conciliable"))?"CONCILIADO":vistos.isEmpty()?"EN REVISIÓN":"PENDIENTE DE SEGUNDA CONFORMIDAD");
  return Map.of("expediente",exp,"informe",inf,"historial",db.queryForList("select revision,autor,motivo,instante from expediente_presupuestal where vigencia=? order by revision desc",y));
 }
 @GetMapping("/presupuesto") @Transactional Map<String,Object> obtener(Principal p,@PathVariable int y){
  var u=auth.actor(p);u.coordina();s.bloquear(y);return vista(y,u);
 }
 @GetMapping("/normas") Map<String,Object> documentos(Principal p,@PathVariable int y){
  permiso(!auth.actor(p).rol().equals("CANDIDATO"));var exp=leer(y);return Map.of("actos",filas(exp,"actos"));
 }
 @PostMapping("/presupuesto") @Transactional Map<String,Object> guardar(Principal p,@PathVariable int y,@RequestBody Map<String,Object> d){
  var u=responsable(p);s.bloquear(y);var anterior=leer(y);
  conflicto(texto(anterior,"revision").equals(texto(d,"revision"))&&Integer.toString(y).equals(texto(d,"vigencia")));
  validar(texto(d,"motivo").length()>=6,"Registre el motivo y soporte del ajuste.");
  var exp=vacio(y);exp.put("revision",anterior.get("revision"));
  for(var campo:List.of("sesion","fechaSesion","soporte"))exp.put(campo,texto(d,campo));
  for(var k:List.of("distribucion","otros","actos"))exp.put(k,filas(d,k));
  validar(filas(d,"actos").size()==4,"El expediente debe incluir los cuatro apartados.");
  for(var a:filas(exp,"actos")){
   String tipo=texto(a,"tipo"),hash=texto(a,"sha256");validar(TIPOS.contains(tipo),"Tipo inválido.");
   if(!hash.isEmpty())validar(existe(y,tipo,hash),"PDF ajeno a la vigencia o al acto.");
   if(Boolean.TRUE.equals(a.get("verificado"))){
    validar(!hash.isEmpty()&&!texto(a,"numero").isEmpty()&&!filas(a,"partidas").isEmpty(),"Adjunte el PDF, transcriba partidas y número antes de cotejar "+tipo+".");
    LocalDate fecha;
    try{fecha=LocalDate.parse(texto(a,"fecha"));}catch(Exception ex){throw new IllegalArgumentException("Revise la fecha de "+tipo+".");}
    validar(fecha.getYear()>=y-1&&fecha.getYear()<=y,"La fecha no corresponde al ciclo presupuestal.");
    validar(filas(a,"partidas").stream().allMatch(x->!texto(x,"pagina").isBlank()),"Identifique la página de cada partida para cotejar "+tipo+".");
    var old=filas(anterior,"actos").get(TIPOS.indexOf(tipo));
    if(!s.json.valueToTree(old).equals(s.json.valueToTree(a)))a.put("cotejo",u.usuario());
   }
  }
  comparar(y,exp,List.of(),List.of());persistir(exp,u.usuario(),texto(d,"motivo"));return vista(y,u);
 }
 @PostMapping("/conformidad") @Transactional Map<String,Object> aval(Principal p,@PathVariable int y,@RequestBody Map<String,String> d){
  var u=responsable(p);s.bloquear(y);var v=vista(y,u);var inf=(Map<?,?>)v.get("informe");
  conflicto(inf.get("huella").equals(d.get("huella")));
  validar(Boolean.TRUE.equals(inf.get("conciliable")),"Resuelva los descuadres y cierres antes de dar conformidad.");
  validar(texto(d,"soporte").length()>=6,"Indique el soporte del cotejo.");
  db.update("insert into conformidad(vigencia,huella,rol,usuario,soporte,informe) values (?,?,?,?,?,?::jsonb)",y,d.get("huella"),u.rol(),u.usuario(),texto(d,"soporte"),s.serializar(inf));
  var vigente=vista(y,u);
  PlanAnual.conservar(s,y,vigente);
  return vigente;
 }
 @GetMapping("/proyecto/{tipo}") @Transactional ResponseEntity<byte[]> proyecto(Principal p,@PathVariable int y,@PathVariable String tipo)throws Exception{
  responsable(p);s.bloquear(y);
  int nivel=TIPOS.indexOf(tipo)+1;validar(nivel>=3,"Proyecto no disponible.");
  var exp=leer(y);var r=comparar(y,exp,List.of(),List.of());
  validar((int)r.get("nivel")>=nivel,"Concilie los cuadros del proyecto con los antecedentes.");
  validar(filas(exp,"actos").stream().limit(2).allMatch(a->Boolean.TRUE.equals(a.get("verificado"))),"Faltan las dos fuentes nacionales cotejadas.");
  var doc=Proyectos.generar(y,tipo,exp);
  return descarga("PROYECTO-"+tipo+"-"+y+".docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document",doc);
 }
}
