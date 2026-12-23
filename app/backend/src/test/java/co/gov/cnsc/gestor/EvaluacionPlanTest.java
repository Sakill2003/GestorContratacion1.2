package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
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
class EvaluacionPlanTest extends EnsayoCps {
    private static final String BASE = "/api/2098";

    private static Map<String, Object> fila(String inicio, String fin, String tipo) {
        return new LinkedHashMap<>(Map.of("entidad", "Entidad de ensayo", "cargo", "Funciones de ensayo",
                "inicio", inicio, "fin", fin, "tipo", tipo));
    }

    private static String word(byte[] b) throws Exception {
        try (var d = new XWPFDocument(new ByteArrayInputStream(b)); var x = new XWPFWordExtractor(d)) {
            return x.getText();
        }
    }

    @Test
    void sumaSinContarDosVecesYDesdeElGrado() {
        var filas = List.of(fila("2020-01-01", "2020-12-31", "PR"), fila("2020-07-01", "2021-06-30", "P"),
                fila("2019-01-01", "2019-01-31", "L"));
        var r = Experiencia.calcular(filas, "2019-06-01", LocalDate.of(2026, 1, 1));
        assertEquals("1 años, 0 meses y 0 días", filas.get(0).get("tiempo"));
        assertEquals("0 años, 1 meses y 0 días", filas.get(2).get("tiempo"));
        assertEquals("1 años, 0 meses y 0 días", r.get("relacionada"));
        assertEquals("1 años, 7 meses y 0 días", r.get("general"));
        assertEquals("1 años, 7 meses y 0 días", r.get("total"));
        var antes = List.of(fila("2018-01-01", "2018-12-31", "P"));
        assertEquals("0 años, 0 meses y 0 días", Experiencia.calcular(antes, "2019-06-01", LocalDate.of(2026, 1, 1)).get("total"));
        assertThrows(IllegalArgumentException.class, () -> Experiencia.calcular(
                List.of(fila("2020-02-01", "2020-01-01", "L")), "", LocalDate.of(2026, 1, 1)));
    }

    private RequestBuilder paso(Cuenta c, String ruta, int revision, String accion, byte[] archivo, String nota) {
        var b = multipart(ruta + "/paso");
        if (archivo != null) b.file(new MockMultipartFile("archivo", "f.pdf", "application/pdf", archivo));
        b.param("revision", String.valueOf(revision)).param("accion", accion).param("nota", nota);
        return b.session(c.sesion()).header("X-CSRF-TOKEN", c.csrf());
    }

    @Test
    void delAreaAlCertificado() throws Exception {
        dependencia = "2300";
        var enlace = cuenta("ENLACE");
        var sg = cuenta("SG");
        var oap = cuenta("OAP");
        recibir(postJson(enlace, BASE + "/plan/linea", Map.of("objeto", "Necesidad de ensayo de experiencia",
                "mensual", "500000", "duracion", "3")));
        String linea = leer(enlace, BASE + "/plan").path("lineas").get(0).path("id").asText();
        String ruta = BASE + "/evaluacion-plan/linea/" + linea;
        byte[] pdf = "%PDF-1.4 ensayo".getBytes();

        assertTrue(leer(enlace, ruta).path("puedeEditar").asBoolean());
        mvc.perform(get(ruta).session(sg.sesion())).andExpect(status().isForbidden());
        mvc.perform(get(ruta).session(oap.sesion())).andExpect(status().isForbidden());

        var d = new LinkedHashMap<String, Object>(Map.of("revision", 0, "nombre", "Persona De Ensayo",
                "documento", "123456", "formacion", "Profesional", "titulo", "Abogado", "fechaGrado", "2015-01-01",
                "objeto", "Prestar servicios de ensayo", "perfil", "Profesional", "experienciaRequerida", "12 meses"));
        d.put("jefe", "Jefe De Ensayo");
        d.put("experiencias", List.of(fila("2016-01-01", "2017-12-31", "PR")));
        var g = recibir(postJson(enlace, ruta, d));
        assertEquals("2 años, 0 meses y 0 días", g.path("datos").path("total").asText());
        // Faltan «revisó» y «elaboró».
        mvc.perform(get(ruta + "/word").session(enlace.sesion())).andExpect(status().isBadRequest());
        d.put("revision", 1);
        d.put("elaboro", "Quien Elabora");
        d.put("reviso", "Quien Revisa");
        recibir(postJson(enlace, ruta, d));
        var f007 = word(mvc.perform(get(ruta + "/word").session(enlace.sesion())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
        for (String esperado : List.of("Persona De Ensayo", "Entidad de ensayo", "2 años, 0 meses y 0 días", "Jefe De Ensayo")) {
            assertTrue(f007.contains(esperado), esperado);
        }

        assertEquals("FIRMADA", recibir(paso(enlace, ruta, 2, "ENVIAR", pdf, "")).path("estado").asText());
        assertTrue(leer(sg, BASE + "/evaluacion-plan").path("filas").get(0).path("leToca").asBoolean());
        mvc.perform(postJson(enlace, ruta, d)).andExpect(status().isConflict());
        assertEquals("DEVUELTA", recibir(paso(sg, ruta, 3, "DEVOLVER", null, "Falta un soporte")).path("estado").asText());
        d.put("revision", 4);
        recibir(postJson(enlace, ruta, d));
        recibir(paso(enlace, ruta, 5, "ENVIAR", pdf, ""));
        mvc.perform(paso(sg, ruta, 6, "CERTIFICAR", pdf, "")).andExpect(status().isBadRequest());

        var c = new LinkedHashMap<String, Object>(Map.of("revision", 6, "cotejado", false, "firmante", "Secretario De Ensayo",
                "fecha", "2026-12-22", "planta", "INEXISTENCIA", "formacion", "Abogado", "experienciaAcreditada",
                "2 años", "equivalencia", "", "reviso", "Quien Revisa", "elaboro", "Quien Elabora"));
        mvc.perform(postJson(sg, ruta + "/certificado", c)).andExpect(status().isBadRequest());
        c.put("cotejado", true);
        mvc.perform(postJson(enlace, ruta + "/certificado", c)).andExpect(status().isForbidden());
        var f009 = word(mvc.perform(postJson(sg, ruta + "/certificado", c)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
        assertTrue(f009.contains("Persona De Ensayo") && f009.contains("123456"));
        assertEquals("CERTIFICADA", recibir(paso(sg, ruta, 7, "CERTIFICAR", pdf, "")).path("estado").asText());

        try (var archivos = java.nio.file.Files.walk(java.nio.file.Path.of("target/documentos-ensayo/2098"))) {
            var nombres = archivos.map(a -> a.getFileName().toString()).toList();
            assertTrue(nombres.contains("Evaluacion_firmada_r3.pdf"));
            assertTrue(nombres.contains("Certificado_idoneidad_firmado_r8.pdf"));
        }
    }
}
