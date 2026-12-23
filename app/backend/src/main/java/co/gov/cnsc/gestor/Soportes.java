package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Presupuesto.descarga;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/{y}/soportes")
class Soportes {
    private static final String FUNDAMENTO="Resolución CNSC 12315 del 7 de diciembre de 2026, artículo 3, numerales 14 y 15";
    private static final String DOCX="application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final Set<String> TH=Set.of("08","10","TH_SIGEP","TH_PLANTA","COMP_IDENTIDAD","COMP_FORMACION","COMP_EXPERIENCIA","COMP_TARJETA");
    private static final Set<String> BASE=Set.of("08","10","TH_SIGEP","TH_PLANTA","COMP_IDENTIDAD","COMP_FORMACION","COMP_EXPERIENCIA","COMP_TARJETA","SG_DATOS");
    private static final List<String> CAMPOS=List.of("firmante","fundamento","fecha","jefe","perfil","experienciaRequerida",
            "equivalencia","formacion","experienciaAcreditada","planta","reviso","elaboro");
    private final Gestor auth;
    private final Presupuesto presupuesto;
    private final Planeacion s;
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder claves;
    private final ControlesPrevios controles;
    Soportes(Gestor auth,Planeacion s,Presupuesto presupuesto,BCryptPasswordEncoder claves,ControlesPrevios controles){
        this.claves=claves;this.presupuesto=presupuesto;this.auth=auth;this.s=s;db=s.db;this.controles=controles;
    }

