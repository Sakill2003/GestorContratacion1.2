package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Cuadre.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * P-GC-004 V7, páginas 2, 7 y 10. Las evidencias del contrato y su revisión son
 * independientes del cierre presupuestal. El trámite del CDP y la entrega exigen ambos.
 */
@RestController
@RequestMapping("/api/{y}/smmlv")
class ControlesPrevios {
    static final int FACTOR_SALA=1500;
    private static final Set<String> METODOS=Set.of("COTIZACIONES","HISTORICOS","AMBOS","EXCEPCION");
    private static final Map<String,String> CASOS=Map.of(
        "ORDINARIO","Trámite ordinario",
        "SELECCION","El objeto consiste en realizar un proceso de selección.",
        "INTERADMINISTRATIVO","Contrato o convenio interadministrativo.",
        "PERFIL_DIFERENTE","Perfil u honorarios diferentes a la tabla institucional.",
        "OTRO","Causal especial de intervención de Sala Plena.");
    private static final List<String> CODIGOS=List.of("PRE_COTIZACIONES","PRE_HISTORICOS","PRE_MERCADO","PRE_FICHA","PRE_RELATORIA");
    private static final Map<String,String> TITULOS=Map.of(
        "PRE_COTIZACIONES","Cotizaciones y sus soportes",
        "PRE_HISTORICOS","Revisión de precios históricos",
        "PRE_MERCADO","Estudio de mercado",
        "PRE_FICHA","Ficha técnica para Sala Plena",
        "PRE_RELATORIA","Certificación expedida por la Relatoría de Sala Plena");
    private final Gestor auth;
    private final Planeacion s;
    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate consultas;
    ControlesPrevios(Gestor auth, Planeacion s){
        this.auth=auth;this.s=s;this.db=s.db;this.consultas=new NamedParameterJdbcTemplate(db);
    }

    private static String cadena(Map<String,?> d,String clave,boolean obligatoria,int max){
        validar(d.get(clave)==null||d.get(clave) instanceof String,"Se esperaba texto en "+clave+".");
        String valor=texto(d,clave);
        validar(valor.length()<=max&&!valor.contains("\0"),"Revise el campo "+clave+".");
        validar(!obligatoria||valor.length()>=6,"Complete el campo "+clave+" con al menos seis caracteres.");
        return valor;
    }
    private Map<String,Object> salario(int y){
        var datos=db.queryForList("""
            select revision,smmlv,norma,autor,instante from salario_vigencia
             where vigencia=? order by revision desc limit 1
            """,y);
        return datos.isEmpty()?Map.of("revision",0,"smmlv",0L,"norma",""):datos.getFirst();
    }
    @GetMapping
    Map<String,Object> referencia(Principal p,@PathVariable int y){
        auth.actor(p).admin();anio(y);return salario(y);
    }
    @PostMapping @Transactional
    Map<String,Object> fijar(Principal p,@PathVariable int y,@RequestBody Map<String,Object> d){
        var u=auth.actor(p);u.admin();s.bloquear(y);
        var antes=salario(y);
        conflicto(texto(d,"revision").equals(texto(antes,"revision")));
        var smmlv=pesos(d.get("smmlv"));
        validar(smmlv.signum()>0&&smmlv.compareTo(BigDecimal.valueOf(6004799503160L))<=0,
                "Ingrese un salario mínimo mensual positivo y expresado en pesos enteros.");
        String norma=cadena(d,"norma",true,500);
        validar(smmlv.compareTo(pesos(antes.get("smmlv")))!=0||!norma.equals(antes.get("norma")),
                "El salario mínimo y la norma ya están registrados.");
        db.update("insert into salario_vigencia(vigencia,revision,smmlv,norma,autor) values(?,?,?,?,?)",
                y,(int)antes.get("revision")+1,smmlv.longValueExact(),norma,u.usuario());
        return salario(y);
    }

