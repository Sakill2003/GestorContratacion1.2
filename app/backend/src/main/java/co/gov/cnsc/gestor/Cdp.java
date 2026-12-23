package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Cuadre.*;
import static co.gov.cnsc.gestor.Presupuesto.descarga;
import java.io.IOException;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** El gestor prepara el F-GF-001. El CDP es el documento que expide Gestión Financiera. */
@RestController
@RequestMapping("/api/{y}/cdp")
@Transactional
class Cdp {
    private static final String XLSX="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final List<String> CAMPOS=List.of("fecha","solicitante","cargo","objetivo","anexos",
            "plazo","honorarios","proyecto","producto","convocatoria","observaciones","profesional",
            "responsableOap","responsableDac","ordenador","viabilidad");
    private static final Map<String,String> DESTINO=Map.of("ENVIAR","REVISION_OAJ","REVISAR","CONTROL",
            "AVALAR","PARA_FIRMA","DEVOLVER","DEVUELTA","SOLICITUD","RADICADA","CDP","EXPEDIDA","GUARDAR","BORRADOR");
    private final Gestor auth;
    private final Planeacion s;
    private final Presupuesto presupuesto;
    private final JdbcTemplate db;
    private final ControlesPrevios controles;
    Cdp(Gestor auth,Planeacion s,Presupuesto presupuesto,ControlesPrevios controles){
        this.auth=auth;this.s=s;this.presupuesto=presupuesto;this.db=s.db;this.controles=controles;
    }

    boolean vigente(long estudio,int y,String huellaPresupuesto){
        s.bloquear(y);
        if(!Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from cdp_actual c where c.estudio=? and c.vigencia=?
                  and c.huella_presupuesto=? and c.estado='EXPEDIDA'
                  and (select count(distinct codigo) from v_soporte_cdp where estudio=c.estudio)=2)
                """,Boolean.class,estudio,y,huellaPresupuesto)))return false;
        var informe=(Map<?,?>)presupuesto.vistaInstitucional(y).get("informe");
        return "CONCILIADO".equals(informe.get("estado"))&&huellaPresupuesto.equals(informe.get("huella"))
                &&controles.vigentes(y,estudio,huellaPresupuesto);
    }

    private record Contexto(Actor usuario,int y,String huella,String estado,Map<String,Object> expediente,List<String> alertas){}
    @SuppressWarnings("unchecked")
    private Contexto contexto(Principal p,int y,boolean exigir){
        var u=auth.actor(p);
        permiso(Set.of("ENLACE","OAJ","OAP","DAC").contains(u.rol()));
        s.bloquear(y);
        var v=presupuesto.vistaInstitucional(y);
        var exp=(Map<String,Object>)v.get("expediente");
        var inf=(Map<String,Object>)v.get("informe");
        List<String> alertas=new ArrayList<>();
        var nombres=List.of("presupuesto nacional","decreto de liquidación y anexo",
                "resolución de adopción","resolución de desagregación");
        var actos=filas(exp,"actos");
        for(int i=0;i<4;i++){
            var a=actos.get(i);
            if(!Boolean.TRUE.equals(a.get("verificado")) || texto(a,"sha256").isBlank()
                    || !presupuesto.existe(y,TIPOS.get(i),texto(a,"sha256")))
                alertas.add("Falta cotejar el PDF de "+y+" · "+nombres.get(i)+".");
        }
        if(!Objects.equals(inf.get("nivel"),4)||!List.of().equals(inf.get("faltan"))||!List.of().equals(inf.get("cuentas")))
            alertas.add("Revise el cuadre de los cuatro actos de la sección 3801 y sus partidas.");
        if(!"CONCILIADO".equals(inf.get("estado"))||!Boolean.TRUE.equals(inf.get("conciliable")))
            alertas.add("Se requieren la conciliación y ambas conformidades de OAP y DAC sobre la revisión vigente.");
        if(alertas.isEmpty()&&!Boolean.TRUE.equals(db.queryForObject("""
              select exists(select from paa_corte c join paa_aprobacion a using(vigencia,version)
                where c.vigencia=? and c.huella=?)
              """,Boolean.class,y,texto(inf,"huella"))))
            alertas.add("Registre el soporte de aprobación de la versión conciliada vigente del PAA.");
        if(exigir)validar(alertas.isEmpty(),String.join(" ",alertas));
        return new Contexto(u,y,texto(inf,"huella"),texto(inf,"estado"),exp,alertas);
    }

    private static boolean permisoFila(Actor u,Map<String,Object> r){
        return switch(u.rol()){
            case "ENLACE" -> u.area().equals(r.get("area"));
            case "OAJ" -> u.usuario().equals(r.get("revisor"));
            case "OAP" -> "INVERSION".equals(r.get("gasto"));
            case "DAC" -> true;
            default -> false;
        };
    }

    private List<Map<String,Object>> contratos(Contexto c,long id){
        return db.queryForList("""
            select e.id,e.necesidad,e.contrato,e.area,a.nombre as dependencia,e.revisor,
                e.revision as rev_estudio,e.datos->>'objeto' as objeto,e.datos->>'valor' as valor,
                e.datos->>'objetivo' as objetivo, e.datos->>'plazo' as plazo,
                (e.estado='REVISADO' and e.base=e.vigente and e.estado_necesidad='PRIORIZADA'
                    and e.adjunto is not null) as apto,
                n.datos->>'gasto' as gasto,n.datos->>'producto' as producto,n.datos->>'proyecto' as proyecto,
                n.datos->>'mensual' as honorarios,n.actual,n.futura,
                coalesce(v.revision,0) as revision,coalesce(v.estado,'SIN_SOLICITUD') as estado,
                v.revision_estudio,v.huella_presupuesto,v.datos,v.solicitud,v.numero_cdp,v.fecha_cdp
            from estudio_actual e join necesidad n on n.id=e.necesidad
            join area a on a.codigo=e.area left join cdp_actual v on v.estudio=e.id
            where e.vigencia=? and (?=0 or e.id=?) and
                ((e.estado='REVISADO' and e.base=e.vigente and e.estado_necesidad='PRIORIZADA'
                and e.adjunto is not null) or v.estudio is not null)
            order by e.area,e.contrato
            """,c.y,id,id).stream().filter(r->permisoFila(c.usuario,r)).toList();
    }

    private static boolean antiguo(Contexto c,Map<String,Object> r){
        return !Boolean.TRUE.equals(r.get("apto")) || ((int)r.get("revision")>0 &&
                (!c.huella.equals(r.get("huella_presupuesto"))||!Objects.equals(r.get("rev_estudio"),r.get("revision_estudio"))));
    }
    private static boolean editable(Contexto c,Map<String,Object> r){
        var estado=texto(r,"estado");
        return c.usuario.enlace() && Boolean.TRUE.equals(r.get("apto"))
                && (Set.of("SIN_SOLICITUD","BORRADOR","DEVUELTA").contains(estado)
                    || antiguo(c,r)&&!Set.of("RADICADA","EXPEDIDA").contains(estado));
    }
    private static List<String> acciones(Contexto c,Map<String,Object> r){
        var rol=c.usuario.rol();
        if(antiguo(c,r))return "DAC".equals(rol)&&"RADICADA".equals(r.get("estado"))?List.of("DEVOLVER"):List.of();
        return switch(texto(r,"estado")){
            case "BORRADOR" -> c.usuario.enlace()?List.of("ENVIAR"):List.of();
            case "REVISION_OAJ" -> rol.equals("OAJ")?List.of("REVISAR","DEVOLVER"):List.of();
            case "CONTROL" -> rol.equals("INVERSION".equals(r.get("gasto"))?"OAP":"DAC")?List.of("AVALAR","DEVOLVER"):List.of();
            case "PARA_FIRMA" -> rol.equals("DAC")?List.of("SOLICITUD","DEVOLVER"):List.of();
            case "RADICADA" -> rol.equals("DAC")?List.of("CDP"):List.of();
            default -> List.of();
        };
    }

    private static BigDecimal contractual(Map<String,Object> r){
        try{return pesos(r.get("valor"));}catch(IllegalArgumentException ex){return cero;}
    }
    private ControlesPrevios.Resultado previos(Contexto c,Map<String,Object> r){
        return controles.evaluar(c.usuario,c.y,(long)r.get("id"),c.huella);
    }
    private Map<String,Object> resumen(Contexto c,Map<String,Object> r){
        return resumen(c,r,previos(c,r).pendientes());
    }
    private Map<String,Object> resumen(Contexto c,Map<String,Object> r,List<String> pendientes){
        var d=new LinkedHashMap<String,Object>();
        for(String k:List.of("id","necesidad","contrato","area","dependencia","objeto","estado","revision","gasto"))d.put(k,r.get(k));
        d.put("valor",contractual(r));d.put("desactualizado",antiguo(c,r));
        d.put("controlesPendientes",pendientes);
        d.put("acciones",acciones(c,r).stream().filter(a->pendientes.isEmpty()||"DEVOLVER".equals(a)).toList());
        d.put("puedeEditar",pendientes.isEmpty()&&editable(c,r));
        d.put("puedeDescargar",pendientes.isEmpty()&&(int)r.get("revision")>0&&!antiguo(c,r)&&!"DEVUELTA".equals(r.get("estado")));
        return d;
    }

    @GetMapping Map<String,Object> listar(Principal p,@PathVariable int y){
        var c=contexto(p,y,false);
        List<Map<String,Object>> visibles=c.alertas.isEmpty()?contratos(c,0):List.of();
        var ids=visibles.stream().map(r->(Long)r.get("id")).toList();
        var lote=controles.lote(c.usuario.rol(),c.y,ids,c.huella);
        var filas=visibles.stream().map(r->resumen(c,r,lote.get(r.get("id")).pendientes())).toList();
        return Map.of("habilitado",c.alertas.isEmpty(),"alertas",c.alertas,"estado",c.estado,"filas",filas);
    }

    private Map<String,Object> obtener(Contexto c,long id){
        var rows=contratos(c,id);
        permiso(id>0&&rows.size()==1);
        return rows.getFirst();
    }

    record Linea(String rubro,String linea){
        Linea(Map<String,Object> d){this(texto(d,"rubro"),texto(d,"linea"));}
    }
    record Cupo(Map<Linea,BigDecimal> porLinea,BigDecimal actual,BigDecimal futura,Map<Linea,String> soportes,Map<Linea,BigDecimal> futuras){}
    private Cupo cupo(Contexto c, Map<String,Object> r){
        // El balance institucional ya descontó el plan. Cada contrato consume su parte de la necesidad.
        var reservadas=db.queryForList("""
            select v.datos::text from cdp_actual v join estudio e on e.id=v.estudio
            where e.necesidad=? and e.id<>? and v.vigencia=?
              and v.estado in ('REVISION_OAJ','CONTROL','PARA_FIRMA','RADICADA','EXPEDIDA')
            """,String.class,r.get("necesidad"),r.get("id"),c.y);
        return calcularCupo(texto(r,"necesidad"),filas(c.expediente,"distribucion"),
                reservadas.stream().map(s::mapa).toList(),pesos(r.get("actual")),pesos(r.get("futura")));
    }

    static Cupo calcularCupo(String id,List<Map<String,Object>> distribucion,List<Map<String,Object>> otras,
            BigDecimal actual,BigDecimal futura){
        var disponibles=new LinkedHashMap<Linea,BigDecimal>();
        var soportes=new HashMap<Linea,String>();
        var cuotas=new LinkedHashMap<Linea,BigDecimal>();
        long partes=distribucion.stream().filter(d->id.equals(texto(d,"id"))).count();
        boolean desglosada=partes==1||distribucion.stream().anyMatch(d->id.equals(texto(d,"id"))&&!texto(d,"futura").isBlank());
        for(var d:distribucion){
            if(!id.equals(texto(d,"id"))||"NO APLICA".equalsIgnoreCase(texto(d,"linea")))continue;
            var k=new Linea(d);disponibles.merge(k,pesos(d.get("valor")),BigDecimal::add);
            if(desglosada)cuotas.merge(k,Cuadre.futura(d,Map.of("futura",futura),(int)partes),BigDecimal::add);
            if(!texto(d,"soporteVF").isEmpty())soportes.put(k,texto(d,"soporteVF"));
        }
        for(var otro:otras)for(var d:filas(otro,"distribucion")){
            var k=new Linea(d);var v=pesos(d.get("valor"));
            if(disponibles.containsKey(k))disponibles.merge(k,v.negate(),BigDecimal::add);
            else if(v.signum()>0)actual=cero;
            var vf=pesos(d.getOrDefault("futura",0));
            actual=actual.subtract(v);futura=futura.subtract(vf);
            if(desglosada&&vf.signum()>0)cuotas.merge(k,vf.negate(),BigDecimal::add);
        }
        return new Cupo(disponibles,actual,futura,soportes,cuotas);
    }

    private Map<String,Object> guardado(Map<String,Object> r){
        return r.get("datos")==null?new LinkedHashMap<>():s.mapa(r.get("datos"));
    }
    private Map<String,Object> detalle(Contexto c,Map<String,Object> r){
        var f=resumen(c,r);
        var guardado=guardado(r);
        boolean ajustar=antiguo(c,r)&&editable(c,r);
        for(String k:CAMPOS)f.put(k,texto(guardado,k));
        for(String k:List.of("objetivo","plazo","honorarios","proyecto","producto"))
            if(ajustar||texto(f,k).isBlank())f.put(k,texto(r,k));
        f.put("total",f.get("valor"));f.put("vigencia",c.y);
        f.put("huellaPresupuesto",c.huella);f.put("revisionEstudio",r.get("rev_estudio"));
        f.put("numeroCdp",texto(r,"numero_cdp"));f.put("fechaCdp",texto(r,"fecha_cdp"));
        f.put("solicitudFirmada",r.get("solicitud")!=null);f.put("cdpExpedido",r.get("numero_cdp")!=null);
        var cupo=cupo(c,r);var lineas=new ArrayList<Map<String,Object>>();
        var previas=new LinkedHashMap<Linea,Map<String,Object>>();
        if(!ajustar)for(var d:filas(guardado,"distribucion"))previas.put(new Linea(d),d);
        var llaves=new LinkedHashSet<>(cupo.porLinea.keySet());llaves.addAll(previas.keySet());
        var resta=contractual(r);
        for(Linea k:llaves){
            var d=new LinkedHashMap<String,Object>();
            var max=cupo.porLinea.getOrDefault(k,cero).max(cero);
            BigDecimal sugerido=previas.isEmpty()?resta.min(max):cero;
            resta=resta.subtract(sugerido);
            d.put("rubro",k.rubro);d.put("linea",k.linea);d.put("uso","");
            d.put("valor",sugerido);d.put("futura",0);d.put("soporteVF",cupo.soportes.getOrDefault(k,""));d.put("recursoFuturo","");
            d.putAll(previas.getOrDefault(k,Map.of()));d.put("disponible",max);d.put("cupoFuturo",cupo.futuras.getOrDefault(k,cupo.futura).max(cero));lineas.add(d);
        }
        f.put("distribucion",lineas);f.put("disponibleFutura",cupo.futura.max(cero));
        f.put("historial",db.queryForList("""
            select revision,accion,autor,instante,nota from cdp_version
            where estudio=? order by revision desc
            """,r.get("id")));
        return f;
    }
    @GetMapping("/{id}") Map<String,Object> ver(Principal p,@PathVariable int y,@PathVariable long id){
        var c=contexto(p,y,true);return detalle(c,obtener(c,id));
    }

    static LocalDate fecha(String dato,int y){
        try{
            var f=LocalDate.parse(dato);
            validar(f.getYear()==y,"La fecha debe pertenecer a la vigencia seleccionada.");
            return f;
        }catch(java.time.DateTimeException ex){throw new IllegalArgumentException("Indique una fecha válida.");}
    }
    private static String campo(Map<String,Object> d,String k){
        var v=texto(d,k);validar(v.length()<=6000&&!v.contains("\0"),"Revise "+k+".");return v;
    }

    static List<Map<String,Object>> validarDistribucion(Map<String,Object> entrada,Cupo cupo,BigDecimal total,boolean inversion){
        var resultado=new ArrayList<Map<String,Object>>();
        var usados=new HashSet<Linea>();
        BigDecimal valor=cero,futuro=cero;
        validar(total.signum()>0,"Complete el valor contractual en pesos enteros en el estudio.");
        validar(cupo.porLinea.values().stream().allMatch(v->v.signum()>=0),"Revise la distribución de los demás contratos de la necesidad.");
        validar(cupo.futuras.values().stream().allMatch(v->v.signum()>=0),"Revise las vigencias futuras de los demás contratos.");
        for(var d:filas(entrada,"distribucion")){
            var k=new Linea(d);
            validar(cupo.porLinea.containsKey(k)&&usados.add(k),"Revise el rubro, recurso y línea de PAA. Hay una imputación ajena o repetida.");
            var v=pesos(d.get("valor"));var f=pesos(d.getOrDefault("futura",0));
            if(v.signum()==0&&f.signum()==0)continue;
            validar(v.compareTo(cupo.porLinea.get(k))<=0,"El importe supera el saldo de la línea "+k.linea+" en "+k.rubro+".");
            validar(f.compareTo(cupo.futuras.getOrDefault(k,cupo.futura))<=0,"La vigencia futura supera el saldo de la línea "+k.linea+" en "+k.rubro+".");
            var uso=texto(d,"uso");
            validar(uso.matches(inversion?"1\\.3\\.(?:[5-9]|10)":"2\\.3\\.[1-6]"),"Seleccione un uso del F-GF-001 compatible con la clase de gasto.");
            String vf=f.signum()>0?campo(d,"soporteVF"):"";
            String recurso=f.signum()>0?campo(d,"recursoFuturo"):"";
            validar(f.signum()==0||!vf.isBlank(),"Identifique el soporte de vigencias futuras.");
            validar(recurso.isBlank()||recurso.equals("20")||(inversion&&recurso.equals("21")),"Revise el recurso futuro.");
            resultado.add(Map.of("rubro",k.rubro,"linea",k.linea,"uso",uso,"valor",v,"futura",f,"soporteVF",vf,"recursoFuturo",recurso));
            valor=valor.add(v);futuro=futuro.add(f);
        }
        validar(valor.compareTo(cupo.actual)<=0&&futuro.compareTo(cupo.futura)<=0,
                "La suma de los contratos supera el saldo de la necesidad en la vigencia actual o futura.");
        validar(total.compareTo(valor.add(futuro))==0,"La suma debe coincidir al peso con el valor contractual del estudio.");
        return resultado;
    }

    private record Anexo(byte[] pdf,String numero,LocalDate fecha){}
    private Map<String,Object> registrar(Contexto c,Map<String,Object> r,Map<String,Object> datos,
                                        String accion,String nota,Anexo anexo){
        int nueva=(int)r.get("revision")+1;
        Integer solicitud=switch(accion){
            case "SOLICITUD" -> nueva;
            case "CDP" -> (Integer)r.get("solicitud");
            default -> null;
        };
        var archivo=anexo==null?null:anexo.pdf;
        String digest=archivo==null?null:sha(archivo);
        if(archivo!=null)validar(!Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from cdp_version where huella=? and (estudio<>? or accion<>?))
            """,Boolean.class,digest,r.get("id"),accion)),
            "Ese PDF ya pertenece a otro contrato o tipo de documento.");
        db.update("""
            insert into cdp_version(estudio,revision,vigencia,revision_estudio,huella_presupuesto,estado,
                datos,accion,autor,nota,solicitud,huella,contenido,numero_cdp,fecha_cdp)
            values(?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?)
            """,r.get("id"),nueva,c.y,r.get("rev_estudio"),c.huella,DESTINO.get(accion),
                s.serializar(datos),accion,c.usuario.usuario(),nota,solicitud,digest,archivo,
                anexo==null?null:anexo.numero,anexo==null?null:anexo.fecha);
        return detalle(c,obtener(c,(long)r.get("id")));
    }

    private List<Map<String,Object>> revisar(Contexto c,Map<String,Object> r,Map<String,Object> entrada){
        return validarDistribucion(entrada,cupo(c,r),contractual(r),"INVERSION".equals(r.get("gasto")));
    }

    @PostMapping("/{id}")
    Map<String,Object> guardar(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> entrada){
        var c=contexto(p,y,true);var r=obtener(c,id);
        permiso(editable(c,r));
        previos(c,r).exigir();
        conflicto(texto(r,"revision").equals(texto(entrada,"revision"))
                && c.huella.equals(texto(entrada,"huellaPresupuesto"))
                && texto(r,"rev_estudio").equals(texto(entrada,"revisionEstudio")));
        var d=new LinkedHashMap<String,Object>();
        for(String k:CAMPOS)d.put(k,campo(entrada,k));
        for(String k:List.of("contrato","necesidad","dependencia","objeto","gasto"))d.put(k,r.get(k));
        d.put("vigencia",y);d.put("total",contractual(r));d.put("distribucion",revisar(c,r,entrada));
        fecha(texto(d,"fecha"),y);
        // La misma validación del Excel se aplica al guardar y al generar.
        FormatoCdp.generar(d);
        return registrar(c,r,d,"GUARDAR","",null);
    }

    @GetMapping("/{id}/xlsx")
    ResponseEntity<byte[]> generar(Principal p,@PathVariable int y,@PathVariable long id){
        var c=contexto(p,y,true);var r=obtener(c,id);
        validar(Boolean.TRUE.equals(resumen(c,r).get("puedeDescargar")),"Actualice y guarde la solicitud antes de descargar.");
        var d=guardado(r);revisar(c,r,d);
        return descarga("Solicitud-F-GF-001-"+y+"-"+id+"-r"+r.get("revision")+".xlsx",XLSX,FormatoCdp.generar(d));
    }

    @PostMapping("/{id}/accion")
    Map<String,Object> actuar(Principal p,@PathVariable int y,@PathVariable long id,@RequestBody Map<String,Object> entrada){
        var c=contexto(p,y,true);var r=obtener(c,id);
        conflicto(texto(r,"revision").equals(texto(entrada,"revision")));
        String accion=texto(entrada,"accion"),nota=campo(entrada,"nota");
        permiso(Set.of("ENVIAR","REVISAR","AVALAR","DEVOLVER").contains(accion)&&acciones(c,r).contains(accion));
        validar("ENVIAR".equals(accion)||!nota.isBlank(),"Registre la constancia de revisión o el motivo de la devolución.");
        var d=guardado(r);
        if(!"DEVOLVER".equals(accion)){
            previos(c,r).exigir();
            validar(!texto(r,"revisor").isBlank(),"Falta asignar el enlace de Gestión Contractual para el área.");
            revisar(c,r,d);
        }
        return registrar(c,r,d,accion,nota,null);
    }

    @PostMapping("/{id}/archivo")
    Map<String,Object> incorporar(Principal p,@PathVariable int y,@PathVariable long id,
            @RequestParam int revision,@RequestParam String tipo,@RequestParam MultipartFile archivo,
            @RequestParam(defaultValue="false") boolean firmado,@RequestParam(defaultValue="") String numeroCdp,
            @RequestParam(defaultValue="") String fechaCdp)throws IOException{
        var c=contexto(p,y,true);var r=obtener(c,id);
        conflicto(Objects.equals(r.get("revision"),revision));
        permiso(Set.of("SOLICITUD","CDP").contains(tipo)&&acciones(c,r).contains(tipo));
        previos(c,r).exigir();
        validar(firmado,"Confirme el cotejo del soporte firmado, el contrato, los importes y las partidas.");
        var d=guardado(r);revisar(c,r,d);
        boolean emitido=tipo.equals("CDP");
        LocalDate fechaDocumento=null;
        if(emitido){
            numeroCdp=numeroCdp.strip();
            validar(numeroCdp.matches("[\\p{L}\\d][\\p{L}\\d./_-]{0,79}"),"Indique el número del CDP expedido.");
            fechaDocumento=fecha(fechaCdp,y);
            validar(!fechaDocumento.isBefore(fecha(texto(d,"fecha"),y)),"El CDP no puede preceder a la solicitud.");
        }
        validar(archivo.getSize()<=15*1024*1024,"Adjunte el PDF firmado de hasta 15 MiB.");
        var pdf=archivo.getBytes();ListaSoportes.validarPdf(pdf);
        String nota=emitido?"Cotejo del CDP expedido por Gestión Financiera · "+numeroCdp+" · "+fechaDocumento
                :"Cotejo de la solicitud firmada, sus intervinientes y el ordenador del gasto.";
        return registrar(c,r,d,tipo,nota,new Anexo(pdf,emitido?numeroCdp:null,fechaDocumento));
    }

    @GetMapping("/{id}/archivo/{tipo}")
    ResponseEntity<byte[]> archivo(Principal p,@PathVariable int y,@PathVariable long id,@PathVariable String tipo){
        var c=contexto(p,y,true);var r=obtener(c,id);
        validar(!antiguo(c,r)&&Set.of("SOLICITUD","CDP").contains(tipo),"Revise la vigencia del documento y sus antecedentes.");
        var docs=db.queryForList("select contenido,huella from v_soporte_cdp where estudio=? and codigo=?",id,tipo.equals("SOLICITUD")?"06":"07");
        validar(docs.size()==1,"Falta el soporte firmado.");
        var doc=docs.getFirst();var pdf=(byte[])doc.get("contenido");
        validar(sha(pdf).equals(doc.get("huella")),"La huella del documento cambió.");
        return descarga(tipo+"-"+y+"-"+id+".pdf","application/pdf",pdf);
    }
}
