package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfSystemProperty(named="ensayo.pg", matches="si")
class FlujoSoportesTest extends EnsayoCps {
    private static final String NOMBRE="Persona Ficticia de Ensayo";
    private static final String DOC="000000001";
    private Cuenta candidato;
    private String ruta;

    private void asignar() throws Exception {
        preparar(2027);
        ruta="/api/2027/soportes/"+id;
        var nombre="ensayo."+UUID.randomUUID();var temporal=UUID.randomUUID().toString();
        var d=Map.of("usuario",nombre,"nombre",NOMBRE,"documento",DOC,"clave",temporal,"revision",revision(area));
        var ficha=recibir(postJson(area,ruta+"/candidato",d));
        assertTrue(ficha.path("asignado").asBoolean());
        assertEquals(nombre,ficha.path("usuario").asText());
        var inicial=sesion("CANDIDATO",nombre,1);
        mvc.perform(get(ruta).session(inicial.sesion())).andExpect(status().isForbidden());
        mvc.perform(postJson(inicial,"/api/clave",Map.of("anterior",temporal,"nueva",UUID.randomUUID().toString())))
                .andExpect(status().isOk());
        candidato=sesion("CANDIDATO",nombre,2);
    }
    private String revision(Cuenta c) throws Exception {
        return leer(c,ruta).path("revision").asText();
    }
    private JsonNode item(JsonNode ficha,String codigo){
        for(var i:ficha.path("items"))if(codigo.equals(i.path("codigo").asText()))return i;
        throw new AssertionError("Falta el soporte "+codigo);
    }
    private RequestBuilder subir(Cuenta c,String codigo,byte[] contenido,boolean firmado) throws Exception {
        var pdf=new MockMultipartFile("archivo","prueba.pdf","application/pdf",contenido);
        return multipart(ruta+"/archivo/"+codigo).file(pdf)
                .param("revision",revision(c)).param("firmante",""+firmado).param("tipoFirma",firmado?"MANUSCRITA":"")
                .param("planta","INEXISTENCIA").param("formacion","Profesional en Economía")
                .param("experienciaAcreditada","Cuatro años de experiencia profesional")
                .param("jefe","Jefatura de prueba").param("experienciaRequerida","Un año de experiencia profesional")
                .session(c.sesion()).header("X-CSRF-TOKEN",c.csrf());
    }
    private RequestBuilder validar(Cuenta c,String codigo,boolean firma) throws Exception {
        return postJson(c,ruta+"/control/"+codigo,
                Map.of("revision",revision(c),"accion","VALIDADO","firmaVerificada",firma));
    }

    @Test void candidatoCargaYReemplazaCadaVersionConFirmaRevisadaPorElAbogadoAsignado() throws Exception {
        asignar();
        var vista=leer(candidato,ruta);
        for(var i:vista.path("items"))assertEquals("CANDIDATO",i.path("rol").asText());
        assertTrue(item(vista,"13").path("firmaCandidato").asBoolean());
        var primero=pdf("Primera versión");var segundo=pdf("Segunda versión");
        mvc.perform(subir(candidato,"08",primero,false)).andExpect(status().isForbidden());
        mvc.perform(subir(candidato,"13",primero,false)).andExpect(status().isBadRequest());
        var f=recibir(subir(candidato,"13",primero,true));
        var v1=item(f,"13").path("version").asLong();
        assertTrue(v1>0);
        assertArrayEquals(primero,archivo(abogado,ruta+"/archivo/13"));
        mvc.perform(get(ruta+"/archivo/13").session(cuenta("OAJ").sesion())).andExpect(status().isForbidden());
        mvc.perform(validar(candidato,"13",true)).andExpect(status().isForbidden());
        mvc.perform(validar(abogado,"13",false)).andExpect(status().isBadRequest());
        var revisado=item(recibir(validar(abogado,"13",true)),"13");
        assertEquals("VALIDADO",revisado.path("estado").asText());
        assertTrue(revisado.path("firmaVerificada").asBoolean());
        var anterior=validar(abogado,"13",true);
        var reemplazo=item(recibir(subir(candidato,"13",segundo,true)),"13");
        assertEquals("CARGADO",reemplazo.path("estado").asText());
        assertFalse(reemplazo.path("firmaVerificada").asBoolean());
        assertTrue(reemplazo.path("version").asLong()>v1);
        mvc.perform(anterior).andExpect(status().isConflict());
        assertArrayEquals(primero,archivo(abogado,ruta+"/archivo/13?version="+v1));
        assertArrayEquals(segundo,archivo(abogado,ruta+"/archivo/13"));
        assertEquals(2,item(leer(abogado,ruta),"13").path("historial").size());
    }