    // La bandeja usa una sola lectura del corte y limita sus líneas a las necesidades autorizadas.
    private Map<Long,Map<String,Object>> inclusiones(int y,String huella,Set<Long> necesidades){
        var corte=new LinkedHashMap<String,Object>();
        corte.put("aprobado",false);corte.put("version",0);corte.put("registro",0);corte.put("referencia","");
        var lineas=new HashMap<Long,Set<String>>();
        if(!huella.isEmpty()){
            var filas=consultas.queryForList("""
                select c.version, a.registro, a.referencia, a.sha, l.necesidad, l.linea
                  from paa_corte c
                  left join lateral (select registro,referencia,sha from paa_aprobacion a
                     where a.vigencia=c.vigencia and a.version=c.version
                     order by registro desc limit 1) a on true
                  left join lateral (
                    select distinct (d->>'id')::bigint as necesidad, d->>'linea' as linea
                    from jsonb_array_elements(c.resumen->'detalle') d
                    where (d->>'id')::bigint in (:ids) and coalesce(btrim(d->>'linea'),'')<>''
                      and upper(btrim(d->>'linea'))<>'NO APLICA' and (d->>'total')::numeric>0
                  ) l on true
                where c.vigencia=:y and c.huella=:huella
                """,Map.of("y",y,"huella",huella,"ids",necesidades));
            if(!filas.isEmpty()){
                var f=filas.getFirst();
                corte.put("version",f.get("version"));
                if(f.get("registro")!=null){
                    corte.put("registro",f.get("registro"));corte.put("referencia",f.get("referencia"));
                    corte.put("sha256",f.get("sha"));corte.put("aprobado",true);
                }
                for(var r:filas)if(r.get("necesidad")!=null)
                    lineas.computeIfAbsent((long)r.get("necesidad"),id->new TreeSet<>()).add(texto(r,"linea"));
            }
        }
        var resultado=new HashMap<Long,Map<String,Object>>();
        for(long id:necesidades){
            var d=new LinkedHashMap<>(corte);
            d.put("incluido",lineas.containsKey(id));
            d.put("lineas",List.copyOf(lineas.getOrDefault(id,Set.of())));
            resultado.put(id,d);
        }
        return resultado;
    }
    static boolean requiereSala(BigDecimal valor,BigDecimal smmlv,String clasificacion){
        return smmlv.signum()>0&&valor.compareTo(smmlv.multiply(BigDecimal.valueOf(FACTOR_SALA)))>0
                || CASOS.containsKey(clasificacion)&&!"ORDINARIO".equals(clasificacion);
    }
    private static boolean exigida(String codigo,String metodo,boolean sala){
        return switch(codigo){
            case "PRE_MERCADO" -> true;
            case "PRE_COTIZACIONES" -> Set.of("COTIZACIONES","AMBOS").contains(metodo);
            case "PRE_HISTORICOS" -> Set.of("HISTORICOS","AMBOS").contains(metodo);
            case "PRE_FICHA","PRE_RELATORIA" -> sala;
            default -> false;
        };
    }
    private static String huella(String valor){return sha(valor.getBytes(StandardCharsets.UTF_8));}
    private static Map<String,Object> meta(Map<String,Map<String,Object>> filas,String codigo){
        return filas.getOrDefault(codigo,Map.of());
    }
    private Map<String,Object> datos(Map<String,Map<String,Object>> filas,String codigo){
        return filas.containsKey(codigo)?s.mapa(filas.get(codigo).get("datos")):Map.of();
    }
    record Resultado(Map<String,Object> vista,List<String> pendientes,String sello,int revisionEstudio){
        boolean requiereSala(){return Boolean.TRUE.equals(PlanAnual.seccion(vista,"sala").get("requiere"));}
        void exigir(){validar(pendientes.isEmpty(),String.join(" ",pendientes));}
        void verificar(String revision){conflicto(texto(vista,"revision").equals(revision));}
    }

