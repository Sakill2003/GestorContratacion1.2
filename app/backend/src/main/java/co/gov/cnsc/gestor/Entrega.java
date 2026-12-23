package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.*;
import java.util.zip.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** Entrega interna al GGC. No hace llamadas ni publicaciones en SECOP. */
@RestController
@RequestMapping("/api/{y}/soportes/{id}/carpeta")
class Entrega {
    private final Gestor auth;
    private final Soportes documentos;
    private final Presupuesto presupuesto;
    private final Cdp cdp;
    private final Planeacion s;
    private final JdbcTemplate db;
    Entrega(Gestor auth,Soportes documentos,Presupuesto presupuesto,Cdp cdp,Planeacion s){
        this.auth=auth;this.documentos=documentos;this.presupuesto=presupuesto;
        this.cdp=cdp;this.s=s;db=s.db;
    }
    private record Archivo(String codigo,String nombre,long version,String huella){}
    private record Corte(Actor u,long estudio,long candidato,String sello,Map<String,Object> datos,List<Archivo> archivos,String indice){}
    @SuppressWarnings("unchecked")
    private Corte corte(Principal p,int y,long id){
        var u=auth.actor(p);permiso(Set.of("OAJ","JEFEOAJ").contains(u.rol()));
        s.bloquear(y);var r=documentos.abrir(u,y,id);var c=documentos.carpeta(u,r);
        var pendientes=new ArrayList<String>();var archivos=new ArrayList<Archivo>();
        var info=(Map<String,Object>)presupuesto.vistaInstitucional(y).get("informe");
        var candidato=r.get("candidato") instanceof Long x?x:0L;
        if(candidato==0)pendientes.add("Falta identificar al candidato.");
        if(!"CONCILIADO".equals(info.get("estado")))pendientes.add("Falta la conciliación presupuestal de Planeación y Apoyo Corporativo.");
        if(!cdp.vigente(id,y,texto(info,"huella")))pendientes.add("Pendiente la solicitud firmada o el CDP expedido para esta revisión.");
        if(!"REVISADO".equals(r.get("estado"))||!r.get("base").equals(r.get("vigente")))pendientes.add("Falta visto bueno vigente del estudio.");
        if(!Boolean.TRUE.equals(c.vista().get("certificado")))pendientes.add("Falta el certificado vigente suscrito por el secretario general.");
        var indice=new ArrayList<Map<String,Object>>();
        var previos=PlanAnual.seccion(c.vista(),"controles");
        pendientes.addAll((List<String>)previos.get("pendientes"));
        for(var e:Cuadre.filas(previos,"evidencias")){
            if(!Boolean.TRUE.equals(e.get("exigida"))||!Boolean.TRUE.equals(e.get("archivo")))continue;
            String codigo=texto(e,"codigo");
            var ficha=PlanAnual.seleccionar(e,"codigo","titulo","version","autor","sha256","revisionEstudio");
            ficha.put("estado",previos.get("decision"));
            String nombre=codigo+"-"+id+".pdf";
            ficha.put("archivo",nombre);indice.add(ficha);
            archivos.add(new Archivo(codigo,nombre,(long)e.get("version"),texto(e,"sha256")));
        }
        for(var i:c.items().values()){
            String codigo=texto(i,"codigo"),estado=texto(i,"estado"),titulo=texto(i,"titulo");
            var ficha=new LinkedHashMap<String,Object>();
            for(String k:List.of("codigo","titulo","autor","estado","version","nota","tipoFirma","firmaVerificada"))ficha.put(k,i.get(k));
            indice.add(ficha);
            boolean archivo=Boolean.TRUE.equals(i.get("archivo"));
            if(Boolean.TRUE.equals(i.get("opcional"))&&!archivo)continue;
            if(Boolean.TRUE.equals(i.get("condicional"))&&estado.equals("NO_APLICA")&&!texto(i,"nota").isBlank())continue;
            if(!archivo||!"VALIDADO".equals(estado)||Boolean.TRUE.equals(i.get("firmaCandidato"))&&!Boolean.TRUE.equals(i.get("firmaVerificada"))){
                pendientes.add(codigo+" · "+titulo);continue;
            }
            long ver=((Number)i.get("version")).longValue();
            boolean financiero=Set.of("06","07").contains(codigo);
            String hash=financiero?db.queryForObject("select huella from cdp_version where estudio=? and revision=?",String.class,id,ver)
                 :db.queryForObject("select huella from soporte_evento where candidatura=? and codigo=? and id=? and accion='ARCHIVO'",String.class,candidato,codigo,ver);
            String nombre=codigo+"-"+titulo.replaceAll("[^a-zA-Z0-9áéíóúñÁÉÍÓÚÑ]+","-");
            nombre=nombre.substring(0,Math.min(76,nombre.length()))+".pdf";
            ficha.put("sha256",hash);ficha.put("archivo",nombre);
            archivos.add(new Archivo(codigo,nombre,ver,hash));
        }
        if("NO_APLICA".equals(c.items().get("01").get("estado"))!="NO_APLICA".equals(c.items().get("02").get("estado")))
            pendientes.add("La justificación y la autorización de mismo objeto deben corresponder al mismo supuesto.");
        var detalle=new LinkedHashMap<String,Object>();
        detalle.put("uso","Interno y restringido. Revisar reserva y datos personales antes de publicar cualquier pieza.");
        detalle.put("contrato",r.get("contrato"));detalle.put("vigencia",y);detalle.put("area",r.get("area"));
        detalle.put("revisionEstudio",r.get("revision"));detalle.put("presupuesto",info.get("huella"));detalle.put("documentos",indice);
        detalle.put("controles",PlanAnual.seleccionar(previos,"paa","sala","mercado","decision","registro","autor","nota"));
        // Un cambio de reparto o una consulta del expediente no altera los documentos. Conservar
        // también la versión ya emitida por 0.13 cuando su índice coincide con el corte actual.
        String contenido=s.serializar(detalle);
        var emitidos=db.queryForList("""
            select sello from entrega_juridica where estudio=? and candidatura=?
              and indice-'sello'-'motivoRegistro' = ?::jsonb
            order by id desc limit 1
            """,String.class,id,candidato,contenido);
        String clave=emitidos.isEmpty()?sha((id+"/"+candidato+"/"+contenido).getBytes(StandardCharsets.UTF_8)):emitidos.getFirst();
        detalle.put("sello",clave);
        var vista=new LinkedHashMap<String,Object>();
        vista.put("sello",clave);vista.put("lista",pendientes.isEmpty());vista.put("pendientes",pendientes);vista.put("cantidad",archivos.size());
        vista.put("revisionEstudio",r.get("revision"));vista.put("documentos",indice);
        vista.put("noAplican",indice.stream().filter(i->"NO_APLICA".equals(i.get("estado"))).count());
        vista.putAll(Map.of("proceso","","url","","autor","","actual",false,"instante","","registro",0L,"duplicado",false));
        var historial=db.queryForList("""
            select id,accion,proceso,url,usuario as autor,instante,sello,
                coalesce(indice->>'motivoRegistro','') as motivo
            from entrega_juridica where estudio=? and candidatura=? order by id desc
            """,id,candidato);
        vista.put("historial",historial);
        historial.stream().filter(e->"SECOP".equals(e.get("accion"))).findFirst().ifPresent(e->{
            for(String k:List.of("proceso","url","autor","instante"))vista.put(k,e.get(k));
            vista.put("actual",pendientes.isEmpty()&&clave.equals(e.get("sello")));
            vista.put("registro",e.get("id"));
        });
        return new Corte(u,id,candidato,clave,vista,archivos,s.serializar(detalle));
    }
    @GetMapping @Transactional Map<String,Object> estado(Principal p,@PathVariable int y,@PathVariable long id){
        return corte(p,y,id).datos;
    }
    @GetMapping("/historial/{registro}") @Transactional
    Map<String,Object> indice(Principal p,@PathVariable int y,@PathVariable long id,@PathVariable long registro){
        var c=corte(p,y,id);
        var filas=db.queryForList("select indice from entrega_juridica where estudio=? and candidatura=? and id=?",
                id,c.candidato,registro);
        permiso(filas.size()==1);
        return s.mapa(filas.getFirst().get("indice"));
    }
    private void vigente(Corte c,String sello){
        conflicto(c.sello.equals(sello));
        validar(Boolean.TRUE.equals(c.datos.get("lista")),"Complete la revisión de todos los documentos.");
    }
    private void guardar(Corte c,String accion,String numero,String url,String motivo){
        var indice=c.indice;
        if(!motivo.isBlank()){
            var metadatos=s.mapa(indice);
            metadatos.put("motivoRegistro",motivo);
            indice=s.serializar(metadatos);
        }
        db.update("insert into entrega_juridica(estudio,candidatura,sello,indice,usuario,accion,proceso,url) values(?,?,?,?::jsonb,?,?,?,?)",
                c.estudio,c.candidato,c.sello,indice,c.u.usuario(),accion,numero,url);
    }
    private static boolean oficial(String enlace){
        if(enlace.isBlank())return true;
        if(enlace.length()>2048)return false;
        try{
            var u=java.net.URI.create(enlace);
            return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&u.getRawUserInfo()==null
                &&(u.getPort()==-1||u.getPort()==443)&&u.normalize().getRawPath().length()>1
                && Set.of("community.secop.gov.co","www.secop.gov.co","operaciones.colombiacompra.gov.co")
                    .contains(u.getHost().toLowerCase(Locale.ROOT));
        }catch(IllegalArgumentException e){return false;}
    }
    @PostMapping("/secop") @Transactional
    Map<String,Object> registrar(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,String> d){
        var c=corte(p,y,id);permiso(c.u.rol().equals("OAJ"));
        vigente(c,texto(d,"sello"));
        String numero=texto(d,"proceso").replaceAll("[\\s\\p{Z}]+"," "),url=texto(d,"url"),motivo=texto(d,"motivo");
        validar(numero.length()>=2&&numero.length()<=180&&numero.codePoints().noneMatch(Character::isISOControl),
            "Indique el identificador de SECOP II.");
        validar(oficial(url),"Verifique la dirección oficial del proceso en SECOP II.");
        validar(motivo.length()<=2000&&!motivo.contains("\0"),"Revise la nota del registro.");
        // El bloqueo por vigencia de corte() serializa los reintentos. Solo se compara el último
        // registro para permitir una corrección posterior que recupere una referencia anterior.
        if(Boolean.TRUE.equals(c.datos.get("actual"))&&numero.equals(texto(c.datos,"proceso"))&&url.equals(texto(c.datos,"url"))){
            c.datos.put("duplicado",true);return c.datos;
        }
        String anterior=texto(d,"registroAnterior");
        conflicto(texto(c.datos,"registro").equals(anterior.isEmpty()?"0":anterior));
        guardar(c,"SECOP",numero,url,motivo);
        return corte(p,y,id).datos;
    }
    @GetMapping("/zip") @Transactional
    ResponseEntity<StreamingResponseBody> descargar(Principal p,@PathVariable int y,@PathVariable long id,@RequestParam String sello){
        var c=corte(p,y,id);vigente(c,sello);guardar(c,"DESCARGA","","","");
        StreamingResponseBody salida=os->{
            try(var z=new ZipOutputStream(os,StandardCharsets.UTF_8)){
                z.setLevel(Deflater.BEST_SPEED);
                String raiz="CPS-"+y+"-"+id+"/";
                z.putNextEntry(new ZipEntry(raiz+"00-INDICE-INTERNO.json"));z.write(c.indice.getBytes(StandardCharsets.UTF_8));z.closeEntry();
                var texto=new StringBuilder("CNSC · Gestión Contractual · Uso interno restringido\nContiene documentos personales. Revisar cada pieza antes de su publicación.\n\n");
                texto.append("Versión de la carpeta · ").append(c.sello).append("\n\n");
                for(var a:c.archivos){
                    byte[] b=a.codigo.startsWith("PRE_")?
                        db.queryForObject("select contenido from control_previo where estudio=? and codigo=? and id=?",byte[].class,id,a.codigo,a.version):
                        Set.of("06","07").contains(a.codigo)?
                        db.queryForObject("select contenido from cdp_version where estudio=? and revision=?",byte[].class,id,a.version):
                        db.queryForObject("select contenido from soporte_evento where candidatura=? and codigo=? and id=?",byte[].class,c.candidato,a.codigo,a.version);
                    if(b==null||!sha(b).equals(a.huella))throw new IOException("La versión del soporte no coincide.");
                    z.putNextEntry(new ZipEntry(raiz+a.nombre));z.write(b);z.closeEntry();
                    texto.append(a.nombre).append(" · versión ").append(a.version).append("\n");
                }
                z.putNextEntry(new ZipEntry(raiz+"00-LEAME.txt"));z.write(texto.toString().getBytes(StandardCharsets.UTF_8));z.closeEntry();
            }
        };
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType("application/zip")).header("Content-Disposition",
                "attachment; filename=\"Carpeta-CPS-"+y+"-"+id+".zip\"").body(salida);
    }
}