    private void cotejo(Cuenta th) throws Exception {
        // Simula la lectura de la extensión autorizada. La prueba nunca contacta al portal.
        var base="/api/2027/sigep/"+id;
        var consulta=recibir(postJson(th,base+"/consulta",Map.of("revision",revision(th))));
        assertEquals(DOC,consulta.path("documento").asText());
        var lectura=Map.of("origen","https://www.funcionpublica.gov.co","nombre",NOMBRE,"documento",DOC,
                "formacion",List.of("Universitario | Economía | Graduado"),
                "experiencia",List.of("Analista | 01/01/2022 | 31/12/2025"));
        var ajena=new HashMap<String,Object>(lectura);
        ajena.put("documento","000000002");
        mvc.perform(postJson(th,base+"/resultado",Map.of("id",consulta.path("id"),"revision",revision(th),"lectura",ajena)))
                .andExpect(status().isBadRequest());
        var d=Map.of("id",consulta.path("id"),"revision",revision(th),"lectura",lectura);
        mvc.perform(postJson(abogado,base+"/resultado",d)).andExpect(status().isForbidden());
        var respuesta=recibir(postJson(th,base+"/resultado",d));
        assertTrue(respuesta.path("lectura").path("actual").asBoolean());
        var cruce=respuesta.path("lectura").path("motor");
        {
            assertEquals("VRM-CPS/1.2",cruce.path("version").asText(),cruce.toString());
            assertEquals(1461,cruce.path("dias").asInt());
            assertEquals("CALCULADO",cruce.path("control").asText());
        }
        mvc.perform(postJson(th,base+"/resultado",d)).andExpect(status().isConflict());
    }

    @Test void adjuntarUnTituloExigeNuevoCotejoYSuReemplazoInvalidaLaConstancia() throws Exception {
        asignar();var th=cuenta("TH");var base="/api/2027/sigep/"+id;
        recibir(subir(candidato,"10",pdf("HV de prueba"),false));
        cotejo(th);
        recibir(subir(candidato,"COMP_FORMACION",pdf("Título de prueba"),false));
        assertFalse(leer(th,base).path("lectura").path("actual").asBoolean());
        mvc.perform(subir(th,"TH_SIGEP",pdf("Anterior"),true)).andExpect(status().isBadRequest());
        cotejo(th);
        {
            var m=leer(th,base).path("lectura").path("motor");
            assertEquals(64,m.path("soporte").asText().length());
            assertEquals("SIN_QR_DETECTADO",m.path("qr").asText());
        }
        recibir(subir(th,"TH_SIGEP",pdf("Cotejo"),true));
        recibir(subir(candidato,"COMP_FORMACION",pdf("Otro título"),false));
        assertEquals("PENDIENTE",item(leer(th,ruta),"TH_SIGEP").path("estado").asText());
    }

    @Test void siHayDiferenciaSecretariaDebeCotejarLosFolios() throws Exception {
        asignar();var th=cuenta("TH");var sg=cuenta("SG");
        db.update("update necesidad set datos=jsonb_set(datos,'{perfil}',to_jsonb('3D'::text)) where id=?",necesidad);
        recibir(subir(candidato,"10",pdf("HV con tiempos por clasificar"),false));
        cotejo(th);
        var soporte=(org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder)
                subir(th,"TH_SIGEP",pdf("Constancia y cotejo de soportes"),true);
        recibir(soporte.param("justificacionVrm","Se cotejó el folio 23 y su soporte anexo frente al concepto del ejercicio."));
        var ficha=leer(sg,ruta);
        assertTrue(ficha.path("justificacionVrm").asText().contains("folio 23"));
        assertFalse(leer(candidato,ruta).has("justificacionVrm"));
        assertTrue(ficha.path("pendientes").toString().contains("motivación de Talento Humano"));
        var datos=(ObjectNode)ficha.path("datos");datos.put("diferenciaVrm",true);
        var revisado=recibir(postJson(sg,ruta+"/certificado",Map.of("revision",ficha.path("revision"),"datos",datos)));
        assertFalse(revisado.path("pendientes").toString().contains("motivación de Talento Humano"));
        assertFalse(revisado.path("listo").asBoolean());
    }