    // El llamador mantiene el bloqueo de vigencia o una lectura repetible y autoriza los estudios.
    Resultado evaluar(Actor u,int y,long estudio,String huellaPaa){
        return lote(u.rol(),y,List.of(estudio),huellaPaa).get(estudio);
    }
    boolean vigentes(int y,long estudio,String huellaPaa){
        var r=lote("",y,List.of(estudio),huellaPaa).get(estudio);
        return r!=null&&r.pendientes.isEmpty();
    }
    Map<Long,Resultado> lote(String rol,int y,List<Long> estudios,String huellaPaa){
        if(estudios.isEmpty())return Map.of();
        var parametros=Map.of("y",y,"ids",estudios);
        var fichas=consultas.queryForList("""
            select e.id,e.necesidad,e.revision,e.base,e.vigente,e.estado_necesidad,e.revisor,
                   e.datos->>'valor' as valor, e.adjunto,
                   encode(sha256(convert_to(e.datos::text,'UTF8')),'hex') as datos,
                   c.id as candidatura, m.id as control03, m.accion, m.detalle->>'version' as version03,
                   f.id as pdf03
            from estudio_actual e left join candidatura c on c.estudio=e.id and c.activa
            left join lateral (select id,accion,detalle from soporte_evento
                where candidatura=c.id and codigo='03' order by id desc limit 1) m on true
            left join lateral (select id from soporte_evento where candidatura=c.id and codigo='03'
                and accion='ARCHIVO' order by id desc limit 1) f on true
            where e.id in (:ids) and e.vigencia=:y
            """,parametros);
        if(fichas.isEmpty())return Map.of();
        var anexos=new HashMap<Long,Map<String,Map<String,Object>>>();
        for(var f:consultas.queryForList("""
            select distinct on (estudio,codigo) estudio,id,codigo,revision_estudio,autor,instante,datos::text as datos,huella
            from control_previo where estudio in (:ids) order by estudio,codigo,id desc
            """,parametros))
            anexos.computeIfAbsent((long)f.get("estudio"),id->new HashMap<>()).put(texto(f,"codigo"),f);
        var necesidades=new HashSet<Long>();
        for(var e:fichas)necesidades.add((long)e.get("necesidad"));
        var planes=inclusiones(y,huellaPaa,necesidades);
        var ref=salario(y);
        var resultado=new HashMap<Long,Resultado>();
        for(var e:fichas){
            long id=(long)e.get("id");
            var paa=planes.get((long)e.get("necesidad"));
            resultado.put(id,evaluar(rol,y,e,ref,anexos.getOrDefault(id,Map.of()),paa,huellaPaa));
        }
        return resultado;
    }
    private Resultado evaluar(String rol,int y,Map<String,Object> e,Map<String,Object> ref,
            Map<String,Map<String,Object>> porCodigo,Map<String,Object> paa,String huellaPaa){
        long estudio=(long)e.get("id");
        long ultimo=porCodigo.values().stream().mapToLong(f->(long)f.get("id")).max().orElse(0);
        var vista=new LinkedHashMap<String,Object>();
        var faltan=new ArrayList<String>();
        var criterios=datos(porCodigo,"CRITERIOS");
        String metodo=texto(criterios,"metodo"),justificacion=texto(criterios,"justificacion");
        String clasificacion=texto(criterios,"clasificacion"),motivo=texto(criterios,"motivo");
        var smmlv=pesos(ref.get("smmlv"));
        var tope=smmlv.multiply(BigDecimal.valueOf(FACTOR_SALA));
        BigDecimal valor;
        try{valor=pesos(e.get("valor"));}catch(IllegalArgumentException ex){valor=cero;}
        boolean requerido=requiereSala(valor,smmlv,clasificacion);
        boolean memo="VALIDADO".equals(e.get("accion"))&&e.get("pdf03")!=null
                &&texto(e,"version03").equals(texto(e,"pdf03"));
        boolean activo=!"ARCHIVADA".equals(e.get("estado_necesidad"));
        boolean vigente=activo&&Objects.equals(e.get("base"),e.get("vigente"));
        if(!vigente)faltan.add("Actualice el estudio frente a la necesidad vigente.");
        if(!METODOS.contains(metodo))faltan.add("Indique cómo se sustentan los precios del estudio de mercado.");
        if(Set.of("HISTORICOS","EXCEPCION").contains(metodo)&&justificacion.length()<6)faltan.add("Justifique la excepción de fuentes de precios.");
        if(!CASOS.containsKey(clasificacion))faltan.add("Clasifique la intervención de Sala Plena.");
        if("OTRO".equals(clasificacion)&&motivo.length()<6)faltan.add("Identifique la causal especial de Sala Plena.");
        if(valor.signum()==0)faltan.add("Complete el valor total del contrato en el estudio previo.");
        if(smmlv.signum()==0)faltan.add("Administración debe registrar el salario mínimo de "+y+" y su norma.");
        var razones=new ArrayList<String>();
        if(smmlv.signum()>0&&valor.compareTo(tope)>0)razones.add("El valor supera el tope de "+FACTOR_SALA+" SMMLV.");
        if(CASOS.containsKey(clasificacion)&&!"ORDINARIO".equals(clasificacion))razones.add(CASOS.get(clasificacion));
        if(razones.isEmpty())razones.add(CASOS.containsKey(clasificacion)&&smmlv.signum()>0&&valor.signum()>0?"El valor no supera el tope y se registró un trámite ordinario.":"Clasificación pendiente de completar.");
        var sala=new LinkedHashMap<String,Object>();
        sala.put("valor",valor);sala.put("smmlv",smmlv);sala.put("norma",ref.get("norma"));
        sala.put("revisionSmmlv",ref.get("revision"));sala.put("factor",FACTOR_SALA);sala.put("tope",tope);
        sala.put("clasificacion",clasificacion);sala.put("motivo",motivo);sala.put("requiere",requerido);
        sala.put("razon",String.join(" ",razones));sala.put("memorando",memo);
        if(requerido&&!memo)faltan.add("Falta el memorando 03 de Sala Plena validado por Jurídica.");
        vista.put("sala",sala);
        vista.put("mercado",Map.of("metodo",metodo,"justificacion",justificacion));
        // La huella de revisión identifica criterios, configuración, contenido del estudio y anexos.
        // El paso a REVISADO o el cambio de abogado no invalida por sí solo el visto bueno.
        var fuentes=new ArrayList<String>();
        for(String k:List.of("base","vigente","datos","adjunto"))fuentes.add(texto(e,k));
        fuentes.add(texto(ref,"revision"));fuentes.add(texto(meta(porCodigo,"CRITERIOS"),"id"));
        if(requerido)fuentes.add(texto(e,"control03"));
        var evidencias=new ArrayList<Map<String,Object>>();
        for(String codigo:CODIGOS){
            var registro=meta(porCodigo,codigo);
            boolean exigida=exigida(codigo,metodo,requerido);
            boolean presente=!registro.isEmpty();
            var f=new LinkedHashMap<String,Object>();
            f.put("codigo",codigo);f.put("titulo",TITULOS.get(codigo));f.put("exigida",exigida);
            f.put("archivo",presente);f.put("version",registro.getOrDefault("id",0L));
            if(presente){
                f.put("autor",registro.get("autor"));f.put("instante",registro.get("instante"));
                f.put("sha256",registro.get("huella"));f.put("revisionEstudio",registro.get("revision_estudio"));
            }
            evidencias.add(f);
            if(exigida){
                fuentes.add(codigo+"/"+texto(registro,"id")+"/"+texto(registro,"huella"));
                if(!presente)faltan.add("Falta el PDF de "+TITULOS.get(codigo)+".");
            }
        }
        vista.put("evidencias",evidencias);
        String sello=huella(s.serializar(fuentes));
        boolean oaj=activo&&"OAJ".equals(rol);
        vista.put("editar",activo&&"ENLACE".equals(rol));
        vista.put("revisar",oaj&&faltan.isEmpty());
        vista.put("puedeObservar",oaj);
        var acta=datos(porCodigo,"DECISION");
        var registro=meta(porCodigo,"DECISION");
        boolean actual=sello.equals(acta.get("sello"));
        String decision=actual?texto(acta,"accion"):"PENDIENTE";
        vista.put("decision",decision);vista.put("nota",texto(acta,"nota"));
        vista.put("ultimaDecision",texto(acta,"accion"));
        vista.put("registro",registro.getOrDefault("id",0L));
        vista.put("autor",texto(registro,"autor"));
        if(!registro.isEmpty())vista.put("instante",registro.get("instante"));
        if(!"VALIDADO".equals(decision))faltan.add("OBSERVADO".equals(decision)
            ?"Atienda las observaciones de Jurídica a los controles previos."
            :"Falta el visto bueno de Jurídica sobre los controles previos vigentes.");
        vista.put("paa",paa);
        if(!Boolean.TRUE.equals(paa.get("aprobado")))faltan.add("Falta registrar la aprobación del PAA conciliado vigente.");
        else if(!Boolean.TRUE.equals(paa.get("incluido")))faltan.add("La necesidad no tiene una línea financiada en el PAA aprobado.");
        vista.put("listo",faltan.isEmpty());vista.put("pendientes",faltan);
        vista.put("revision",huella(estudio+"/"+ultimo+"/"+sello+"/"+e.get("revision")+"/"+e.get("candidatura")
            +"/"+e.get("revisor")+"/"+e.get("control03")+"/"+huellaPaa+"/"+paa.get("registro")));
        return new Resultado(vista,faltan,sello,(int)e.get("revision"));
    }

