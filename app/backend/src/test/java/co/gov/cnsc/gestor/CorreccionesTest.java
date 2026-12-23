package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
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
class CorreccionesTest extends EnsayoCps {
    private static final String INDICACION="Adjunte el certificado completo en un solo PDF.";
    private static final String MOTIVO="Documento incompleto";
    private static final String NOTA="Falta la página con las fechas de inicio y terminación.";
    private CarpetaEnsayo carpeta;
    private Cuenta candidato;
    private String ruta;

    @BeforeEach void iniciar() throws Exception {
        preparar(2027);
        carpeta=new CarpetaEnsayo(2027);
        candidato=carpeta.candidato;
        ruta=carpeta.ruta;
    }

    private JsonNode buscar(JsonNode lista,String campo,String valor){
        for(var i:lista)if(valor.equals(i.path(campo).asText()))return i;
        throw new AssertionError("No se encontró "+campo+" = "+valor);
    }
    private JsonNode item(JsonNode ficha,String codigo){
        return buscar(ficha.path("items"),"codigo",codigo);
    }
    private RequestBuilder solicitud(Cuenta actor,String titulo,boolean firma) throws Exception {
        return postJson(actor,ruta+"/solicitudes",Map.of("revision",carpeta.revision(area),
                "titulo",titulo,"indicacion",INDICACION,"firmaCandidato",firma));
    }
    private String solicitar(Cuenta actor,String titulo,boolean firma) throws Exception {
        var ficha=recibir(solicitud(actor,titulo,firma));
        var i=buscar(ficha.path("items"),"titulo",titulo);
        assertTrue(i.path("adicional").asBoolean());
        assertTrue(i.path("retirar").asBoolean());
        var codigo=i.path("codigo").asText();
        assertTrue(codigo.startsWith("SOL_"));
        var externo=item(leer(candidato,ruta),codigo);
        assertEquals("CANDIDATO",externo.path("rol").asText());
        assertEquals("PENDIENTE",externo.path("estado").asText());
        assertEquals(INDICACION,externo.path("indicacion").asText());
        assertEquals(firma,externo.path("firmaCandidato").asBoolean());
        assertFalse(externo.path("retirar").asBoolean());
        return codigo;
    }
    private RequestBuilder retirar(Cuenta actor,String codigo,String nota) throws Exception {
        return postJson(actor,ruta+"/retirar/"+codigo,Map.of("revision",carpeta.revision(actor),"nota",nota));
    }
    private RequestBuilder subir(String codigo,byte[] bytes,boolean firma,String respuesta) throws Exception {
        var archivo=new MockMultipartFile("archivo","ensayo.pdf","application/pdf",bytes);
        var peticion=multipart(ruta+"/archivo/"+codigo).file(archivo)
                .param("revision",carpeta.revision(candidato)).param("firmante",String.valueOf(firma))
                .param("tipoFirma",firma?"MANUSCRITA":"");
        if(respuesta!=null)peticion.param("respuesta",respuesta);
        return peticion.session(candidato.sesion()).header("X-CSRF-TOKEN",candidato.csrf());
    }
    private RequestBuilder observar(Cuenta actor,String codigo,String nota) throws Exception {
        return postJson(actor,ruta+"/control/"+codigo,Map.of("revision",carpeta.revision(actor),
                "accion","OBSERVADO","motivo",MOTIVO,"nota",nota));
    }
    private RequestBuilder validar(Cuenta actor,String codigo,boolean cotejada) throws Exception {
        return postJson(actor,ruta+"/control/"+codigo,Map.of("revision",carpeta.revision(actor),
                "accion","VALIDADO","firmaVerificada",cotejada));
    }

    @Test void solicitudesLimitadasAlEnlaceYAbogadoAsignadoConControlDeRevision() throws Exception {
        String titulo="Constancia complementaria del ejercicio";
        for(var cuenta:List.of(candidato,carpeta.th,carpeta.sg,cuenta("OAJ"))){
            mvc.perform(solicitud(cuenta,titulo,true)).andExpect(status().isForbidden());
        }
        String otro="Certificado de formación complementaria";
        var concurrente=solicitud(abogado,otro,false);
        var codigo=solicitar(area,titulo,true);
        mvc.perform(concurrente).andExpect(status().isConflict());
        mvc.perform(solicitud(abogado,titulo,false)).andExpect(status().isBadRequest());
        assertNotEquals(codigo,solicitar(abogado,otro,false));
        assertEquals(titulo,item(leer(carpeta.sg,ruta),codigo).path("titulo").asText());
        for(var i:leer(carpeta.th,ruta).path("items"))assertFalse(i.path("adicional").asBoolean());
        int adicionales=0;
        for(var i:leer(candidato,ruta).path("items"))if(i.path("adicional").asBoolean())adicionales++;
        assertEquals(2,adicionales);
    }