    private Actor actor(Principal p,int y){
        anio(y);var u=auth.actor(p);
        permiso(Set.of("CANDIDATO","ENLACE","TH","SG","JEFEOAJ","OAJ").contains(u.rol()));return u;
    }
    private static boolean si(Map<String,?> r,String k){return Boolean.TRUE.equals(r.get(k));}
    private static String campo(Map<String,?> d,String k,int limite){
        var t=texto(d,k);validar(t.length()<=limite&&!t.contains("\0"),"Revise "+k+".");return t;
    }
    private static String huella(String texto){return sha(texto.getBytes(StandardCharsets.UTF_8));}
    private static boolean permite(Actor u,Map<String,?> r){
        return switch(u.rol()){
            case "CANDIDATO" -> u.usuario().equals(r.get("usuario"))&&si(r,"habilitada")&&!"ARCHIVADA".equals(r.get("estado_necesidad"));
            case "ENLACE" -> u.area().equals(r.get("area"));
            case "OAJ" -> u.usuario().equals(r.get("revisor"));
            case "SG","TH","JEFEOAJ" -> true;
            default -> false;
        };
    }
    private static boolean gestionaSolicitudes(Actor u){
        return u.enlace()||u.rol().equals("OAJ");
    }
    private static String nombreSolicitud(String titulo){
        return java.text.Normalizer.normalize(titulo,java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}","").toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").strip();
    }
    private static String textoSolicitud(Map<String,?> datos,String k,int limite){
        validar(datos.get(k)==null||datos.get(k) instanceof String,"Revise el texto de "+k+".");
        return campo(datos,k,limite);
    }
    private static boolean visible(Actor u,Map<String,?> item){
        if(si(item,"adicional")&&!Set.of("ENLACE","OAJ","JEFEOAJ","SG","CANDIDATO").contains(u.rol()))return false;
        return switch(u.rol()){
            case "CANDIDATO" -> "CANDIDATO".equals(item.get("rol"));
            case "TH" -> TH.contains(item.get("codigo"));
            default -> true;
        };
    }
    static String revision(Map<String,Object> r){
        return huella(r.get("id")+"/"+r.get("revision")+"/"+r.get("candidato")+"/"+r.get("ultima")+"/"+r.get("vigente")+"/"+r.get("estado_necesidad")+"/"+r.get("revisor")+texto(r,"revision_vrm"));
    }
    Map<String,Object> abrir(Actor u,int y,long id){
        var filas=db.queryForList("""
            select x.*,(select '/'||l.id::text||'/'||l.secuencia from lectura_vrm l
                where l.candidatura=x.candidato order by l.instante desc,l.id desc limit 1) as revision_vrm
            from expediente_cps x where x.vigencia=? and x.id=?
            """,y,id);
        permiso(!filas.isEmpty()&&permite(u,filas.getFirst()));return filas.getFirst();
    }
    private Map<String,Object> modificar(Actor u,int y,long id,String rev){
        s.bloquear(y);
        var r=abrir(u,y,id);conflicto(revision(r).equals(rev));
        validar(!"ARCHIVADA".equals(r.get("estado_necesidad")),"La necesidad está archivada.");return r;
    }
    private Map<String,Object> resumen(Map<String,Object> r){
        var d=new LinkedHashMap<String,Object>();
        for(String k:List.of("id","contrato","area","estado"))d.put(k,r.get(k));
        d.put("usuario",texto(r,"usuario"));d.put("nombre",texto(r,"nombre"));d.put("asignado",r.get("candidato")!=null);
        return d;
    }
    @GetMapping
    Map<String,Object> listar(Principal p,@PathVariable int y){
        var u=actor(p,y);var lista=new ArrayList<Map<String,Object>>();
        for(var r:db.queryForList("""
            select x.*,coalesce((select detalle->>'base' from soporte_evento z
              where z.candidatura=x.candidato and z.codigo='09' and z.accion='ARCHIVO' order by z.id desc limit 1),'') as firma,
              coalesce((select max(z.id) from soporte_evento z where z.candidatura=x.candidato
                and z.codigo in ('08','10','TH_SIGEP','TH_PLANTA','COMP_IDENTIDAD','COMP_FORMACION','COMP_EXPERIENCIA','COMP_TARJETA','SG_DATOS')
                and z.accion not in ('MODELO','FIRMA')),0) as cambio
            from expediente_cps x where vigencia=? order by id desc
            """,y)){
            if(!permite(u,r))continue;
            var f=resumen(r);f.put("certificado",!u.rol().equals("CANDIDATO")&&sello(r,(long)r.get("cambio")).equals(r.get("firma")));
            lista.add(f);
        }
        return Map.of("filas",lista);
    }

    private String sello(Map<String,Object> r,long ultimo){
        return huella(r.get("candidato")+"/"+r.get("revision")+"/"+r.get("vigente")+"/"+r.get("estado_necesidad").equals("ARCHIVADA")+"/"+ultimo);
    }
    private void evento(Actor u,Map<String,Object> r,String codigo,String accion,String nota,Map<String,?> datos,byte[] archivo){
        validar(r.get("candidato")!=null,"Asigne primero la cuenta del candidato.");
        db.update("""
            insert into soporte_evento(candidatura,codigo,accion,autor,nota,detalle,huella,contenido)
            values(?,?,?,?,?,?::jsonb,?,?)
            """,r.get("candidato"),codigo,accion,u.usuario(),nota,s.serializar(datos),archivo==null?null:sha(archivo),archivo);
    }
    void renovarVrm(Actor u,Map<String,Object> r){
        permiso(u.rol().equals("TH"));
        var anterior=carpeta(u,r).punto("TH_SIGEP");
        if("VALIDADO".equals(anterior.get("estado"))){
            evento(u,r,"TH_SIGEP","OBSERVADO","Se actualizó la revisión de experiencia. Adjunte la constancia vigente.",
                Map.of("version",anterior.get("version")),null);
        }
    }
    record Carpeta(Map<String,Object> r,Map<String,Object> vista,Map<String,Map<String,Object>> items,String sello){
        Map<String,Object> punto(String c){permiso(items.containsKey(c));return items.get(c);}
    }

    Carpeta carpeta(Actor u,Map<String,Object> r){
        var v=resumen(r);var items=new LinkedHashMap<String,Map<String,Object>>();
        boolean externo=u.rol().equals("CANDIDATO"),asignado=r.get("candidato")!=null;
        v.put("revision",revision(r));v.put("documento",texto(r,"documento"));
        v.put("objeto",texto(r,"objeto"));v.put("perfil",texto(r,"perfil"));
        boolean gestiona=gestionaSolicitudes(u),consultaRetiros=gestiona||u.rol().equals("JEFEOAJ");
        boolean editable=asignado&&!"ARCHIVADA".equals(r.get("estado_necesidad"));
        v.put("solicitar",gestiona&&editable);
        var adicionales=new LinkedHashMap<String,Map<String,Object>>();
        var retiradas=new ArrayList<Map<String,Object>>();
        Map<String,List<Map<String,Object>>> cambios=new HashMap<>();
        long ultimo=0,cambiosSG=0;var datos=new LinkedHashMap<String,Object>();
        for(var e:db.queryForList("""
            select id,codigo,accion,autor,instante,nota,detalle::text as datos from soporte_evento
            where candidatura=? order by id
            """,r.get("candidato"))){
            String c=texto(e,"codigo"),a=texto(e,"accion");
            if(a.equals("SOLICITUD")){
                var meta=s.mapa(e.get("datos"));
                var adicional=new LinkedHashMap<String,Object>();
                adicional.put("codigo",c);adicional.put("titulo",texto(meta,"titulo"));
                adicional.put("rol","CANDIDATO");adicional.put("fuente","Solicitud adicional de este contrato");
                adicional.put("condicional",false);adicional.put("opcional",false);adicional.put("certificacion",false);
                adicional.put("adicional",true);adicional.put("indicacion",texto(meta,"indicacion"));
                adicional.put("firmaCandidato",si(meta,"firmaCandidato"));
                if(!externo)adicional.put("solicitante",e.get("autor"));
                adicional.put("solicitada",e.get("instante"));
                adicionales.put(c,adicional);continue;
            }
            if(a.equals("RETIRO")){
                var retirada=adicionales.remove(c);
                if(consultaRetiros&&retirada!=null){
                    retirada.put("nota",texto(e,"nota"));retirada.put("autor",e.get("autor"));
                    retirada.put("instante",e.get("instante"));retiradas.add(retirada);
                }
                continue;
            }
            if(BASE.contains(c)&&!Set.of("FIRMA","MODELO").contains(a))ultimo=(long)e.get("id");
            if(a.equals("DATOS")){datos.putAll(s.mapa(e.get("datos")));cambiosSG=(long)e.get("id");}
            else cambios.computeIfAbsent(c,k->new ArrayList<>()).add(e);
        }
        String sello=sello(r,ultimo);
        var problemas=new ArrayList<String>();boolean certificado=false;
        boolean vigente=r.get("base").equals(r.get("vigente"))&&!"ARCHIVADA".equals(r.get("estado_necesidad"));
        var papeles=new HashMap<String,Map<String,Object>>();
        if(!externo&&!u.rol().equals("TH")){
            for(var a:db.queryForList("""
               select v.codigo,v.autor,v.revision,c.huella_presupuesto from v_soporte_cdp v
               join cdp_actual c on c.estudio=v.estudio where v.estudio=?
               """,r.get("id")))papeles.put(texto(a,"codigo"),a);
        }
        Map<?,?> informe=Map.of();
        boolean exigeSala=false;
        if(!externo&&!u.rol().equals("TH")){
            int y=(int)r.get("vigencia");
            informe=(Map<?,?>)presupuesto.vistaInstitucional(y).get("informe");
            var previos=controles.evaluar(u,y,(long)r.get("id"),huellaPaa(informe));
            v.put("controles",previos.vista());
            exigeSala=previos.requiereSala();
        }
        long ultimaHv=List.of("10","08","COMP_IDENTIDAD","COMP_FORMACION","COMP_EXPERIENCIA","COMP_TARJETA").stream()
                .flatMap(codigo->cambios.getOrDefault(codigo,List.of()).stream()).filter(e->"ARCHIVO".equals(e.get("accion")))
                .mapToLong(e->(long)e.get("id")).max().orElse(0);
        if(!vigente||!"REVISADO".equals(r.get("estado"))||r.get("adjunto")==null)
            problemas.add("Falta el visto bueno jurídico vigente del estudio previo.");
        if(consultaRetiros)v.put("retiradas",retiradas);
        var requisitos=new ArrayList<>(ListaSoportes.catalogo());
        requisitos.addAll(adicionales.values());
        for(var definicion:requisitos){
            if(!visible(u,definicion))continue;
            var i=new LinkedHashMap<>(definicion);
            String c=texto(i,"codigo"),rol=texto(i,"rol"),estado="PENDIENTE",nota="",autor="",tipoFirma="";
            boolean estudioVigente=false,cotejoVigente=false;
            boolean candidato=rol.equals("CANDIDATO"),fija=si(i,"firmaCandidato"),firma=fija,verificada=false,modelo=false;
            String motivo="";
            long version=0;var historial=new ArrayList<Map<String,Object>>();
            var controles=new ArrayList<Map<String,Object>>();
            for(var e:cambios.getOrDefault(c,List.of())){
                var meta=s.mapa(e.get("datos"));String accion=texto(e,"accion");
                if("MODELO".equals(accion)){modelo=true;continue;}
                if("FIRMA".equals(accion)){firma=fija||si(meta,"exige");continue;}
                nota=texto(e,"nota");autor=texto(e,"autor");
                if("ARCHIVO".equals(accion)){
                    version=(long)e.get("id");
                    motivo="";controles=new ArrayList<>();
                    historial.add(Map.of("version",version,"autor",externo?"":autor,"instante",e.get("instante"),
                            "respuesta",texto(meta,"respuesta"),"controles",controles));
                    tipoFirma=texto(meta,"tipoFirma");verificada=false;
                    estado=candidato||rol.equals("ENLACE")?"CARGADO":"VALIDADO";
                    if(Set.of("08","TH_SIGEP","TH_PLANTA").contains(c))for(String k:List.of("formacion","experienciaAcreditada","planta","jefe","experienciaRequerida"))
                        if(!texto(meta,k).isBlank()&&version>cambiosSG)datos.put(k,texto(meta,k));
                    if(c.equals("TH_SIGEP")){
                        cotejoVigente=texto(meta,"revisionEstudio").equals(texto(r,"revision"));
                        if(Set.of("SG","TH").contains(u.rol()))v.put("justificacionVrm",texto(meta,"justificacionVrm"));
                    }
                    if(c.equals("04"))estudioVigente=texto(meta,"revisionEstudio").equals(texto(r,"revision"));
                    if(c.equals("09")){
                        certificado=sello.equals(meta.get("base"));
                        if(!certificado){estado="PENDIENTE";version=0;nota="El soporte cambió. Se requiere un certificado actualizado.";}
                    }
                }else{
                    if(Set.of("OBSERVADO","VALIDADO").contains(accion)){
                        if(version==0||!Long.toString(version).equals(texto(meta,"version")))continue;
                        motivo=texto(meta,"motivo");
                        controles.add(Map.of("accion",accion,"nota",nota,"motivo",motivo,
                                "instante",e.get("instante"),"autor",externo?"":autor));
                    }
                    estado=accion;verificada=si(meta,"firmaVerificada");
                }
            }
            if(c.equals("04")){
                i.put("estudio",r.get("adjunto")!=null);
                if(!estudioVigente||!vigente||!"REVISADO".equals(r.get("estado"))){
                    estado="PENDIENTE";version=0;
                    nota="Requiere el Word con visto bueno jurídico y cargar la copia definitiva suscrita en PDF.";
                }
            }
            if("TH_SIGEP".equals(c)&&(ultimaHv>version||!cotejoVigente)){
                estado="PENDIENTE";nota="El estudio y los soportes requieren cotejo actualizado de Talento Humano.";
            }
            if("03".equals(c)&&exigeSala){
                i.put("condicional",false);
                if("NO_APLICA".equals(estado)){
                    estado="PENDIENTE";
                    nota="El control de Sala Plena exige el memorando de autorización. Aporte el PDF para revisión.";
                }
            }
            boolean cdp=Set.of("06","07").contains(c);
            if(cdp){
                nota="Documento incorporado desde el trámite de CDP.";
                var doc=papeles.get(c);
                if(doc!=null&&informe.get("huella").equals(doc.get("huella_presupuesto"))&&"CONCILIADO".equals(informe.get("estado"))){
                    estado="VALIDADO";version=((Number)doc.get("revision")).longValue();autor=texto(doc,"autor");
                }else nota="Complete el trámite en CDP con el presupuesto conciliado de la vigencia.";
            }
            if(si(i,"certificacion")&&!"VALIDADO".equals(estado))problemas.add("Pendiente de validación · "+i.get("titulo"));
            boolean revisar=c.equals("08")?u.rol().equals("TH"):u.rol().equals("OAJ")&&(rol.equals("ENLACE")||candidato);
            i.put("estado",estado);i.put("nota",nota);i.put("autor",externo?"":autor);i.put("version",version);
            i.put("archivo",version>0);i.put("historial",historial);
            i.put("subir",asignado&&!cdp&&u.rol().equals(rol)&&(!c.equals("04")||vigente&&r.get("estado").equals("REVISADO"))&&!c.equals("09"));
            i.put("motivo",motivo);
            i.put("observar",editable&&!cdp&&version>0&&(revisar||u.enlace()&&candidato));
            i.put("revisar",editable&&!cdp&&version>0&&revisar&&!(candidato&&estado.equals("OBSERVADO")));
            i.put("retirar",editable&&gestiona&&si(i,"adicional")&&historial.isEmpty());
            i.put("excluir",asignado&&si(i,"condicional")&&u.rol().equals(rol)&&version==0);
            i.put("firmaFija",fija);i.put("firmaCandidato",firma);i.put("firmaVerificada",verificada);i.put("tipoFirma",tipoFirma);
            i.put("configurarFirma",asignado&&u.enlace()&&Set.of("10","11").contains(c)&&version==0);
            i.put("modelo",modelo);i.put("subirModelo",asignado&&candidato&&u.enlace()&&version==0);
            items.put(c,i);
        }
        if(u.rol().equals("SG")){
            datos.putIfAbsent("perfil",texto(r,"perfil"));
            var t=db.queryForList("""
                select t.perfil,t.experiencia from tarifa t join estudio e on e.id=?
                join necesidad n on n.id=e.necesidad and t.codigo=n.datos->>'perfil' and t.vigencia=(n.datos->>'base')::int
                """,r.get("id"));
            if(!t.isEmpty()){
                if(texto(datos,"perfil").equals(texto(r,"perfil")))datos.put("perfil",t.getFirst().get("perfil"));
                datos.putIfAbsent("experienciaRequerida",t.getFirst().get("experiencia"));
            }
            datos.putIfAbsent("fundamento",FUNDAMENTO);
            datos.putIfAbsent("fecha",LocalDate.now(java.time.ZoneId.of("America/Bogota")).toString());
            for(String k:List.of("nombre","documento","dependencia","objeto","contrato","vigencia"))datos.put(k,texto(r,k));
            boolean mismo=sello(r,0).equals(datos.remove("origen"))&&ultimo==cambiosSG;
            if(!mismo){datos.put("cumple",false);datos.put("cotejo",false);}
            if(!mismo)datos.put("diferenciaVrm",false);
            if(!texto(v,"justificacionVrm").isBlank()&&!si(datos,"diferenciaVrm"))
                problemas.add("Revise la motivación de Talento Humano sobre la diferencia de experiencia y coteje los folios.");
            if(!si(datos,"cumple"))problemas.add("Verifique el cumplimiento del perfil con los soportes.");
            if(!si(datos,"cotejo"))problemas.add("Coteje el formato y la competencia del secretario general.");
            if(CAMPOS.stream().anyMatch(k->!k.equals("equivalencia")&&texto(datos,k).isBlank()))
                problemas.add("Complete los datos del certificado y la situación de la planta.");
            if(CAMPOS.stream().anyMatch(k->texto(datos,k).toLowerCase(Locale.ROOT).contains("pendiente de cotejo")))
                problemas.add("Sustituya la propuesta preliminar por el resultado del cotejo de Talento Humano.");
            if(!asignado)problemas.add("Falta asignar al candidato.");
            if(problemas.isEmpty()){
                try{Certificado.generar(datos);}
                catch(IllegalArgumentException ex){problemas.add(ex.getMessage());}
            }
            var punto=items.get("09");
            if(problemas.isEmpty()&&!certificado){punto.put("estado","PREPARADO");punto.put("subir",true);}
            v.put("datos",datos);v.put("pendientes",problemas);v.put("listo",problemas.isEmpty());
        }else{
            v.put("datos",Map.of());v.put("pendientes",List.of());v.put("listo",false);
        }
        v.put("certificado",certificado);
        v.put("items",items.values());
        return new Carpeta(r,v,items,sello);
    }
    @GetMapping("/{id}") @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    Map<String,Object> detalle(Principal p,@PathVariable int y,@PathVariable long id){
        var u=actor(p,y);return carpeta(u,abrir(u,y,id)).vista;
    }
    private static String huellaPaa(Map<?,?> informe){
        return "CONCILIADO".equals(informe.get("estado"))?informe.get("huella").toString():"";
    }
    private ControlesPrevios.Resultado controlar(Actor u,int y,long id,String revision){
        s.bloquear(y);
        var r=abrir(u,y,id);
        validar(!"ARCHIVADA".equals(r.get("estado_necesidad")),"La necesidad está archivada.");
        var informe=(Map<?,?>)presupuesto.vistaInstitucional(y).get("informe");
        var estado=controles.evaluar(u,y,id,huellaPaa(informe));
        estado.verificar(revision);
        return estado;
    }
    @PostMapping("/{id}/controles") @Transactional
    Map<String,Object> criterios(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> d){
        var u=actor(p,y);permiso(u.enlace());
        controles.criterios(u,id,controlar(u,y,id,texto(d,"revision")),d);
        return detalle(p,y,id);
    }
    @PostMapping("/{id}/controles/archivo/{codigo}") @Transactional
    Map<String,Object> adjuntarControl(Principal p,@PathVariable int y,@PathVariable long id,
            @PathVariable String codigo,@RequestParam String revision,@RequestParam MultipartFile archivo)throws IOException{
        var u=actor(p,y);permiso(u.enlace());
        var estado=controlar(u,y,id,revision);
        validar(archivo.getSize()<=15*1024*1024,"Adjunte un PDF de hasta 15 MiB.");
        controles.adjuntar(u,id,estado,codigo,archivo.getBytes());
        return detalle(p,y,id);
    }
    @PostMapping("/{id}/controles/revisar") @Transactional
    Map<String,Object> revisarControles(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> d){
        var u=actor(p,y);permiso("OAJ".equals(u.rol()));
        controles.revisar(u,id,controlar(u,y,id,texto(d,"revision")),d);
        return detalle(p,y,id);
    }
    @GetMapping("/{id}/controles/archivo/{codigo}") @Transactional
    ResponseEntity<byte[]> evidencia(Principal p,@PathVariable int y,@PathVariable long id,
            @PathVariable String codigo,@RequestParam long version){
        var u=actor(p,y);permiso(Set.of("ENLACE","OAJ","JEFEOAJ","SG").contains(u.rol()));
        s.bloquear(y);abrir(u,y,id);
        var bytes=controles.obtener(id,codigo,version);
        auth.registrar(u,"CONSULTAR_CONTROL_PREVIO",id+"/"+codigo+"/"+version);
        return descarga("CPS-"+id+"-"+codigo+"-v"+version+".pdf","application/pdf",bytes);
    }
    @PostMapping("/{id}/candidato") @Transactional
    Map<String,Object> candidato(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> d){
        var u=actor(p,y);permiso(u.enlace());
        var r=modificar(u,y,id,texto(d,"revision"));
        validar(!si(carpeta(u,r).vista,"certificado"),"Se requiere revisar el certificado vigente antes de sustituir al candidato.");
        String nombre=campo(d,"nombre",120),usuario=campo(d,"usuario",60),documento=campo(d,"documento",30);
        String temporal=Objects.toString(d.get("clave"),"");clave(temporal);
        validar(nombre.length()>=3&&usuario.matches("[a-z0-9][a-z0-9._@-]{2,59}"),"Complete el nombre y use un usuario único en minúsculas.");
        validar(documento.matches("[0-9]+|[0-9]{1,3}(?:\\.[0-9]{3})+"),"Revise la cédula del candidato.");
        if(r.get("candidato")!=null){
            db.update("update candidatura set activa=false where id=?",r.get("candidato"));
            db.update("update cuenta set activa=false,marca=marca+1 where usuario=? and rol='CANDIDATO'",r.get("usuario"));
        }
        db.update("insert into cuenta(usuario,nombre,hash,rol) values(?,?,?,'CANDIDATO')",usuario,nombre,claves.encode(temporal));
        db.update("insert into candidatura(estudio,usuario,documento,asigno) values(?,?,?,?)",id,usuario,documento,u.usuario());
        auth.registrar(u,"VINCULAR_CANDIDATO",id+"/"+usuario);
        return detalle(p,y,id);
    }
    @PostMapping("/{id}/solicitudes") @Transactional
    Map<String,Object> solicitar(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> d){
        var u=actor(p,y);permiso(gestionaSolicitudes(u));
        var r=modificar(u,y,id,texto(d,"revision"));
        validar(r.get("candidato")!=null,"Asigne primero la cuenta del candidato.");
        String titulo=textoSolicitud(d,"titulo",180).replaceAll("[\\s\\p{Z}]+"," ").strip();
        String indicacion=textoSolicitud(d,"indicacion",2000);
        String clave=nombreSolicitud(titulo);
        validar(!clave.isBlank()&&!indicacion.isBlank(),"Indique el título del soporte y qué debe aportar el candidato.");
        validar(d.get("firmaCandidato") instanceof Boolean,"Indique si este soporte requiere firma del candidato.");
        validar(carpeta(u,r).items.values().stream().noneMatch(i->clave.equals(nombreSolicitud(texto(i,"titulo")))),
                "Ya existe un requisito con este título en la carpeta.");
        String codigo="SOL_"+UUID.randomUUID().toString().replace("-","").substring(0,12).toUpperCase(Locale.ROOT);
        evento(u,r,codigo,"SOLICITUD","",Map.of("titulo",titulo,"indicacion",indicacion,
                "firmaCandidato",si(d,"firmaCandidato")),null);
        return detalle(p,y,id);
    }
    @PostMapping("/{id}/retirar/{codigo}") @Transactional
    Map<String,Object> retirar(Principal p,@PathVariable int y,@PathVariable long id,@PathVariable String codigo,
            @RequestBody Map<String,Object> d){
        var u=actor(p,y);permiso(gestionaSolicitudes(u));
        var r=modificar(u,y,id,texto(d,"revision"));var i=carpeta(u,r).punto(codigo);
        permiso(si(i,"adicional"));
        validar(si(i,"retirar"),"La solicitud ya tiene un documento aportado. Revise la versión recibida.");
        String nota=textoSolicitud(d,"nota",4000);
        validar(!nota.isBlank(),"Indique el motivo del retiro de la solicitud.");
        evento(u,r,codigo,"RETIRO",nota,Map.of(),null);
        return detalle(p,y,id);
    }
    @PostMapping("/{id}/firma/{codigo}") @Transactional
    Map<String,Object> firma(Principal p,@PathVariable int y,@PathVariable long id,@PathVariable String codigo,@RequestBody Map<String,Object> d){
        var u=actor(p,y);var r=modificar(u,y,id,texto(d,"revision"));
        var i=carpeta(u,r).punto(codigo);permiso(si(i,"configurarFirma"));
        validar(d.get("exige") instanceof Boolean,"Indique si debe firmar el candidato.");
        evento(u,r,codigo,"FIRMA","",Map.of("exige",si(d,"exige")),null);
        return detalle(p,y,id);
    }
    private byte[] pdf(MultipartFile archivo)throws IOException{
        validar(archivo.getSize()<=15*1024*1024&&Objects.toString(archivo.getOriginalFilename(),"").toLowerCase(Locale.ROOT).endsWith(".pdf"),
                "Adjunte un PDF de hasta 15 MB.");
        var contenido=archivo.getBytes();ListaSoportes.validarPdf(contenido);return contenido;
    }
    @PostMapping("/{id}/modelo/{codigo}") @Transactional
    Map<String,Object> formato(Principal p,@PathVariable int y,@PathVariable long id,@PathVariable String codigo,
                                    @RequestParam String revision,@RequestParam MultipartFile archivo)throws IOException{
        var u=actor(p,y);var r=modificar(u,y,id,revision);
        permiso(si(carpeta(u,r).punto(codigo),"subirModelo"));
        evento(u,r,codigo,"MODELO","",Map.of(),pdf(archivo));return detalle(p,y,id);
    }
    @PostMapping("/{id}/archivo/{codigo}") @Transactional
    Map<String,Object> cargar(Principal p,@PathVariable int y,@PathVariable long id,@PathVariable String codigo,
        @RequestParam String revision,@RequestParam MultipartFile archivo,
        @RequestParam(defaultValue="false") boolean firmante,@RequestParam(defaultValue="") String tipoFirma,@RequestParam Map<String,String> campos)throws IOException{
        var u=actor(p,y);var r=modificar(u,y,id,revision);var c=carpeta(u,r);
        var i=c.punto(codigo);permiso(si(i,"subir"));
        if(si(i,"firmaCandidato"))validar(firmante&&Set.of("MANUSCRITA","ELECTRONICA","DIGITAL").contains(tipoFirma),
                "Confirme la firma del candidato en esta versión e indique de qué tipo es.");
        if(codigo.equals("09"))validar(firmante&&si(c.vista,"listo"),"Verifique la firma del secretario general.");
        byte[] contenido=pdf(archivo);
        if(codigo.equals("09"))validar(db.queryForObject("""
            select exists(select 1 from bitacora where accion='GENERAR_FGC009' and referencia=?)
            """,Boolean.class,c.sello),"Genere primero el proyecto de esta revisión para la firma.");
        var d=new LinkedHashMap<String,Object>();
        d.put("base",c.sello);d.put("firmante",firmante);d.put("tipoFirma",si(i,"firmaCandidato")?tipoFirma:"");
        d.put("revisionEstudio",r.get("revision"));
        String respuesta=campo(campos,"respuesta",1000);
        if("OBSERVADO".equals(i.get("estado"))){
            var anterior=db.queryForObject("""
                select huella from soporte_evento
                where candidatura=? and codigo=? and id=? and accion='ARCHIVO'
                """,String.class,r.get("candidato"),codigo,i.get("version"));
            validar(!sha(contenido).equals(anterior),"El PDF coincide con la versión observada. Adjunte el documento corregido.");
            d.put("respuesta",respuesta);d.put("respondeVersion",i.get("version"));
        }else validar(respuesta.isBlank(),"La respuesta requiere una versión observada de este soporte.");
        if(codigo.equals("04"))validar(firmante,"Confirme la firma en el estudio previo definitivo.");
        if(codigo.equals("TH_SIGEP")){
            var lecturas=db.queryForList("""
                select l.id::text as id,l.secuencia,
                    coalesce(l.datos,l.informe)->'clasificacion'->>'estado' as estado,
                    l.informe->'motor'->>'control' as control
                from lectura_vrm l where candidatura=? and revision_estudio=? and version_hv=? and vigente
                order by instante desc,id desc limit 1
                """,r.get("candidato"),r.get("revision"),c.punto("10").get("version"));
            validar(!lecturas.isEmpty(),"Consulte la hoja de vida vigente en SIGEP II y coteje sus soportes.");
            var lectura=lecturas.getFirst();
            d.put("consultaSigep",lectura.get("id"));d.put("secuenciaVrm",lectura.get("secuencia"));
            if(!Set.of("TIEMPO_CUBIERTO","SIN_MINIMO").contains(texto(lectura,"estado"))||!"CALCULADO".equals(texto(lectura,"control"))){
                var motivo=campo(campos,"justificacionVrm",2000);
                validar(!motivo.isBlank(),"El cálculo presenta pendientes. Registre el resultado de la revisión documental y los folios que sustentan la diferencia.");
                d.put("justificacionVrm",motivo);
            }
            validar(firmante,"Registre el cotejo de SIGEP y el soporte firmado de Talento Humano.");
            for(String k:List.of("formacion","experienciaAcreditada")){
                String valor=campo(campos,k,3000);
                validar(!valor.isBlank()&&!valor.toLowerCase(Locale.ROOT).contains("pendiente de cotejo"),
                    "Consigne lo efectivamente acreditado en formación y experiencia antes de registrar el cotejo.");
                d.put(k,valor);
            }
        }
        if(codigo.equals("TH_PLANTA")){
            validar(Set.of("INSUFICIENCIA","INEXISTENCIA").contains(texto(campos,"planta")),"Registre el resultado de la verificación de planta.");
            d.put("planta",texto(campos,"planta"));
        }
        if(codigo.equals("08")){
            d.put("jefe",campo(campos,"jefe",3000));d.put("experienciaRequerida",campo(campos,"experienciaRequerida",3000));
        }
        evento(u,r,codigo,"ARCHIVO","",d,contenido);
        return detalle(p,y,id);
    }
    @PostMapping("/{id}/control/{codigo}") @Transactional
    Map<String,Object> control(Principal p,@PathVariable int y,@PathVariable long id,@PathVariable String codigo,@RequestBody Map<String,Object> d){
        var u=actor(p,y);var r=modificar(u,y,id,texto(d,"revision"));
        var i=carpeta(u,r).punto(codigo);
        String a=texto(d,"accion");
        if(a.equals("NO_APLICA"))permiso(si(i,"excluir"));
        else if(a.equals("OBSERVADO"))permiso(si(i,"observar"));
        else{
            if(a.equals("VALIDADO")&&u.rol().equals("OAJ")&&"CANDIDATO".equals(i.get("rol")))
                validar(!"OBSERVADO".equals(i.get("estado")),"El candidato debe aportar una nueva versión antes de validarla.");
            permiso(a.equals("VALIDADO")&&si(i,"revisar"));
        }
        if(d.containsKey("version"))conflicto(texto(d,"version").equals(texto(i,"version")));
        String nota=textoSolicitud(d,"nota",4000);
        String motivo=a.equals("OBSERVADO")?textoSolicitud(d,"motivo",80):"";
        validar(a.equals("VALIDADO")||!nota.isBlank(),"Incluya la observación o el motivo de la excepción.");
        boolean exige=si(i,"firmaCandidato")&&a.equals("VALIDADO");
        validar(!exige||si(d,"firmaVerificada"),"Compruebe la firma de esta versión del documento.");
        evento(u,r,codigo,a,nota,Map.of("firmaVerificada",exige,"version",i.get("version"),"motivo",motivo),null);
        return detalle(p,y,id);
    }
    @PostMapping("/{id}/certificado") @Transactional
    Map<String,Object> preparar(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> d){
        var u=actor(p,y);permiso(u.rol().equals("SG"));
        var r=modificar(u,y,id,texto(d,"revision"));var c=carpeta(u,r);
        validar(!si(c.vista,"certificado"),"Ya hay un certificado firmado para este expediente.");
        validar(d.get("datos") instanceof Map,"Revise los campos del certificado.");
        var datos=s.mapa(s.serializar(d.get("datos")));
        var guardado=new LinkedHashMap<String,Object>();
        for(String k:CAMPOS)guardado.put(k,campo(datos,k,3000));
        guardado.put("diferenciaVrm",si(datos,"diferenciaVrm"));
        guardado.put("cumple",si(datos,"cumple"));guardado.put("cotejo",si(datos,"cotejo"));guardado.put("origen",sello(r,0));
        evento(u,r,"SG_DATOS","DATOS","",guardado,null);
        return detalle(p,y,id);
    }
    @GetMapping("/{id}/certificado") @Transactional
    ResponseEntity<byte[]> certificado(Principal p,@PathVariable int y,@PathVariable long id,@RequestParam String revision){
        var u=actor(p,y);permiso(u.rol().equals("SG"));
        var c=carpeta(u,modificar(u,y,id,revision));
        validar(si(c.vista,"listo"),"Hay controles pendientes para certificar la idoneidad.");
        byte[] doc=Certificado.generar(s.mapa(s.serializar(c.vista.get("datos"))));
        auth.registrar(u,"GENERAR_FGC009",c.sello);
        return descarga("Proyecto-F-GC-009-"+y+"-"+id+".docx",DOCX,doc);
    }
    @GetMapping("/{id}/evaluacion") @Transactional
    ResponseEntity<byte[]> evaluacion(Principal p,@PathVariable int y,@PathVariable long id,@RequestParam String revision)throws IOException{
        var u=actor(p,y);permiso(u.enlace()||u.rol().equals("TH"));
        var r=modificar(u,y,id,revision);
        validar(r.get("candidato")!=null,"Asigne la persona del contrato antes de generar el borrador.");
        validar(r.get("base").equals(r.get("vigente")),"Actualice el estudio previo antes de generar la evaluación.");
        var carpeta=carpeta(u,r);var datos=new LinkedHashMap<String,Object>();
        for(String k:List.of("nombre","documento","perfil","objeto","contrato","vigencia"))datos.put(k,texto(r,k));
        var tarifas=db.queryForList("""
           select t.codigo,t.perfil,t.formacion,t.experiencia from estudio e join necesidad n on n.id=e.necesidad
           join tarifa t on t.codigo=n.datos->>'perfil' and t.vigencia=(n.datos->>'base')::int where e.id=?
           """,id);
        if(!tarifas.isEmpty()){
            var t=tarifas.getFirst();
            String perfil=texto(r,"perfil");
            datos.put("perfil",texto(t,"perfil")+" · "+texto(t,"formacion")+
                    (perfil.isBlank()||perfil.equals(texto(t,"codigo"))||perfil.equals(texto(t,"perfil"))?"":" · "+perfil));
            datos.put("experienciaRequerida",texto(t,"experiencia"));
        }
        datos.put("tramos",List.of());datos.put("clasificacion",Map.of());datos.put("hito","");
        String origen="inicial";
        var lecturas=db.queryForList("""
            select id::text as consulta,secuencia,datos,informe->>'corte' as corte from lectura_vrm
            where candidatura=? and revision_estudio=? and version_hv=? and vigente
            order by instante desc,id desc limit 1
            """,r.get("candidato"),r.get("revision"),carpeta.punto("10").get("version"));
        if(!lecturas.isEmpty()&&lecturas.getFirst().get("datos")!=null&&!"OBSERVADO".equals(carpeta.punto("10").get("estado"))){
            var actual=lecturas.getFirst();var verificado=s.mapa(actual.get("datos"));
            datos.put("tramos",Cuadre.filas(verificado,"tramos").stream().filter(f->si(f,"cotejado")).toList());
            datos.put("clasificacion",verificado.get("clasificacion"));datos.put("hito",texto(verificado,"hito"));
            datos.put("corte",texto(actual,"corte"));
            origen=actual.get("consulta")+"/"+actual.get("secuencia");
        }
        for(String codigo:List.of("08","TH_SIGEP")){
            var punto=carpeta.punto(codigo);if(!"VALIDADO".equals(punto.get("estado")))continue;
            String valor=codigo.equals("08")?"jefe":"formacion";
            var campo=db.queryForObject("select detalle->>? from soporte_evento where candidatura=? and id=?",
                String.class,valor,r.get("candidato"),punto.get("version"));
            if(campo!=null)datos.put(valor,campo);
        }
        byte[] doc=FormatoExperiencia.generar(datos);
        auth.registrar(u,"PROYECTAR_FGC007",id+"/"+revision+"/"+origen+"/"+sha(doc));
        return descarga("Proyecto-F-GC-007-"+y+"-"+id+".docx",DOCX,doc);
    }
    @GetMapping("/{id}/estudio") ResponseEntity<byte[]> estudio(Principal p,@PathVariable int y,@PathVariable long id){
        var u=actor(p,y);permiso(!Set.of("CANDIDATO","TH").contains(u.rol()));var r=abrir(u,y,id);
        var l=db.queryForList("select contenido from estudio_word where estudio=? and huella=?",byte[].class,id,r.get("adjunto"));
        validar(!l.isEmpty(),"No se ha cargado el estudio del contrato.");
        auth.registrar(u,"CONSULTAR_ESTUDIO",""+id);return descarga("F-GC-003-"+id+".docx",DOCX,l.getFirst());
    }
    @GetMapping("/{id}/{tipo:archivo|modelo}/{codigo}")
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    ResponseEntity<byte[]> descargar(Principal p,@PathVariable int y,@PathVariable long id,@PathVariable String tipo,
                    @PathVariable String codigo,@RequestParam(required=false) Long version){
        var u=actor(p,y);var r=abrir(u,y,id);var item=carpeta(u,r).punto(codigo);
        if(Set.of("06","07").contains(codigo)){
            permiso(tipo.equals("archivo")&&si(item,"archivo")&&(version==null||version.equals(item.get("version"))));
            var doc=db.queryForMap("select huella,contenido from v_soporte_cdp where estudio=? and codigo=? and revision=?",id,codigo,item.get("version"));
            var pdf=(byte[])doc.get("contenido");validar(sha(pdf).equals(doc.get("huella")),"Archivo inconsistente.");
            auth.registrar(u,"CONSULTAR_CDP",id+"/"+codigo);
            return descarga("CPS-"+id+"-"+codigo+".pdf","application/pdf",pdf);
        }
        if(tipo.equals("modelo"))permiso(si(item,"modelo")&&"CANDIDATO".equals(item.get("rol")));
        var l=db.queryForList("""
             select id,huella,contenido from soporte_evento where candidatura=? and codigo=? and accion=?
                and (?::bigint is null or id=?) order by id desc limit 1
            """,r.get("candidato"),codigo,tipo.equals("archivo")?"ARCHIVO":"MODELO",version,version);
        validar(!l.isEmpty(),"No hay un archivo para esa versión.");
        var e=l.getFirst();var bytes=(byte[])e.get("contenido");
        validar(sha(bytes).equals(e.get("huella")),"El documento no coincide con la versión archivada.");
        auth.registrar(u,"CONSULTAR_SOPORTE",id+"/"+codigo+"/"+e.get("id"));
        return descarga("CPS-"+id+"-"+codigo+"-v"+e.get("id")+".pdf","application/pdf",bytes);
    }
    @GetMapping("/procedimiento")
    ResponseEntity<byte[]> procedimiento(Principal p,@PathVariable int y)throws IOException{
        actor(p,y);return descarga("P-GC-004-V7.pdf","application/pdf",new ClassPathResource("estudios/P-GC-004-V7.pdf").getContentAsByteArray());
    }
}