    private void registrar(Actor u,long estudio,Resultado estado,String codigo,Map<String,?> datos,byte[] archivo){
        db.update("""
            insert into control_previo(estudio,revision_estudio,codigo,datos,autor,huella,contenido)
            values(?,?,?,?::jsonb,?,?,?)
            """,estudio,estado.revisionEstudio,codigo,s.serializar(datos),u.usuario(),
                archivo==null?null:sha(archivo),archivo);
    }
    void criterios(Actor u,long estudio,Resultado estado,Map<String,Object> d){
        permiso(Boolean.TRUE.equals(estado.vista.get("editar")));
        String metodo=texto(d,"metodo"),clasificacion=texto(d,"clasificacion");
        validar(METODOS.contains(metodo),"Seleccione la fuente de precios para el estudio de mercado.");
        validar(CASOS.containsKey(clasificacion),"Indique si el contrato requiere intervención de Sala Plena.");
        String justificacion=cadena(d,"justificacion",Set.of("HISTORICOS","EXCEPCION").contains(metodo),4000);
        String motivo=cadena(d,"motivo",clasificacion.equals("OTRO"),4000);
        registrar(u,estudio,estado,"CRITERIOS",Map.of("metodo",metodo,"justificacion",justificacion,
                "clasificacion",clasificacion,"motivo",motivo),null);
    }
    void adjuntar(Actor u,long estudio,Resultado estado,String codigo,byte[] contenido){
        permiso(Boolean.TRUE.equals(estado.vista.get("editar")));
        validar(filas(estado.vista,"evidencias").stream().anyMatch(f->codigo.equals(f.get("codigo"))
                &&Boolean.TRUE.equals(f.get("exigida"))),"Este soporte no corresponde a los criterios actuales.");
        ListaSoportes.validarPdf(contenido);
        validar(!db.queryForObject("""
            select exists(select from control_previo where huella=? and estudio=? and codigo<>?)
            """,Boolean.class,sha(contenido),estudio,codigo),
            "Este mismo PDF ya está registrado para otro control del contrato.");
        registrar(u,estudio,estado,codigo,Map.of(),contenido);
    }
    void revisar(Actor u,long estudio,Resultado estado,Map<String,Object> d){
        permiso(Boolean.TRUE.equals(estado.vista.get("puedeObservar")));
        String accion=texto(d,"accion");
        validar(Set.of("VALIDADO","OBSERVADO").contains(accion),"Seleccione una decisión de revisión.");
        String nota=cadena(d,"nota","OBSERVADO".equals(accion),4000);
        validar(!"VALIDADO".equals(accion)||Boolean.TRUE.equals(estado.vista.get("revisar")),
                "Complete las fuentes, el estudio de mercado y los requisitos de Sala antes del visto bueno.");
        registrar(u,estudio,estado,"DECISION",Map.of("accion",accion,"nota",nota,"sello",estado.sello,
                "mercado",estado.vista.get("mercado"),"sala",estado.vista.get("sala"),
                "evidencias",estado.vista.get("evidencias")),null);
    }
    byte[] obtener(long estudio,String codigo,long version){
        validar(CODIGOS.contains(codigo),"Código de evidencia no válido.");
        var filas=db.queryForList("""
            select contenido,huella from control_previo where estudio=? and codigo=? and id=?
            """,estudio,codigo,version);
        validar(filas.size()==1,"La versión del soporte no corresponde al expediente.");
        var fila=filas.getFirst();byte[] datos=(byte[])fila.get("contenido");
        validar(sha(datos).equals(fila.get("huella")),"La huella del documento no coincide.");
        return datos;
    }
}