    @Test void retirarConMotivoAntesDeCargarConservaLaTrazaInterna() throws Exception {
        String codigo=solicitar(area,"Aclaración de estudios",false);
        String nota="Se localizó el documento en el soporte inicial.";
        mvc.perform(retirar(candidato,codigo,nota)).andExpect(status().isForbidden());
        mvc.perform(retirar(area,codigo,"  ")).andExpect(status().isBadRequest());
        var enCurso=subir(codigo,pdf("Antes del retiro"),false,null);
        recibir(retirar(area,codigo,nota));
        mvc.perform(enCurso).andExpect(status().isConflict());
        for(var cuenta:List.of(area,abogado,candidato)){
            var ficha=leer(cuenta,ruta);
            for(var i:ficha.path("items"))assertNotEquals(codigo,i.path("codigo").asText());
            if(cuenta==candidato)assertTrue(ficha.path("retiradas").isEmpty());
            else assertEquals(nota,buscar(ficha.path("retiradas"),"codigo",codigo).path("nota").asText());
        }
        var vigente=solicitar(abogado,"Constancia de fechas",false);
        var pdf=pdf("Fechas del ejercicio");
        recibir(subir(vigente,pdf,false,null));
        assertFalse(item(leer(abogado,ruta),vigente).path("retirar").asBoolean());
        mvc.perform(retirar(abogado,vigente,nota)).andExpect(status().isBadRequest());
        assertArrayEquals(pdf,archivo(area,ruta+"/archivo/"+vigente));
    }

    @Test void reposicionExigeOtroPdfYCotejoDeFirmaConRespuestaPorVersion() throws Exception {
        var codigo=solicitar(abogado,"Certificación complementaria firmada",true);
        var primero=pdf("Primera entrega");
        var segundo=pdf("Entrega corregida");
        mvc.perform(subir(codigo,primero,false,null)).andExpect(status().isBadRequest());
        var original=item(recibir(subir(codigo,primero,true,null)),codigo);
        long v1=original.path("version").asLong();
        assertTrue(v1>0);
        mvc.perform(validar(area,codigo,true)).andExpect(status().isForbidden());
        mvc.perform(validar(abogado,codigo,false)).andExpect(status().isBadRequest());
        mvc.perform(observar(abogado,codigo," ")).andExpect(status().isBadRequest());
        var enCurso=subir(codigo,segundo,true,null);
        var observado=item(recibir(observar(abogado,codigo,NOTA)),codigo);
        assertFalse(observado.path("revisar").asBoolean());
        var aviso=item(leer(candidato,ruta),codigo);
        assertEquals("OBSERVADO",aviso.path("estado").asText());
        assertEquals(MOTIVO,aviso.path("motivo").asText());
        assertEquals(NOTA,aviso.path("nota").asText());
        mvc.perform(enCurso).andExpect(status().isConflict());
        mvc.perform(validar(abogado,codigo,true)).andExpect(status().isBadRequest());
        mvc.perform(subir(codigo,primero,true,"Otro nombre de archivo")).andExpect(status().isBadRequest());
        mvc.perform(subir(codigo,segundo,true,"x".repeat(1001))).andExpect(status().isBadRequest());
        assertEquals(v1,item(leer(abogado,ruta),codigo).path("version").asLong());

        var obsoleta=validar(abogado,codigo,true);
        var respuesta="Anexo la segunda página con las dos fechas.";
        var nuevo=item(recibir(subir(codigo,segundo,true,respuesta)),codigo);
        long v2=nuevo.path("version").asLong();
        assertTrue(v2>v1);
        assertEquals("CARGADO",nuevo.path("estado").asText());
        assertFalse(nuevo.path("firmaVerificada").asBoolean());
        mvc.perform(obsoleta).andExpect(status().isConflict());
        mvc.perform(postJson(abogado,ruta+"/control/"+codigo,Map.of("revision",carpeta.revision(abogado),
                "version",v1,"accion","VALIDADO","firmaVerificada",true))).andExpect(status().isConflict());
        mvc.perform(validar(abogado,codigo,false)).andExpect(status().isBadRequest());
        var finalizado=item(recibir(validar(abogado,codigo,true)),codigo);
        assertEquals("VALIDADO",finalizado.path("estado").asText());
        assertTrue(finalizado.path("firmaVerificada").asBoolean());
        assertArrayEquals(primero,archivo(abogado,ruta+"/archivo/"+codigo+"?version="+v1));
        assertArrayEquals(segundo,archivo(abogado,ruta+"/archivo/"+codigo));

        var historial=finalizado.path("historial");
        assertEquals(2,historial.size());
        var anterior=buscar(historial,"version",String.valueOf(v1));
        assertTrue(anterior.path("respuesta").asText().isBlank());
        assertEquals(1,anterior.path("controles").size());
        var control=anterior.path("controles").path(0);
        assertEquals("OBSERVADO",control.path("accion").asText());
        assertEquals(NOTA,control.path("nota").asText());
        assertEquals(MOTIVO,control.path("motivo").asText());
        assertEquals(abogado.usuario(),control.path("autor").asText());
        assertFalse(control.path("instante").asText().isBlank());
        var actual=buscar(historial,"version",String.valueOf(v2));
        assertEquals(respuesta,actual.path("respuesta").asText());
        assertEquals(1,actual.path("controles").size());
        assertEquals("VALIDADO",actual.path("controles").path(0).path("accion").asText());
    }

