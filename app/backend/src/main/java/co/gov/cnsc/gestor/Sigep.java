package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import java.security.Principal;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

/** Registro de una consulta asistida en la sesión de SIGEP II del operador autorizado.
 * El portal no firma el mensaje. La decisión y el cotejo de documentos siguen a cargo de TH. */
@RestController
@RequestMapping("/api/{y}/sigep/{id}")
class Sigep {
    private final Planeacion s;private final Gestor auth;private final Soportes soportes;private final JdbcTemplate db;
    private final MotorCps motor;
    private final TransactionTemplate tx;
    Sigep(Planeacion s,Gestor auth,Soportes soportes,MotorCps motor,PlatformTransactionManager gestor){
        this.s=s;this.auth=auth;this.soportes=soportes;this.db=s.db;this.motor=motor;this.tx=new TransactionTemplate(gestor);
    }
    private record Trabajo(Actor u,Map<String,Object> r,long version,String motivo){}
    private Trabajo contexto(Principal p,int y,long id){
        var u=auth.actor(p);permiso(u.rol().equals("TH"));s.bloquear(y);
        var r=soportes.abrir(u,y,id);
        var hv=soportes.carpeta(u,r).punto("10");var version=(long)hv.get("version");
        String motivo=r.get("candidato")==null?"Asigne al candidato.":
            version==0?"Falta la hoja de vida del candidato.":
            "OBSERVADO".equals(hv.get("estado"))?"La hoja de vida tiene observaciones.":
            "ARCHIVADA".equals(r.get("estado_necesidad"))?"La necesidad está archivada.":"";
        return new Trabajo(u,r,version,motivo);
    }
    private Map<String,Object> vista(Trabajo t){
        var d=new LinkedHashMap<String,Object>();d.put("disponible",t.motivo.isEmpty());d.put("motivo",t.motivo);
        d.put("revision",Soportes.revision(t.r));
        var l=db.queryForList("""
            select id::text as id,informe,instante,usuario as autor,secuencia,datos,clasificador,clasificada,
              version_hv=? and revision_estudio=? and vigente as actual
            from lectura_vrm where candidatura=? order by instante desc,id desc limit 1
            """,t.version,t.r.get("revision"),t.r.get("candidato"));
        if(!l.isEmpty()){
            var v=l.getFirst();
            var informe=s.mapa(v.remove("informe"));var guardado=v.remove("datos");
            if(guardado!=null)informe.putAll(s.mapa(guardado));
            if(!informe.containsKey("tramos")){
                // Las consultas anteriores a 0.12 conservan su resumen. Nunca reconstruir filas a partir del total.
                v.put("actual",false);informe.put("tramos",List.of());informe.put("hito","");
                informe.put("clasificacion",sinLectura());
            }
            informe.putAll(v);d.put("lectura",informe);
        }
        return d;
    }
    private static Map<String,Object> sinLectura(){
        return Map.of("estado","PENDIENTE","resumen","Confirme los mínimos del estudio y actualice la consulta.",
            "alertas",List.of("No se pudo interpretar el requisito de experiencia. El cotejo queda pendiente."),
            "pendientes",1,"componentes",List.of(),"dias",0,"diasAsignados",0,"diasFaltantes",0,"diasRequeridos",0);
    }
    private static Map<String,Object> calcular(Map<String,Object> informe,List<Map<String,Object>> filas,String hito){
        if(!Boolean.TRUE.equals(informe.get("minimoConocido")))return sinLectura();
        try{
            LocalDate fecha=hito.isBlank()?null:LocalDate.parse(hito);
            validar(fecha==null||fecha.getYear()>0&&fecha.getYear()<=9999,"Revise la fecha de inicio del ejercicio profesional.");
            return ClasificadorCps.evaluar(Cuadre.filas(informe,"requisitos"),filas,
                LocalDate.parse(texto(informe,"corte")),fecha);
        }catch(DateTimeException ex){throw new IllegalArgumentException("Revise la fecha de inicio del ejercicio profesional.");}
    }
    @PostMapping("/clasificacion") @Transactional
    Map<String,Object> clasificar(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> d){
        var t=contexto(p,y,id);validar(t.motivo.isEmpty(),t.motivo);
        conflicto(Soportes.revision(t.r).equals(d.get("revision")));
        var actual=vista(t);
        validar(actual.get("lectura")!=null,"Consulte SIGEP II antes de realizar el cotejo.");
        var lectura=s.mapa(s.serializar(actual.get("lectura")));
        conflicto(Boolean.TRUE.equals(lectura.get("actual"))&&texto(lectura,"id").equals(texto(d,"id"))
            &&texto(lectura,"secuencia").equals(texto(d,"secuencia")));
        String hito=texto(d,"hito");
        var originales=Cuadre.filas(lectura,"tramos");var filas=Cuadre.filas(d,"tramos");
        validar(d.get("tramos") instanceof List &&filas.size()==originales.size(),"Conserve los períodos de la consulta.");
        var nuevos=new ArrayList<Map<String,Object>>();
        for(int i=0;i<filas.size();i++){
            var a=originales.get(i);var b=filas.get(i);
            validar(a.get("desde").equals(b.get("desde"))&&a.get("hasta").equals(b.get("hasta")),
                "Las fechas deben coincidir con la lectura de SIGEP II.");
            String tipo=texto(b,"tipo"),soporte=texto(b,"soporte");
            validar(b.get("cotejado") instanceof Boolean&&b.get("soporte") instanceof String&&soporte.length()<=500
                &&!soporte.contains("\0")&&Set.of("GENERAL","LABORAL","PROFESIONAL","RELACIONADA",
                  "PROFESIONAL_RELACIONADA","EXCLUIDA","PENDIENTE").contains(tipo),"Revise las categorías y los soportes.");
            boolean cotejado=Boolean.TRUE.equals(b.get("cotejado"));
            validar(!cotejado||(!tipo.equals("PENDIENTE")&&soporte.codePoints().anyMatch(Character::isLetterOrDigit)),
                "Identifique el soporte de cada período que marcó como cotejado.");
            nuevos.add(Map.of("desde",a.get("desde"),"hasta",a.get("hasta"),"cotejado",cotejado,"tipo",tipo,"soporte",soporte));
        }
        var datos=Map.of("tramos",nuevos,"hito",hito,"clasificacion",calcular(lectura,nuevos,hito));
        db.update("insert into clasificacion_vrm(consulta,secuencia,autor,datos) values(?,?,?,?::jsonb)",
            UUID.fromString(texto(lectura,"id")),((Number)lectura.get("secuencia")).intValue()+1,
            t.u.usuario(),s.serializar(datos));
        soportes.renovarVrm(t.u,t.r);
        return vista(contexto(p,y,id));
    }
    @GetMapping @Transactional Map<String,Object> estado(Principal p,@PathVariable int y,@PathVariable long id){
        return vista(contexto(p,y,id));
    }
    @PostMapping("/consulta") @Transactional
    Map<String,Object> consulta(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,String> d){
        var t=contexto(p,y,id);validar(t.motivo.isBlank(),t.motivo);
        conflicto(Soportes.revision(t.r).equals(d.get("revision")));
        var codigo=UUID.randomUUID();
        db.update("insert into consulta_sigep(id,candidatura,usuario,revision,version_hv,revision_estudio) values(?,?,?,?,?,?)",
            codigo,t.r.get("candidato"),t.u.usuario(),d.get("revision"),t.version,t.r.get("revision"));
        return Map.of("id",codigo,"documento",texto(t.r,"documento").replace(".",""));
    }
    static String nombre(String texto){
        return String.join(" ",Arrays.stream(Normalizer.normalize(texto,Normalizer.Form.NFD).toLowerCase(Locale.ROOT)
            .replaceAll("\\p{M}","").split("[^a-z]+")).filter(w->!w.isBlank()).sorted().toList());
    }
    private record Analisis(UUID codigo,String raiz,String huella,Map<String,Object> estimacion,MotorCps.Entrada entrada){}
    @PostMapping("/resultado")
    Map<String,Object> registrar(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> d){
        var a=tx.execute(status->preparar(p,y,id,d));
        // Liberar el bloqueo de la vigencia durante el examen documental. Revalidar al volver.
        var cruce=motor.consultar(a.entrada,(Integer)a.estimacion.get("dias"));
        return tx.execute(status->{
            var t=contexto(p,y,id);vigencia(t,d,a.codigo);
            var informe=new LinkedHashMap<>(a.estimacion);informe.put("motor",cruce);
            var inicial=new ArrayList<Map<String,Object>>();
            for(Object fila:(List<?>)a.entrada.datos().get("tramos")){
                var tpo=(List<?>)fila;
                inicial.add(Map.of("desde",tpo.getFirst(),"hasta",tpo.getLast(),"tipo","PENDIENTE","soporte","","cotejado",false));
            }
            informe.put("tramos",inicial);informe.put("hito","");informe.put("clasificacion",calcular(informe,inicial,""));
            db.update("insert into resultado_sigep(id,portal,informe,huella) values(?,?,?::jsonb,?)",
                a.codigo,a.raiz,s.serializar(informe),a.huella);
            soportes.renovarVrm(t.u,t.r);
            return vista(contexto(p,y,id));
        });
    }
    private void vigencia(Trabajo t,Map<String,Object> d,UUID codigo) {
        validar(t.motivo.isBlank(),t.motivo);
        conflicto(Soportes.revision(t.r).equals(d.get("revision")));
        conflicto(Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from consulta_sigep c where c.id=? and c.usuario=? and c.revision=?
             and c.candidatura=? and c.version_hv=? and c.revision_estudio=? and c.instante>clock_timestamp()-interval '2 minutes'
             and not exists(select 1 from resultado_sigep r where r.id=c.id))
            """,Boolean.class,codigo,t.u.usuario(),d.get("revision"),t.r.get("candidato"),t.version,t.r.get("revision"))));
    }
    private Analisis preparar(Principal p,int y,long id,Map<String,Object> d){
        var codigo=UUID.fromString(texto(d,"id"));var t=contexto(p,y,id);vigencia(t,d,codigo);
        validar(d.get("lectura") instanceof Map,"Falta la lectura de SIGEP II.");
        var lectura=s.mapa(s.serializar(d.get("lectura")));
        String raiz=texto(lectura,"origen");
        validar(raiz.matches("https://([a-z0-9-]+[.])*(funcionpublica|sigep)[.]gov[.]co"),"Verifique el origen de la consulta.");
        String encontrado=nombre(texto(lectura,"nombre"));
        validar(!encontrado.isEmpty()&&encontrado.equals(nombre(texto(t.r,"nombre")))&&texto(t.r,"documento").replace(".","").equals(texto(lectura,"documento")),
            "La identificación consultada no coincide con el candidato.");
        int cantidad=0;
        for(String k:List.of("formacion","experiencia")){
            validar(lectura.get(k) instanceof List<?> lista&&lista.size()<=300&&lista.stream().allMatch(v->v instanceof String x&&!x.isBlank()&&x.length()<=2500),"Revise las filas de la hoja de vida.");
            cantidad+=((List<?>)lectura.get(k)).size();
        }
        validar(cantidad>0,"El portal no devolvió información verificable.");
        var perfiles=db.queryForList("""
            select t.codigo,t.perfil,t.formacion,t.experiencia from tarifa t
            join estudio e on e.id=? join necesidad n on n.id=e.necesidad
            and t.codigo=n.datos->>'perfil' and t.vigencia=(n.datos->>'base')::int
            """,id);
        var corte=LocalDate.now(ZoneId.of("America/Bogota"));
        var evaluacion=VrmSigep.evaluar(perfiles.isEmpty()?Map.of():perfiles.getFirst(),lectura,corte);
        return new Analisis(codigo,raiz,sha(s.serializar(lectura).getBytes(StandardCharsets.UTF_8)),evaluacion,
            motor.preparar(lectura,corte,id,(long)t.r.get("candidato")));
    }
}
