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
class EstudioPlanTest extends EnsayoCps {
    private static final String PLAN = "/api/2098/plan";
    private static final String RUTA = "/api/2098/estudio-plan";

    private RequestBuilder revisar(Cuenta c, String linea, int revision, String accion, String nota, byte[] archivo) {
        var b = multipart(RUTA + "/linea/" + linea + "/revisar");
        if (archivo != null) b.file(new MockMultipartFile("archivo", "firmado.pdf", "application/pdf", archivo));
        return b.param("revision", String.valueOf(revision)).param("accion", accion).param("nota", nota)
                .session(c.sesion()).header("X-CSRF-TOKEN", c.csrf());
    }

    private static String textoWord(byte[] docx) throws Exception {
        try (var d = new XWPFDocument(new ByteArrayInputStream(docx)); var x = new XWPFWordExtractor(d)) {
            return x.getText();
        }
    }

    private Map<String, Object> diligenciado(int revision, String poliza) {
        var d = new LinkedHashMap<String, Object>();
        d.put("revision", revision);
        d.put("objeto", "Prestar servicios profesionales de ensayo");
        d.put("valor", "1500000");
        d.put("plazo", "3 meses");
        d.put("necesidadTexto", "Descripción escrita por el área");
        d.put("nbc", "Derecho y afines");
        d.put("formaPago", "Tres mensualidades vencidas");
        d.put("poliza", poliza);
        d.put("obligaciones", "Apoyar la primera actividad\nApoyar la segunda actividad");
        d.put("contratista", "Persona De Prueba");
        return d;
    }

    @Test
    void calculaValorPlazoYPagos() {
        var d = new LinkedHashMap<String, Object>(Map.of("mensual", "9383151", "meses", "2", "dias", "20",
                "inicio", "2026-11"));
        PlazoEstudio.calcular(d);
        assertEquals("25021736", d.get("valor"));
        assertEquals("de veinte (20) días y dos (2) meses", d.get("plazo"));
        assertTrue(d.get("formaPago").toString().contains("($6.255.434)")
                && d.get("formaPago").toString().contains("Para la vigencia 2027:"));
        assertArrayEquals(new long[] {15638585, 9383151}, PlazoEstudio.vigencias(d, 2026));
    }

    @Test
    void marcaLasObligacionesConSubordinacion() {
        assertEquals(List.of(1, 2, 3), ReglasObligaciones.bloqueadas("""
            Cumplir el horario laboral que señale la entidad para atender las solicitudes
            Realizar las actividades bajo las órdenes del jefe inmediato de la dependencia
            Las demás funciones que le asigne el supervisor del contrato de la entidad
            Elaborar los informes mensuales sobre la ejecución del plan de comunicaciones institucional"""));
        assertEquals(List.of(), ReglasObligaciones.analizar(
                "Elaborar los informes mensuales sobre la ejecución del plan de comunicaciones institucional"));
    }

    @Test
    void reuneLosRenglonesPegadosDeUnPdf() {
        assertEquals("1. Realizar el seguimiento, verificación y acompañamiento al desarrollo y cumplimiento del plan.\n2. Elaborar informes",
                EstudioPlan.unir("1. Realizar el seguimiento, verificación y acompañamiento al desarrollo y\ncumplimiento del plan.\n2. Elaborar informes"));
        assertEquals("Apoyar la primera actividad\nApoyar la segunda actividad",
                EstudioPlan.unir("Apoyar la primera actividad\nApoyar la segunda actividad"));
    }

    @Test
    void delPlanAlEstudioFirmado() throws Exception {
        dependencia = "2300";
        var enlace = cuenta("ENLACE");
        var jefe = cuenta("JEFEOAJ");
        var juridico = cuenta("OAJ");
        recibir(postJson(enlace, PLAN + "/linea", Map.of("objeto", "Necesidad de ensayo para el estudio",
                "mensual", "500000", "duracion", "3")));
        String linea = leer(enlace, PLAN).path("lineas").get(0).path("id").asText();
        String ruta = RUTA + "/linea/" + linea;

        var nuevo = leer(enlace, ruta);
        assertEquals("1500000", nuevo.path("datos").path("valor").asText());
        assertEquals("3 meses", nuevo.path("datos").path("plazo").asText());
        assertTrue(nuevo.path("datos").path("obligaciones").asText().startsWith("Realizar seguimiento"));
        assertEquals("3", nuevo.path("datos").path("meses").asText());

        assertEquals(1, recibir(postJson(enlace, ruta, Map.of("revision", 0))).path("revision").asInt());
        // Incompleto: ni se genera ni se envía.
        mvc.perform(get(ruta + "/word").session(enlace.sesion())).andExpect(status().isBadRequest());
        recibir(postJson(enlace, ruta, diligenciado(1, "NO")));
        String word = textoWord(mvc.perform(get(ruta + "/word").session(enlace.sesion())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
        assertTrue(word.contains("Derecho y afines") && word.contains("Apoyar la segunda actividad")
                && word.contains("Tres mensualidades vencidas") && word.contains("NO se considera necesario"));
        assertFalse(word.contains("es necesario exigir cualquiera") && !word.contains("NO se considera necesario exigir"));
        assertFalse(word.contains("Opción 2:\n"));

        assertFalse(word.contains("BORRADOR") || word.contains("XXXX") || word.contains("Opción") || word.contains("NOTA:"));

        mvc.perform(postJson(enlace, ruta + "/enviar", Map.of("revision", 2))).andExpect(status().isBadRequest());
        mvc.perform(postJson(jefe, "/api/2098/estudios/asignar", Map.of("area", "2300", "usuario", juridico.usuario())))
                .andExpect(status().isOk());
        mvc.perform(get(ruta).session(juridico.sesion())).andExpect(status().isForbidden());
        assertEquals("ENVIADO", recibir(postJson(enlace, ruta + "/enviar", Map.of("revision", 2))).path("estado").asText());
        mvc.perform(postJson(enlace, ruta, diligenciado(3, "NO"))).andExpect(status().isBadRequest());

        mvc.perform(revisar(juridico, linea, 3, "DEVOLVER", "", null)).andExpect(status().isBadRequest());
        assertEquals("DEVUELTO", recibir(revisar(juridico, linea, 3, "DEVOLVER", "Ajustar obligaciones", null))
                .path("estado").asText());
        recibir(postJson(enlace, ruta, diligenciado(4, "SI")));
        recibir(postJson(enlace, ruta + "/enviar", Map.of("revision", 5)));
        mvc.perform(revisar(juridico, linea, 6, "APROBAR", "", "no es pdf".getBytes())).andExpect(status().isBadRequest());
        assertEquals("APROBADO", recibir(revisar(juridico, linea, 6, "APROBAR", "", "%PDF-1.4 ensayo".getBytes()))
                .path("estado").asText());

        var carpeta = java.nio.file.Path.of("target/documentos-ensayo/2098");
        try (var archivos = java.nio.file.Files.walk(carpeta)) {
            assertTrue(archivos.anyMatch(a -> a.endsWith("PERSONA DE PRUEBA - M1/01_Estudio_previo/Estudio_previo_firmado_r7.pdf")
                    || a.toString().contains("Estudio_previo_firmado_r7.pdf")));
        }
    }
}