    @Test void proyectarEvaluacionDelAreaUsaLaClasificacionVigenteYProtegeLaIdentidad() throws Exception {
        asignar();var th=cuenta("TH");var base="/api/2027/sigep/"+id;
        var enlace=ruta+"/evaluacion?revision="+revision(area);
        mvc.perform(get(enlace).session(candidato.sesion())).andExpect(status().isForbidden());
        mvc.perform(get(enlace).session(abogado.sesion())).andExpect(status().isForbidden());
        assertTrue(archivo(area,enlace).length>1000);
        db.update("update necesidad set datos=jsonb_set(datos,'{perfil}',to_jsonb('3D'::text)) where id=?",necesidad);
        db.update("""
            insert into estudio_version(estudio,revision,estado,datos,base,accion,autor,nota)
            select estudio,v.revision+1,'BORRADOR',jsonb_set(v.datos,'{perfil}',to_jsonb('3D'::text)),base_estudio(n.datos),'EDITAR',?, 'Ajuste de prueba'
            from estudio_version v join estudio e on v.estudio=e.id join necesidad n on n.id=e.necesidad where e.id=?
            """,area.usuario(),id);
        recibir(subir(candidato,"10",pdf("HV de prueba"),false));
        cotejo(th);
        var l=leer(th,base).path("lectura");
        var t=Map.of("desde","2022-01-01","hasta","2025-12-31","tipo","PROFESIONAL","cotejado",true,
            "soporte","Folio 36 de la experiencia del ejercicio.");
        recibir(postJson(th,base+"/clasificacion",Map.of("tramos",List.of(t),"id",l.path("id"),"secuencia",0,
                     "revision",revision(th),"hito","2021-01-01")));
        mvc.perform(get(enlace).session(area.sesion())).andExpect(status().isConflict());
        var doc=archivo(area,ruta+"/evaluacion?revision="+revision(area));
        try(var word=new org.apache.poi.xwpf.usermodel.XWPFDocument(new java.io.ByteArrayInputStream(doc))){
            var texto=new org.apache.poi.xwpf.extractor.XWPFWordExtractor(word).getText();
            assertTrue(texto.contains(NOMBRE));
            assertTrue(texto.contains("2022"));
        }
        assertEquals("PENDIENTE",item(leer(area,ruta),"08").path("estado").asText());
    }

    @Test void tresDSeparaMinimosEImpideCertificarUnaDiferenciaSinResolver() throws Exception {
        asignar();var th=cuenta("TH");var base="/api/2027/sigep/"+id;
        db.update("update necesidad set datos=jsonb_set(datos,'{perfil}',to_jsonb('3D'::text)) where id=?",necesidad);
        recibir(subir(candidato,"10",pdf("HV ficticia"),false));cotejo(th);
        var l=leer(th,base).path("lectura");
        assertEquals("PENDIENTE",l.at("/clasificacion/estado").asText());
        assertEquals(2,l.at("/clasificacion/componentes").size());
        mvc.perform(subir(th,"TH_SIGEP",pdf("Falta motivar"),true)).andExpect(status().isBadRequest());
        var cuerpo=json.createObjectNode();
        cuerpo.put("revision",revision(th)).put("secuencia",0).put("hito","2021-01-01").put("id",l.path("id").asText());
        cuerpo.set("tramos",l.path("tramos").deepCopy());
        var tramo=(ObjectNode)cuerpo.at("/tramos/0");
        tramo.put("tipo","PROFESIONAL").put("cotejado",true).put("soporte","Se verificó el cargo y el grado en el folio 7 del ensayo.");
        var primera=recibir(postJson(th,base+"/clasificacion",cuerpo));
        assertEquals("TIEMPO_INSUFICIENTE",primera.at("/lectura/clasificacion/estado").asText());
        assertEquals(360,primera.at("/lectura/clasificacion/diasFaltantes").asInt());
        mvc.perform(subir(th,"TH_SIGEP",pdf("Falta relación"),true)).andExpect(status().isBadRequest());
        cuerpo.put("revision",revision(th)).put("secuencia",1);
        tramo.put("tipo","PROFESIONAL_RELACIONADA").put("soporte","Al cotejar el folio 8 se identificó la matriz específica de indicadores del objeto.");
        var segunda=recibir(postJson(th,base+"/clasificacion",cuerpo));
        assertEquals("TIEMPO_CUBIERTO",segunda.at("/lectura/clasificacion/estado").asText());
        assertEquals(1080,segunda.at("/lectura/clasificacion/diasAsignados").asInt());
        assertEquals(2,db.queryForObject("select count(*) from clasificacion_vrm where consulta=?::uuid",Integer.class,l.path("id").asText()));
        recibir(subir(th,"TH_SIGEP",pdf("Resultado cotejado"),true));
    }

