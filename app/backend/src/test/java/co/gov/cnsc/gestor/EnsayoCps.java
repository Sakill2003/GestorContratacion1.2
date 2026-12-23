package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.mock.web.MockMultipartFile;
import java.util.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

/** Datos sintéticos para las pruebas transaccionales en una base PostgreSQL exclusiva de ensayo. */
abstract class EnsayoCps {
    static final String RUBRO="A-02-02-02-008-003";
    static final String OBJETO="Elaborar una matriz de indicadores para el ejercicio de prueba.";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    String dependencia;
    Cuenta area, abogado;
    long necesidad, id;
    record Cuenta(String usuario, MockHttpSession sesion, String csrf) {}

    JsonNode recibir(RequestBuilder peticion) throws Exception {
        var datos=mvc.perform(peticion).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return json.readTree(datos);
    }
    Cuenta sesion(String rol,String usuario,long marca) throws Exception {
        var sesion=new MockHttpSession();
        var auth=UsernamePasswordAuthenticationToken.authenticated(usuario,null,
                List.of(new SimpleGrantedAuthority("ROLE_"+rol)));
        sesion.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,new SecurityContextImpl(auth));
        sesion.setAttribute("marca",marca);
        var token=recibir(get("/api/csrf").session(sesion)).path("token").asText();
        assertFalse(token.isBlank());
        return new Cuenta(usuario,sesion,token);
    }
    Cuenta cuenta(String rol) throws Exception {
        String usuario="ensayo."+UUID.randomUUID();
        db.update("""
            insert into cuenta(usuario,nombre,rol,area,hash,temporal,activa,marca)
            values (?,?,?,?,'sin contraseña de inicio de sesión',false,true,1)
            """,usuario,"Prueba "+rol,rol,rol.equals("ENLACE")?dependencia:null);
        return sesion(rol,usuario,1L);
    }
    RequestBuilder postJson(Cuenta c,String ruta,Object d) throws Exception {
        return post(ruta).session(c.sesion()).header("X-CSRF-TOKEN",c.csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(d));
    }
    JsonNode leer(Cuenta c,String ruta) throws Exception {
        return recibir(get(ruta).session(c.sesion()));
    }
    byte[] archivo(Cuenta c,String ruta) throws Exception {
        var res=mvc.perform(get(ruta).session(c.sesion())).andExpect(status().isOk()).andReturn().getResponse();
        assertTrue(Objects.requireNonNull(res.getHeader("Content-Disposition")).contains("attachment"));
        return res.getContentAsByteArray();
    }
    byte[] pdf(String titulo) throws Exception {
        try(var doc=new PDDocument()){
            doc.addPage(new PDPage());
            doc.getDocumentInformation().setTitle("ENSAYO SIN EFECTOS · "+titulo);
            var out=new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }
    void preparar(int y) throws Exception {
        dependencia=db.queryForObject("""
            select codigo from area a where not exists
              (select 1 from cuenta c where c.area=a.codigo and c.rol='ENLACE' and c.activa)
            order by codigo limit 1
            """,String.class);
        area=cuenta("ENLACE");abogado=cuenta("OAJ");
        db.update("insert into reparto_juridico(vigencia,area,revisor,jefe) values(?,?,?,?)",
                y,dependencia,abogado.usuario(),cuenta("JEFEOAJ").usuario());
        var ficha=Map.ofEntries(Map.entry("objeto",OBJETO),Map.entry("tipo","PERSONAL"),Map.entry("perfil","3A"),
                Map.entry("base",2027),Map.entry("mensual",5172140),Map.entry("actual",15519000),Map.entry("futura",0),
                Map.entry("total",15519000),Map.entry("diferencia",0),Map.entry("proyectada",false),
                Map.entry("gasto","FUNCIONAMIENTO"),Map.entry("rubro",RUBRO));
        necesidad=db.queryForObject("""
            insert into necesidad(area,vigencia,datos,estado)
            values (?,?,?::jsonb,'PRIORIZADA') returning id
            """,Long.class,dependencia,y,json.writeValueAsString(ficha));
        id=estudio(y,"ENSAYO-01",15516420);
    }
    long estudio(int y,String ref,long valor) throws Exception {
        long e=db.queryForObject("insert into estudio(necesidad,contrato,vigencia,area) values(?,?,?,?) returning id",
                Long.class,necesidad,ref,y,dependencia);
        var datos=Map.<String,Object>of("contrato",ref,"objeto",OBJETO,"perfil","3A","vigencia",y,"valor",""+valor,
                "obligaciones","Entregar la matriz al equipo del ejercicio.","plazo","Tres meses","objetivo","Mejorar los indicadores.");
        var word=FormatoEstudio.generar(datos);var hash=Planeacion.sha(word);
        db.update("insert into estudio_word(huella,estudio,contenido) values(?,?,?)",hash,e,word);
        db.update("""
            insert into estudio_version(estudio,revision,estado,datos,base,adjunto,accion,autor,nota)
            select ?,1,'REVISADO',?::jsonb,base_estudio(datos),?,'REVISAR',?,'Ensayo' from necesidad where id=?
            """,e,json.writeValueAsString(datos),hash,abogado.usuario(),necesidad);
        return e;
    }

    // Evidencias sintéticas por contrato. Las rutas y permisos son los de la aplicación.
    final class PreviosEnsayo {
        final String base, ruta;
        final Map<String,byte[]> anexos=new LinkedHashMap<>();
        PreviosEnsayo(int y,long estudio){
            base="/api/"+y; ruta=base+"/soportes/"+estudio;
        }
        JsonNode ficha()throws Exception{return leer(area,ruta).path("controles");}
        String revision()throws Exception{return ficha().path("revision").asText();}
        RequestBuilder salario(Cuenta actor,int rev,long valor)throws Exception{
            return postJson(actor,base+"/smmlv",Map.of("revision",rev,"smmlv",valor,"norma","Acto ficticio para el ensayo"));
        }
        RequestBuilder declarar(Cuenta actor,String metodo,String justificacion,String clase,String motivo)throws Exception{
            return postJson(actor,ruta+"/controles",Map.of("revision",revision(),"metodo",metodo,"justificacion",justificacion,
                    "clasificacion",clase,"motivo",motivo));
        }
        RequestBuilder archivoPrevio(Cuenta actor,String codigo,byte[] contenido)throws Exception{
            return multipart(ruta+"/controles/archivo/"+codigo).file(new MockMultipartFile("archivo","prueba.pdf","application/pdf",contenido))
                    .param("revision",revision()).session(actor.sesion()).header("X-CSRF-TOKEN",actor.csrf());
        }
        void adjuntar(String codigo)throws Exception{
            var bytes=pdf("Evidencia de "+codigo+" · "+UUID.randomUUID());
            recibir(archivoPrevio(area,codigo,bytes));
            anexos.put(codigo,bytes);
        }
        RequestBuilder revisar(Cuenta actor,String accion,String nota)throws Exception{
            return postJson(actor,ruta+"/controles/revisar", Map.of("revision",revision(),"accion",accion,"nota",nota));
        }
        void validar()throws Exception{
            recibir(revisar(abogado,"VALIDADO","Se cotejaron soportes y clasificación de este contrato de prueba."));
        }
        void ordinario()throws Exception{
            recibir(declarar(area,"COTIZACIONES","","ORDINARIO",""));
            adjuntar("PRE_COTIZACIONES");
            adjuntar("PRE_MERCADO");
            validar();
        }
    }

    /** Completa los soportes por las rutas reales. El alta y cambio de clave tienen su propia prueba. */
    final class CarpetaEnsayo {
        final String ruta;
        final int y;
        final Cuenta candidato,th,sg;
        final Map<String,byte[]> originales=new LinkedHashMap<>();

        CarpetaEnsayo(int vigencia) throws Exception {
            y=vigencia;
            ruta="/api/"+y+"/soportes/"+id;
            candidato=cuenta("CANDIDATO");th=cuenta("TH");sg=cuenta("SG");
            db.update("insert into candidatura(estudio,usuario,documento,asigno) values(?,?,?,?)",
                    id,candidato.usuario(),"000000001",area.usuario());
        }
        String revision(Cuenta c) throws Exception {return leer(c,ruta).path("revision").asText();}

        void cargar(Cuenta c,String codigo) throws Exception {
            var bytes=pdf("Soporte "+codigo+" · "+UUID.randomUUID());
            boolean firma=Set.of("04","09","13","14","TH_SIGEP").contains(codigo);
            recibir(multipart(ruta+"/archivo/"+codigo).file(new MockMultipartFile("archivo","ensayo.pdf","application/pdf",bytes))
                    .param("revision",revision(c)).param("firmante",""+firma).param("tipoFirma",firma?"MANUSCRITA":"")
                    .param("planta","INEXISTENCIA").param("formacion","Profesional en Economía")
                    .param("experienciaAcreditada","Cuatro años de experiencia profesional")
                    .param("jefe","Jefatura del ejercicio").param("experienciaRequerida","Un año de experiencia profesional")
                    .session(c.sesion()).header("X-CSRF-TOKEN",c.csrf()));
            originales.put(codigo,bytes);
        }
        void controlar(Cuenta c,String codigo,String accion) throws Exception {
            recibir(postJson(c,ruta+"/control/"+codigo,Map.of("revision",revision(c),"accion",accion,
                    "nota","Constancia para el caso sintético de prueba","firmaVerificada",Set.of("13","14").contains(codigo))));
        }
        void completar() throws Exception {
            for(var codigo:List.of("06","07"))originales.put(codigo,archivo(abogado,ruta+"/archivo/"+codigo));
            controlar(area,"01","NO_APLICA");controlar(sg,"02","NO_APLICA");
            controlar(area,"03","NO_APLICA");controlar(abogado,"OAJ_PROFESIONAL","NO_APLICA");
            for(var codigo:List.of("04","05","08")){
                cargar(area,codigo);controlar(codigo.equals("08")?th:abogado,codigo,"VALIDADO");
            }
            for(var codigo:List.of("10","11","13")){
                cargar(candidato,codigo);controlar(abogado,codigo,"VALIDADO");
            }
            for(var codigo:List.of("12","OAJ_FISCAL","OAJ_DISCIPLINARIO","OAJ_JUDICIAL","OAJ_REDAM","OAJ_RNMC"))
                cargar(abogado,codigo);

            var base="/api/"+y+"/sigep/"+id;
            var consulta=recibir(postJson(th,base+"/consulta",Map.of("revision",revision(th))));
            var lectura=Map.of("origen","https://www.funcionpublica.gov.co","nombre","Prueba CANDIDATO",
                    "documento","000000001","formacion",List.of("Universitario | Economía | Graduado"),
                    "experiencia",List.of("Analista | 01/01/2022 | 31/12/2025"));
            recibir(postJson(th,base+"/resultado",Map.of("id",consulta.path("id"),"revision",revision(th),"lectura",lectura)));
            cargar(th,"TH_SIGEP");cargar(th,"TH_PLANTA");
            var previa=leer(sg,ruta);
            var datos=(ObjectNode)previa.path("datos");
            datos.put("firmante","Secretario de prueba").put("fecha",y+"-01-09")
                 .put("reviso","Revisión de prueba").put("elaboro","Elaboración de prueba")
                 .put("cumple",true).put("cotejo",true);
            var f=recibir(postJson(sg,ruta+"/certificado",Map.of("revision",previa.path("revision"),"datos",datos)));
            assertTrue(f.path("listo").asBoolean(),()->f.path("pendientes").toString());
            archivo(sg,ruta+"/certificado?revision="+f.path("revision").asText());
            cargar(sg,"09");
            // Dejar el documento 14 sin validar para comprobar el bloqueo previo a la entrega.
            cargar(candidato,"14");
        }
    }
}