    @Test void enlacePuedeObservarElSoporteOrdinarioYaValidadoSinValidarlo() throws Exception {
        carpeta.cargar(candidato,"13");
        recibir(validar(abogado,"13",true));
        assertTrue(item(leer(area,ruta),"13").path("observar").asBoolean());
        mvc.perform(observar(candidato,"13",NOTA)).andExpect(status().isForbidden());
        mvc.perform(observar(area,"13","")).andExpect(status().isBadRequest());
        var devuelto=item(recibir(observar(area,"13",NOTA)),"13");
        assertEquals("OBSERVADO",devuelto.path("estado").asText());
        assertFalse(devuelto.path("firmaVerificada").asBoolean());
        var controles=devuelto.path("historial").path(0).path("controles");
        assertEquals(2,controles.size());
        assertEquals(abogado.usuario(),buscar(controles,"accion","VALIDADO").path("autor").asText());
        assertEquals(area.usuario(),buscar(controles,"accion","OBSERVADO").path("autor").asText());
        mvc.perform(validar(abogado,"13",true)).andExpect(status().isBadRequest());
        recibir(subir("13",pdf("Nueva copia de soporte ordinario"),true,null));
        mvc.perform(validar(area,"13",true)).andExpect(status().isForbidden());
        var finalizado=item(recibir(validar(abogado,"13",true)),"13");
        assertEquals(2,finalizado.path("historial").size());
        assertTrue(finalizado.path("firmaVerificada").asBoolean());
    }

    @Test void laSolicitudQuedaPendienteDeEntregaHastaSuValidacionYSeReabreSiCambiaElPdf() throws Exception {
        String codigo=solicitar(area,"Constancia vigente",false);
        String entrega=ruta+"/carpeta";
        assertTrue(leer(abogado,entrega).path("pendientes").toString().contains(codigo));
        recibir(subir(codigo,pdf("Primer soporte"),false,null));
        assertTrue(leer(abogado,entrega).path("pendientes").toString().contains(codigo));
        recibir(validar(abogado,codigo,false));
        var antes=leer(abogado,entrega);
        assertFalse(antes.path("pendientes").toString().contains(codigo));
        assertTrue(buscar(antes.path("documentos"),"codigo",codigo).path("archivo").asText().endsWith(".pdf"));
        recibir(observar(area,codigo,"Remita la certificación de este contrato."));
        var despues=leer(abogado,entrega);
        assertTrue(despues.path("pendientes").toString().contains(codigo));
        assertNotEquals(antes.path("sello"),despues.path("sello"));
        recibir(subir(codigo,pdf("Nuevo soporte"),false,"Adjunto la certificación corregida."));
        assertTrue(leer(abogado,entrega).path("pendientes").toString().contains(codigo));
        recibir(validar(abogado,codigo,false));
        assertFalse(leer(abogado,entrega).path("pendientes").toString().contains(codigo));
    }

    @Test void enLaVistaExternaSeConservanTodasLasObservacionesSinIdentificadoresInternos() throws Exception {
        String codigo=solicitar(abogado,"Certificación para el contrato",false);
        recibir(subir(codigo,pdf("Comprobante del ejercicio"),false,null));
        recibir(observar(area,codigo,"La certificación es de otro contrato."));
        recibir(observar(abogado,codigo,NOTA));
        var externo=item(leer(candidato,ruta),codigo);
        assertFalse(externo.has("solicitante"));
        assertTrue(externo.path("autor").asText().isEmpty());
        var controles=externo.at("/historial/0/controles");
        assertEquals(2,controles.size());
        assertEquals("La certificación es de otro contrato.",controles.get(0).path("nota").asText());
        assertEquals(NOTA,controles.get(1).path("nota").asText());
        for(var c:controles)assertTrue(c.path("autor").asText().isEmpty());
        assertEquals(abogado.usuario(),item(leer(area,ruta),codigo).path("autor").asText());
    }
}