    @Test void clasificacionDeTalentoHumanoConservaFechasYProtegeRevision() throws Exception {
        asignar();var th=cuenta("TH");var base="/api/2027/sigep/"+id;
        recibir(subir(candidato,"10",pdf("HV ficticia"),false));cotejo(th);
        recibir(subir(th,"TH_SIGEP",pdf("Cotejo previo"),true));
        var previa=leer(th,base);
        var cuerpo=json.createObjectNode();
        cuerpo.put("revision",revision(th)).put("secuencia",0).put("hito","2021-02-01")
                .put("id",previa.at("/lectura/id").asText());
        cuerpo.set("tramos",previa.at("/lectura/tramos").deepCopy());
        var tramo=(ObjectNode)cuerpo.at("/tramos/0");
        tramo.put("desde","2020-01-01");
        mvc.perform(postJson(th,base+"/clasificacion",cuerpo)).andExpect(status().isBadRequest());
        tramo.put("desde","2022-01-01").put("tipo","PROFESIONAL").put("cotejado",true);
        mvc.perform(postJson(th,base+"/clasificacion",cuerpo)).andExpect(status().isBadRequest());
        tramo.put("soporte","Certificación de ensayo, folio 2, actividad profesional.");
        mvc.perform(postJson(abogado,base+"/clasificacion",cuerpo)).andExpect(status().isForbidden());
        var r=recibir(postJson(th,base+"/clasificacion",cuerpo));
        assertEquals(1,r.at("/lectura/secuencia").asInt());
        assertEquals("PROFESIONAL",r.at("/lectura/tramos/0/tipo").asText());
        assertEquals(1461,r.at("/lectura/clasificacion/dias").asInt());
        assertEquals("OBSERVADO",item(leer(th,ruta),"TH_SIGEP").path("estado").asText());
        assertEquals(revision(th),r.path("revision").asText());
        assertNotEquals(cuerpo.path("revision").asText(),revision(th));
        mvc.perform(postJson(th,base+"/clasificacion",cuerpo)).andExpect(status().isConflict());
        cuerpo.put("revision",revision(th));
        mvc.perform(postJson(th,base+"/clasificacion",cuerpo)).andExpect(status().isConflict());
        recibir(subir(candidato,"10",pdf("Nueva HV"),false));
        cuerpo.put("revision",revision(th)).put("secuencia",1);
        mvc.perform(postJson(th,base+"/clasificacion",cuerpo)).andExpect(status().isConflict());
    }

    @Test void secretariaGeneraElProyectoYElCambioDeHojaDeVidaInvalidaElCotejo() throws Exception {
        asignar();
        var th=cuenta("TH");var sg=cuenta("SG");
        recibir(subir(area,"08",pdf("Evaluación"),false));
        recibir(validar(th,"08",false));
        recibir(subir(candidato,"10",pdf("Hoja de vida"),false));
        recibir(validar(abogado,"10",false));
        recibir(subir(th,"TH_PLANTA",pdf("Planta"),false));
        assertFalse(leer(sg,ruta).path("listo").asBoolean());
        mvc.perform(subir(th,"TH_SIGEP",pdf("Sin consulta previa"),true)).andExpect(status().isBadRequest());
        cotejo(th);
        recibir(subir(th,"TH_SIGEP",pdf("Cotejo SIGEP"),true));
        var previa=leer(sg,ruta);
        var datos=(ObjectNode)previa.path("datos");
        datos.put("firmante","Secretario de ensayo").put("fecha","2027-01-08")
             .put("reviso","Revisión ficticia").put("elaboro","Elaboración ficticia")
             .put("cumple",true).put("cotejo",true);
        var ficha=recibir(postJson(sg,ruta+"/certificado",Map.of("revision",previa.path("revision"),"datos",datos)));
        assertTrue(ficha.path("listo").asBoolean(),()->ficha.path("pendientes").toString());
        var proyecto=ruta+"/certificado?revision="+ficha.path("revision").asText();
        mvc.perform(get(proyecto).session(abogado.sesion())).andExpect(status().isForbidden());
        var firmado=pdf("Certificado de prueba");
        mvc.perform(subir(sg,"09",firmado,true)).andExpect(status().isBadRequest());
        var word=archivo(sg,proyecto);
        assertTrue(word.length>1000);
        var incorporado=recibir(subir(sg,"09",firmado,true));
        assertTrue(incorporado.path("certificado").asBoolean());
        assertArrayEquals(firmado,archivo(abogado,ruta+"/archivo/09"));
        recibir(subir(candidato,"10",pdf("Nueva hoja de vida"),false));
        var cambiada=leer(sg,ruta);
        assertFalse(cambiada.path("certificado").asBoolean());
        assertFalse(cambiada.path("listo").asBoolean());
        assertEquals("PENDIENTE",item(cambiada,"TH_SIGEP").path("estado").asText());
    }
}
