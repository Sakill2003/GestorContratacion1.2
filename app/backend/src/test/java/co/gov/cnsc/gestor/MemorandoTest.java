package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.util.*;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "gestor.documentos=target/documentos-ensayo")
@AutoConfigureMockMvc
@Transactional
@EnabledIfSystemProperty(named = "ensayo.pg", matches = "si")
class MemorandoTest extends EnsayoCps {
    private static final String BASE = "/api/2098";
    private static final byte[] PDF = "%PDF-1.4 ensayo".getBytes();

    private RequestBuilder carga(Cuenta c, String ruta, byte[] archivo, Map<String, String> campos) {
        var b = multipart(ruta);
        if (archivo != null) b.file(new MockMultipartFile("archivo", "f.pdf", "application/pdf", archivo));
        campos.forEach(b::param);
        return b.session(c.sesion()).header("X-CSRF-TOKEN", c.csrf());
    }

    private static Map<String, String> paso(int revision, String accion) {
        return Map.of("revision", String.valueOf(revision), "accion", accion);
    }

    @Test
    void seArmaConLosDocumentosAnteriores() throws Exception {
        dependencia = "2300";
        var enlace = cuenta("ENLACE");
        var jefe = cuenta("JEFEOAJ");
        var juridico = cuenta("OAJ");
        var sg = cuenta("SG");
        var oap = cuenta("OAP");
        recibir(postJson(enlace, BASE + "/plan/linea", Map.of("objeto", "Necesidad de ensayo del memorando",
                "mensual", "500000", "duracion", "3")));
        String linea = leer(enlace, BASE + "/plan").path("lineas").get(0).path("id").asText();
        String memo = BASE + "/memorando/linea/" + linea;
        var quien = new LinkedHashMap<String, Object>(Map.of("revision", 0, "de", "Lider De Ensayo",
                "cargo", "Jefe de ensayo", "elaboro", "Quien Elabora", "reviso", "Quien Revisa"));

        assertEquals(3, leer(enlace, memo).path("faltan").size());
        mvc.perform(get(memo).session(oap.sesion())).andExpect(status().isForbidden());
        recibir(postJson(enlace, memo, quien));
        mvc.perform(get(memo + "/word").session(enlace.sesion())).andExpect(status().isBadRequest());

        String estudio = BASE + "/estudio-plan/linea/" + linea;
        recibir(postJson(enlace, estudio, Map.of("revision", 0, "objeto", "Prestar servicios de ensayo",
                "valor", "1500000", "plazo", "3 meses", "necesidadTexto", "Texto", "nbc", "Derecho",
                "formaPago", "Mensual", "poliza", "NO", "obligaciones", "Una obligación")));
        recibir(postJson(jefe, BASE + "/estudios/asignar", Map.of("area", "2300", "usuario", juridico.usuario())));
        recibir(postJson(enlace, estudio + "/enviar", Map.of("revision", 1)));
        recibir(carga(juridico, estudio + "/revisar", PDF, paso(2, "APROBAR")));

        String cdp = BASE + "/solicitud-cdp/linea/" + linea;
        var fila = new LinkedHashMap<String, Object>(Map.of("rubro", "C-0505-1000-1", "recurso", "20", "uso", "1.3.8",
                "valor", "1500000", "futura", "0", "centroCostos", "CC-01", "proyecto", "Proyecto",
                "producto", "Producto", "soporteVF", ""));
        recibir(postJson(enlace, cdp, Map.of("revision", 0, "gasto", "INVERSION", "fecha", "2098-01-15",
                "solicitante", "Solicitante", "cargo", "Jefe", "ordenador", "Ordenador", "objetivo", "Objetivo",
                "anexos", "Estudio previo", "distribucion", List.of(fila))));
        try (var d = new org.apache.pdfbox.pdmodel.PDDocument(); var salida = new java.io.ByteArrayOutputStream()) {
            d.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            d.save(salida);
            recibir(carga(enlace, cdp + "/paso", salida.toByteArray(), paso(1, "FIRMAR")));
        }

        String evaluacion = BASE + "/evaluacion-plan/linea/" + linea;
        var x = new LinkedHashMap<String, Object>(Map.of("revision", 0, "nombre", "Persona De Ensayo",
                "documento", "123456", "formacion", "Profesional", "titulo", "Abogado",
                "experienciaRequerida", "12 meses", "jefe", "Jefe", "elaboro", "E", "reviso", "R"));
        x.put("experiencias", List.of(Map.of("entidad", "Entidad", "cargo", "Cargo", "inicio", "2016-01-01",
                "fin", "2017-12-31", "tipo", "PR")));
        recibir(postJson(enlace, evaluacion, x));
        recibir(carga(enlace, evaluacion + "/paso", PDF, paso(1, "ENVIAR")));

        assertEquals(0, leer(enlace, memo).path("faltan").size());
        var bytes = mvc.perform(get(memo + "/word").session(enlace.sesion())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var d = new XWPFDocument(new ByteArrayInputStream(bytes)); var t = new XWPFWordExtractor(d)) {
            String texto = t.getText();
            for (String esperado : List.of("RAFAEL RICARDO ACOSTA RODRÍGUEZ", "Lider De Ensayo", "Jefe de ensayo",
                    "Persona De Ensayo", "123456", "Prestar servicios de ensayo", "1.500.000", "UN MILLÓN QUINIENTOS MIL",
                    "Quien Elabora", "Quien Revisa")) {
                assertTrue(texto.contains(esperado), esperado + " no está en:\n" + texto);
            }
            assertFalse(texto.toLowerCase().contains("xx "), texto);
        }

        assertEquals("REMITIDO", recibir(carga(enlace, memo + "/paso", PDF, paso(1, "REMITIR"))).path("estado").asText());
        assertTrue(leer(sg, BASE + "/memorando").path("filas").get(0).path("leToca").asBoolean());
        mvc.perform(postJson(enlace, memo, quien)).andExpect(status().isConflict());
        var devuelto = new LinkedHashMap<>(paso(2, "DEVOLVER"));
        devuelto.put("nota", "Corregir el cargo");
        assertEquals("DEVUELTO", recibir(carga(sg, memo + "/paso", null, devuelto)).path("estado").asText());

        recibir(postJson(enlace, memo, new LinkedHashMap<>(Map.of("revision", 3, "de", "Lider", "cargo", "Jefe",
                "elaboro", "E", "reviso", "R"))));
        recibir(carga(enlace, memo + "/paso", PDF, paso(4, "REMITIR")));
        assertEquals("RECIBIDO", recibir(carga(sg, memo + "/paso", null, paso(5, "RECIBIR"))).path("estado").asText());

        try (var archivos = java.nio.file.Files.walk(java.nio.file.Path.of("target/documentos-ensayo/2098"))) {
            assertTrue(archivos.anyMatch(a -> a.getFileName().toString().equals("Memorando_firmado_r2.pdf")));
        }
    }
}
