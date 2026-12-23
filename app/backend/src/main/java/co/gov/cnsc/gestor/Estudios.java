package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Presupuesto.descarga;
import java.io.IOException;
import java.security.Principal;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Flujo por contrato. Conserva los archivos y decisiones por revisión, en paralelo al presupuesto. */
@RestController
@RequestMapping("/api/{y}/estudios")
class Estudios {
    private static final String DOCX="application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final List<String> CAMPOS=List.of("antecedente","referenciaAnterior","objetoAnterior",
        "obligacionesAnteriores","cambio","soporteNuevo","necesidadTexto","alcance","justificacion",
        "entregables","perfil","plazo","valor","supervision","objeto","obligaciones",
        "objetivo","estrategia","meta","formaPago");
    private static final List<String> EVIDENCIA=List.of("modelo","analisis","alertas","iaUsada","iaDeclarada","objetoIA","obligacionesIA");
    private static final Set<String> ESTADOS_EDICION=Set.of("BORRADOR","DEVUELTO");
    private final Gestor auth;
    private final JdbcTemplate db;
    private final Planeacion s;
    private final IaEstudio ia;
    private final TransactionTemplate tx;

    Estudios(Gestor auth,Planeacion s,IaEstudio ia,TransactionTemplate tx){
        this.auth=auth;this.s=s;this.db=s.db;this.ia=ia;this.tx=tx;
    }
    private Actor actor(Principal p,int y){
        anio(y);var u=auth.actor(p);
        permiso(u.enlace()||Set.of("JEFEOAJ","OAJ").contains(u.rol()));
        return u;
    }
    private static long identificador(Object n){
        try{long id=Long.parseLong(Objects.toString(n,""));if(id>0)return id;}
        catch(NumberFormatException omitida){}
        throw new IllegalArgumentException("Seleccione una necesidad y una referencia del contrato.");
    }
    private static String campo(Map<String,?> d,String nombre,int max){
        String v=texto(d,nombre);
        validar(v.length()<=max&&v.chars().noneMatch(c->c<32&&c!=9&&c!=10&&c!=13),"Revise el contenido de "+nombre+".");
        return v;
    }
    private Map<String,Object> bandeja(Actor u,int y){
        var b=new LinkedHashMap<String,Object>();
        boolean jefe=u.rol().equals("JEFEOAJ");
        b.put("ia",ia.disponible());b.put("modelo",ia.modelo());
        b.put("filas",db.queryForList("""
            select id,revision,contrato,area,necesidad,estado,datos->>'objeto' as objeto,
                   autor,responsable,(base<>vigente or estado_necesidad='ARCHIVADA') as desactualizado
            from estudio_actual where vigencia=? and
            (area=? or ? or (revisor=? and estado<>'BORRADOR')) order by instante desc,id desc
            """,y,u.area(),jefe,u.usuario()));
        b.put("necesidades",db.queryForList("""
            select n.id,n.area,n.objeto,n.datos->>'perfil' as perfil,
                (n.datos->>'duracion')::numeric as duracion,n.estado
            from necesidad n where n.vigencia=? and n.estado<>'ARCHIVADA' and
              (n.area=? or exists(select 1 from estudio_actual e where e.necesidad=n.id
                 and (? or (e.revisor=? and e.estado<>'BORRADOR'))))
            order by n.id
            """,y,u.area(),jefe,u.usuario()));
        if(u.enlace())b.put("anteriores",db.queryForList("""
            select contrato,datos->>'objeto' as objeto,datos->>'obligaciones' as obligaciones
            from estudio_actual where area=? and vigencia=? and estado='REVISADO' and base=vigente
            and estado_necesidad<>'ARCHIVADA' order by contrato
            """,u.area(),y-1));
        if(jefe){
            b.put("asignaciones",db.queryForList("""
                select a.codigo as area,coalesce(j.usuario,'') as usuario,coalesce(j.nombre,'') as nombre
                from area a left join enlace_juridico j on j.area=a.codigo and j.vigencia=? order by a.codigo
                """,y));
            b.put("juridicos",db.queryForList("select usuario,nombre from cuenta where activa and rol='OAJ' order by nombre,usuario"));
        }
        return b;
    }
    @GetMapping Map<String,Object> listar(Principal p,@PathVariable int y){return bandeja(actor(p,y),y);}
    @PostMapping("/asignar") @Transactional
    Map<String,Object> asignar(Principal p,@PathVariable int y,@RequestBody Map<String,String> d){
        s.bloquear(y);
        var u=actor(p,y);permiso(u.rol().equals("JEFEOAJ"));
        String area=texto(d,"area"),revisor=texto(d,"usuario");
        validar(!db.queryForList("select codigo from area where codigo=?",area).isEmpty(),"Seleccione la dependencia.");
        validar(!db.queryForList("select usuario from cuenta where usuario=? and rol='OAJ' and activa for share",revisor).isEmpty(),
                "Seleccione un enlace jurídico activo de la OAJ.");
        db.update("insert into reparto_juridico(vigencia,area,revisor,jefe) values (?,?,?,?)",y,area,revisor,u.usuario());
        auth.registrar(u,"REPARTO_OAJ",y+"/"+area+"/"+revisor);
        return bandeja(u,y);
    }
    private record Ficha(Map<String,Object> r,Map<String,Object> d){
        long id(){return (long)r.get("id");}
        int rev(){return (int)r.get("revision");}
        String estado(){return texto(r,"estado");}
        String adjunto(){return (String)r.get("adjunto");}
        boolean cambio(){return !r.get("base").equals(r.get("vigente"))||"ARCHIVADA".equals(r.get("estado_necesidad"));}
        void editar(Actor u,Object revision,boolean actualizar){
            u.areaPropia(texto(r,"area"));conflicto(String.valueOf(rev()).equals(String.valueOf(revision)));
            validar(!"ARCHIVADA".equals(r.get("estado_necesidad")),"La necesidad está archivada.");
            permiso(ESTADOS_EDICION.contains(estado())||(actualizar&&cambio()));
            validar(actualizar||!cambio(),"Actualice primero la ficha porque cambió la necesidad.");
        }
    }
    private Ficha cargar(Actor u,int y,long id){
        var filas=db.queryForList("""
            select * from estudio_actual where id=? and vigencia=?
            and (area=? or ? or (revisor=? and estado<>'BORRADOR'))
            """,id,y,u.area(),u.rol().equals("JEFEOAJ"),u.usuario());
        permiso(!filas.isEmpty());
        var r=filas.getFirst();return new Ficha(r,s.mapa(r.remove("datos")));
    }
    private Map<String,Object> comparar(Map<String,Object> d){
        return IaEstudio.comparar(texto(d,"objetoAnterior"),texto(d,"objeto"));
    }
    private static final List<String> INSUMOS=List.of("antecedente","referenciaAnterior","objetoAnterior",
            "obligacionesAnteriores","cambio","soporteNuevo","necesidadTexto","alcance","justificacion","entregables","perfil");
    private static boolean mismosInsumos(Map<String,Object> a,Map<String,Object> b){
        return INSUMOS.stream().allMatch(k->Objects.equals(a.get(k),b.get(k)));
    }

    /** La prueba de procedencia se recupera del historial inmutable de la misma ficha y contexto. */
    private boolean propuestaVigente(Ficha f){
        if(!Boolean.TRUE.equals(f.d.get("iaUsada"))||f.cambio())return false;
        var eventos=db.queryForList("""
            select accion,datos,base from estudio_version where estudio=? and revision<=?
            and accion in ('PROPUESTA_IA','IA_DECLARADA') order by revision desc limit 1
            """,f.id(),f.rev());
        if(eventos.isEmpty())return false;
        var e=eventos.getFirst();var prueba=s.mapa(e.get("datos"));
        return Objects.equals(e.get("base"),f.r.get("base"))&&mismosInsumos(prueba,f.d)
                &&Objects.equals(prueba.get("iaDeclarada"),"IA_DECLARADA".equals(e.get("accion")))
                &&EVIDENCIA.stream().allMatch(k->prueba.containsKey(k)&&Objects.equals(prueba.get(k),f.d.get(k)))
                &&List.of("modelo","objeto","obligaciones","analisis").stream().noneMatch(k->texto(prueba,k).isBlank())
                &&texto(prueba,"objeto").equals(texto(prueba,"objetoIA"))
                &&texto(prueba,"obligaciones").equals(texto(prueba,"obligacionesIA"));
    }
    private record Control(boolean objeto,boolean obligaciones,boolean notaArea,boolean notaJuridica,List<String> avisos){}
    private Control control(Ficha f){
        var d=f.d;var avisos=new ArrayList<String>();
        boolean usada=Boolean.TRUE.equals(d.get("iaUsada"));
        boolean objeto=usada&&!IaEstudio.mismoTexto(texto(d,"objeto"),texto(d,"objetoIA"));
        boolean obligaciones=usada&&!IaEstudio.mismoTexto(texto(d,"obligaciones"),texto(d,"obligacionesIA"));
        if(objeto)avisos.add("El objeto actual cambió frente a la propuesta inicial de IA.");
        if(obligaciones)avisos.add("Las obligaciones actuales cambiaron frente a la propuesta inicial de IA.");
        if(d.containsKey("objetoPrevioWord"))avisos.add("El Word sustituyó el objeto que había guardado el área.");
        if(d.containsKey("obligacionesPreviasWord"))avisos.add("El Word sustituyó las obligaciones que había guardado el área.");
        // Los estudios de la misma área son señales de cotejo. El antecedente decisivo es el contrato suscrito.
        int anterior=(int)f.r.get("vigencia")-1;
        String actual=texto(d,"objeto"),referencia=texto(d,"referenciaAnterior");
        if(!actual.isBlank()&&anterior>=2026){
            var coincidencias=new ArrayList<String>();
            for(var previo:db.queryForList("""
                select contrato,datos->>'objeto' as objeto from estudio_actual
                where area=? and vigencia=? and estado='REVISADO' and base=vigente
                    and estado_necesidad<>'ARCHIVADA' order by contrato
                """,f.r.get("area"),anterior)){
                String ref=texto(previo,"contrato"),antes=texto(previo,"objeto");
                if(ref.equalsIgnoreCase(referencia)&&!IaEstudio.mismoTexto(antes,texto(d,"objetoAnterior")))
                    avisos.add("El objeto transcrito difiere del estudio previo "+ref+". Coteje el contrato firmado.");
                var c=IaEstudio.comparar(antes,actual);
                if(Boolean.TRUE.equals(c.get("similar"))&&(!ref.equalsIgnoreCase(referencia)
                        ||!IaEstudio.mismoTexto(antes,texto(d,"objetoAnterior"))))
                    coincidencias.add(ref+" ("+c.get("porcentaje")+" %)");
            }
            if(!coincidencias.isEmpty())avisos.add("Coteje posibles antecedentes del área en "+anterior+" · "+
                    String.join(", ",coincidencias)+". Verifique la referencia y el objeto del contrato suscrito.");
        }
        boolean area=!avisos.isEmpty();
        if(Boolean.TRUE.equals(IaEstudio.comparar(texto(d,"obligacionesAnteriores"),texto(d,"obligaciones")).get("similar")))
            avisos.add("Las obligaciones finales se parecen a las de la vigencia anterior. Revise la continuidad material.");
        return new Control(objeto,obligaciones,area,!avisos.isEmpty()||Boolean.TRUE.equals(comparar(d).get("similar")),avisos);
    }

    private Map<String,Object> vista(Ficha f){
        var salida=new LinkedHashMap<>(f.d);
        for(String k:List.of("id","revision","necesidad","contrato","area","vigencia","estado","autor","responsable","nota"))
            salida.put(k,f.r.get(k));
        salida.put("archivo",f.adjunto()!=null);salida.put("desactualizado",f.cambio());
        salida.put("iaUsada",propuestaVigente(f));
        var revision=control(f);
        salida.put("avisosRevision",revision.avisos());
        salida.put("requiereNotaArea",revision.notaArea());salida.put("requiereNotaJuridica",revision.notaJuridica());
        salida.put("objetoEditado",revision.objeto());salida.put("obligacionesEditadas",revision.obligaciones());
        salida.put("comparacion",comparar(f.d));
        salida.put("historial",db.queryForList("""
            select revision,autor,accion,nota,instante,adjunto is not null as archivo,estado
            from estudio_version where estudio=? order by revision desc
            """,f.id()));
        return salida;
    }
    @GetMapping("/{id}") Map<String,Object> detalle(Principal p,@PathVariable int y,@PathVariable long id){
        return vista(cargar(actor(p,y),y,id));
    }
    private Map<String,Object> registrar(Actor u,int y,long id,int revision,String estado,
            Map<String,Object> d,String base,String adjunto,String accion,String nota){
        db.update("""
            insert into estudio_version(estudio,revision,estado,datos,base,adjunto,accion,autor,nota)
            values(?,?,?,?::jsonb,?,?,?,?,?)
            """,id,revision,estado,s.serializar(d),base,adjunto,accion,u.usuario(),nota);
        return vista(cargar(u,y,id));
    }
    private Map<String,Object> version(Actor u,int y,Ficha f,String estado,String archivo,String accion,String nota){
        return registrar(u,y,f.id(),f.rev()+1,estado,f.d,texto(f.r,"vigente"),archivo,accion,nota);
    }

    @PostMapping @Transactional
    Map<String,Object> guardar(Principal p,@PathVariable int y,@RequestBody Map<String,Object> entrada){
        s.bloquear(y);var u=actor(p,y);permiso(u.enlace());
        long necesidad=identificador(entrada.get("necesidad"));
        var bases=db.queryForList("select base_estudio(datos) from necesidad where id=? and area=? and vigencia=? and estado<>'ARCHIVADA'",String.class,necesidad,u.area(),y);
        permiso(!bases.isEmpty());
        String contrato=campo(entrada,"contrato",120).replaceAll("[\\s\\p{Z}]+"," ").strip();
        validar(!contrato.isBlank(),"Indique una referencia única para este contrato.");
        var d=new LinkedHashMap<String,Object>();
        for(String k:CAMPOS)d.put(k,campo(entrada,k,24000));
        String estado=texto(d,"antecedente");
        validar(Set.of("NUEVO","EXISTE","PENDIENTE").contains(estado),"Verifique el antecedente contractual.");
        if(!estado.equals("EXISTE"))for(String k:List.of("referenciaAnterior","objetoAnterior","obligacionesAnteriores","cambio"))d.put(k,"");
        if(!estado.equals("NUEVO"))d.put("soporteNuevo","");
        if(texto(entrada,"id").isEmpty()||texto(entrada,"id").equals("0")){
            long id=db.queryForObject("insert into estudio(necesidad,contrato,vigencia,area) values(?,?,?,?) returning id",Long.class,necesidad,contrato,y,u.area());
            return registrar(u,y,id,1,"BORRADOR",d,bases.getFirst(),null,"CREAR","");
        }
        var f=cargar(u,y,identificador(entrada.get("id")));
        f.editar(u,entrada.get("revision"),true);
        validar(contrato.equals(f.r.get("contrato"))&&Long.valueOf(necesidad).equals(f.r.get("necesidad")),
                "La referencia y la necesidad identifican el contrato. Cree otra ficha para un contrato distinto.");
        // Una corrección del área conserva la propuesta original como evidencia. Si cambian
        // sus antecedentes o insumos, se debe generar y verificar una propuesta nueva.
        boolean mismoContexto=!f.cambio()&&mismosInsumos(f.d,d);
        if(mismoContexto)for(String k:EVIDENCIA)if(f.d.containsKey(k))d.put(k,f.d.get(k));
        return registrar(u,y,f.id(),f.rev()+1,"BORRADOR",d,bases.getFirst(),null,"EDITAR","");
    }

    private void verificarAntecedente(Map<String,Object> d){
        if("EXISTE".equals(d.get("antecedente"))){
            validar(!texto(d,"referenciaAnterior").isBlank()&&IaEstudio.conContenido(texto(d,"objetoAnterior"))
                    &&IaEstudio.conContenido(texto(d,"cambio")),
                    "Identifique el contrato anterior, su objeto y el cambio de fondo.");
        }else validar("NUEVO".equals(d.get("antecedente"))&&IaEstudio.conContenido(texto(d,"soporteNuevo")),
                "Coteje el antecedente o deje constancia de que es una necesidad nueva.");
    }

    private static void registrarPropuesta(Ficha f,Map<String,Object> propuesta,boolean declarada){
        f.d.remove("objetoPrevioWord");f.d.remove("obligacionesPreviasWord");
        f.d.putAll(propuesta);f.d.put("iaUsada",true);f.d.put("iaDeclarada",declarada);
        f.d.put("objetoIA",propuesta.get("objeto"));f.d.put("obligacionesIA",propuesta.get("obligaciones"));
    }

    @PostMapping("/{id}/ia")
    Map<String,Object> proponer(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> entrada){
        var u=actor(p,y);var inicial=cargar(u,y,id);
        inicial.editar(u,entrada.get("revision"),false);
        verificarAntecedente(inicial.d);
        var consulta=new LinkedHashMap<>(inicial.d);consulta.put("vigencia",y);
        // La consulta no retiene una transacción ni bloquea el trabajo de otras áreas.
        var propuesta=ia.proponer(consulta);
        return tx.execute(status->{
            s.bloquear(y);var actual=actor(p,y);var f=cargar(actual,y,id);
            f.editar(actual,inicial.rev(),false);
            registrarPropuesta(f,propuesta,false);
            return version(actual,y,f,"BORRADOR",null,"PROPUESTA_IA","");
        });
    }

    private String sello(Ficha f){
        var referencia=List.of(f.id(),f.rev(),f.r.get("vigencia"),f.r.get("area"),f.r.get("contrato"),f.r.get("base"),f.d);
        return sha(s.serializar(referencia).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @PostMapping("/{id}/consulta")
    Map<String,String> consulta(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> entrada){
        var u=actor(p,y);var f=cargar(u,y,id);
        f.editar(u,entrada.get("revision"),false);
        verificarAntecedente(f.d);
        var datos=new LinkedHashMap<>(f.d);datos.put("vigencia",y);
        var sello=sello(f);
        String consulta=ia.preparar(datos,sello);
        auth.registrar(u,"CONSULTA_IA",id+"/"+f.rev());
        return Map.of("consulta",consulta,"sello",sello);
    }

    @PostMapping("/{id}/respuesta") @Transactional
    Map<String,Object> incorporar(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> entrada){
        s.bloquear(y);var u=actor(p,y);var f=cargar(u,y,id);
        f.editar(u,entrada.get("revision"),false);
        verificarAntecedente(f.d);
        var datos=new LinkedHashMap<>(f.d);datos.put("vigencia",y);
        validar(Boolean.TRUE.equals(entrada.get("declarada")),
                "Confirme que la respuesta corresponde a esta consulta y procede de una IA autorizada.");
        validar(Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from bitacora where usuario=? and accion='CONSULTA_IA' and referencia=?)
            """,Boolean.class,u.usuario(),id+"/"+f.rev())),"Prepare primero la consulta de esta revisión.");
        var propuesta=ia.incorporar(datos,sello(f),campo(entrada,"respuesta",131072));
        registrarPropuesta(f,propuesta,true);
        return version(u,y,f,"BORRADOR",null,"IA_DECLARADA","");
    }

    @GetMapping("/{id}/word")
    ResponseEntity<byte[]> generar(Principal p,@PathVariable int y,@PathVariable long id){
        var u=actor(p,y);var f=cargar(u,y,id);
        validar(!f.cambio(),"Se debe actualizar el estudio frente a la necesidad.");
        validar(propuestaVigente(f),"Prepare una propuesta de IA para esta revisión antes de generar el Word.");
        var d=new LinkedHashMap<>(f.d);
        var n=s.una(u,(long)f.r.get("necesidad"));
        d.put("dependencia",db.queryForObject("select nombre from area where codigo=?",String.class,f.r.get("area")));
        d.put("vigencia",y);d.put("contrato",f.r.get("contrato"));
        d.put("idNecesidad",n.get("id"));d.put("idPaa",n.get("idPaa"));d.put("objetoPaa",n.get("objeto"));
        String perfil=texto(n,"perfil");
        if(!perfil.isBlank()){
            d.put("honorarios",texto(n,"fuente")+(Boolean.TRUE.equals(n.get("proyectada"))?" · proyección provisional":""));
            var tarifas=db.queryForList("select perfil as categoria,codigo as nivel,formacion as estudios,experiencia from tarifa where vigencia=? and codigo=?",n.get("base"),perfil);
            if(!tarifas.isEmpty()&&perfil.equalsIgnoreCase(texto(d,"perfil")))d.putAll(tarifas.getFirst());
        }
        return descarga("Borrador-F-GC-003-"+y+"-"+id+"-r"+f.rev()+".docx",DOCX,FormatoEstudio.generar(d));
    }
    @GetMapping("/plantilla") ResponseEntity<byte[]> plantilla(Principal p,@PathVariable int y)throws IOException{
        actor(p,y);return descarga("F-GC-003-V14.docx",DOCX,new ClassPathResource("estudios/F-GC-003.docx").getContentAsByteArray());
    }
    @GetMapping("/formatos") ResponseEntity<byte[]> formatos(Principal p,@PathVariable int y)throws IOException{
        actor(p,y);return descarga("precontractual.zip","application/zip",new ClassPathResource("estudios/formatos.zip").getContentAsByteArray());
    }
    @PostMapping("/{id}/archivo")
    Map<String,Object> adjuntar(Principal p,@PathVariable int y,@PathVariable long id,@RequestParam int revision,
                                     @RequestParam MultipartFile archivo)throws IOException{
        var responsable=actor(p,y);var inicial=cargar(responsable,y,id);inicial.editar(responsable,revision,false);
        validar(archivo.getSize()<=10*1024*1024&&Objects.toString(archivo.getOriginalFilename(),"").toLowerCase(Locale.ROOT).endsWith(".docx"),
                "Adjunte el F-GC-003 V14 en Word (.docx) de hasta 10 MB.");
        byte[] contenido=archivo.getBytes();String huella=sha(contenido);
        var lectura=FormatoEstudio.leer(contenido);
        if(lectura.containsKey("contratoDocumento")){
            validar(texto(lectura,"contratoDocumento").equals(texto(inicial.r,"contrato"))
                 && Integer.toString(y).equals(texto(lectura,"vigenciaDocumento")),
                 "El borrador identifica otro contrato o vigencia. Compruebe el archivo.");
        }
        return tx.execute(status->{
            s.bloquear(y);var u=actor(p,y);var f=cargar(u,y,id);
            f.editar(u,revision,false);
            db.update("insert into estudio_word(huella,estudio,contenido) values(?,?,?) on conflict do nothing",huella,id,contenido);
            validar(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from estudio_word where estudio=? and huella=?)",
                    Boolean.class,id,huella)),"Ese archivo ya se cargó para otro contrato.");
            var cambios=new ArrayList<String>();
            for(var k:List.of("objeto","obligaciones")){
                String previo=texto(f.d,k),nuevo=campo(lectura,k,24000);
                if(!previo.isBlank()&&!IaEstudio.mismoTexto(previo,nuevo)){
                    f.d.put(k.equals("objeto")?"objetoPrevioWord":"obligacionesPreviasWord",previo);
                    cambios.add(k);
                }
                f.d.put(k,nuevo);
            }
            String nota=cambios.isEmpty()?"":"El Word sustituyó los siguientes campos del numeral 4 · "+String.join(" y ",cambios)+".";
            return version(u,y,f,"BORRADOR",huella,"CARGAR_WORD",nota);
        });
    }

    @GetMapping("/{id}/archivo")
    ResponseEntity<byte[]> archivo(Principal p,@PathVariable int y,@PathVariable long id,@RequestParam(required=false) Integer revision){
        var u=actor(p,y);var f=cargar(u,y,id);int rev=revision==null?f.rev():revision;
        var respuestas=db.queryForList("""
            select w.contenido,w.huella from estudio_word w join estudio_version v
            on v.estudio=w.estudio and v.adjunto=w.huella where v.estudio=? and v.revision=?
            """,id,rev);
        validar(!respuestas.isEmpty(),"Esta revisión carece de archivo.");
        var r=respuestas.getFirst();byte[] b=(byte[])r.get("contenido");
        validar(sha(b).equals(r.get("huella")),"El contenido del documento cambió.");
        return descarga("Estudio-F-GC-003-"+y+"-"+id+"-r"+rev+".docx",DOCX,b);
    }
    private Control verificarEstudio(Ficha f){
        validar(!f.cambio(),"La necesidad cambió. Actualice el estudio.");
        verificarAntecedente(f.d);
        validar(propuestaVigente(f),"Prepare la propuesta de objeto y obligaciones con IA para los insumos actuales.");
        validar(f.adjunto()!=null&&IaEstudio.conContenido(texto(f.d,"objeto"))&&IaEstudio.conContenido(texto(f.d,"obligaciones")),
               "Cargue el Word de este contrato y revise el numeral 4.");
        validar(!Boolean.TRUE.equals(comparar(f.d).get("igual")),
               "Se repite el objeto del año anterior. Verifique el cambio de fondo con la dependencia.");
        var archivos=db.queryForList("select contenido from estudio_word where estudio=? and huella=?",byte[].class,f.id(),f.adjunto());
        validar(archivos.size()==1&&sha(archivos.getFirst()).equals(f.adjunto()),"No coincide el archivo del estudio.");
        var word=FormatoEstudio.leer(archivos.getFirst());
        validar(List.of("objeto","obligaciones").stream().allMatch(k->texto(word,k).equals(texto(f.d,k))),
               "El numeral 4 del Word difiere del registrado. Cargue el estudio corregido.");
        return control(f);
    }
    @PostMapping("/{id}/accion") @Transactional
    Map<String,Object> decidir(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> entrada){
        s.bloquear(y);var u=actor(p,y);var f=cargar(u,y,id);
        conflicto(texto(entrada,"revision").equals(Integer.toString(f.rev())));
        String accion=texto(entrada,"accion"),nota=campo(entrada,"nota",12000);
        if("ENVIAR".equals(accion)){
            u.areaPropia(texto(f.r,"area"));
            permiso(ESTADOS_EDICION.contains(f.estado()));
            validar(!"DEVUELTO".equals(f.estado()),"Cargue la versión corregida antes de reenviar.");
            var control=verificarEstudio(f);
            validar(!control.notaArea()||IaEstudio.conContenido(nota),
                    "Explique los cambios del numeral 4 o el cotejo de antecedentes antes del envío.");
            return version(u,y,f,"EN_REVISION",f.adjunto(),accion,nota);
        }
        permiso("OAJ".equals(u.rol())&&u.usuario().equals(f.r.get("revisor"))&&"EN_REVISION".equals(f.estado()));
        if("DEVOLVER".equals(accion)){
            validar(!nota.isBlank(),"Registre las observaciones para que el área las atienda.");
            return registrar(u,y,id,f.rev()+1,"DEVUELTO",f.d,texto(f.r,"base"),f.adjunto(),accion,nota);
        }
        validar("REVISAR".equals(accion),"Seleccione observaciones o visto bueno.");
        var control=verificarEstudio(f);
        validar(!control.notaJuridica()||IaEstudio.conContenido(nota),
                "Documente la revisión del numeral 4, sus cambios y la diferencia de fondo frente al antecedente.");
        return version(u,y,f,"REVISADO",f.adjunto(),accion,nota);
    }
}
