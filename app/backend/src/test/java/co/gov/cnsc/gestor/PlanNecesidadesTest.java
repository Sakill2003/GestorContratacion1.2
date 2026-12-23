package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
@EnabledIfSystemProperty(named = "ensayo.pg", matches = "si")
class PlanNecesidadesTest extends EnsayoCps {
    private static final String RUTA = "/api/2098/plan";

    /** Filas {id, dependencia, mensual}; el total va como fórmula sin resultado guardado. */
    private static byte[] libro(String[]... filas) throws IOException {
        try (var wb = new XSSFWorkbook(); var salida = new ByteArrayOutputStream()) {
            var h = wb.createSheet("Plan_Necesidades");
            var titulos = h.createRow(1);
            String[] t = {"ID_NECESIDAD 2098", "VIGENCIA", "OBJETO", "DURACION", "VALOR MENSUAL", "VALOR TOTAL",
                "DEPENDENCIA"};
            for (int i = 0; i < t.length; i++) titulos.createCell(i).setCellValue(t[i]);
            for (int i = 0; i < filas.length; i++) {
                var r = h.createRow(i + 2);
                r.createCell(0).setCellValue(Integer.parseInt(filas[i][0]));
                r.createCell(1).setCellValue(2098);
                r.createCell(2).setCellValue("Prestar servicios de ensayo " + filas[i][0]);
                r.createCell(3).setCellValue(2);
                r.createCell(4).setCellValue(Double.parseDouble(filas[i][2]));
                r.createCell(5).setCellFormula("D" + (i + 3) + "*E" + (i + 3));
                r.createCell(6).setCellValue(filas[i][1]);
            }
            wb.write(salida);
            return salida.toByteArray();
        }
    }

    private RequestBuilder carga(Cuenta c, byte[] bytes) {
        return multipart(RUTA + "/carga").file(new MockMultipartFile("archivo", "plan.xlsx",
                "application/octet-stream", bytes)).param("confirmar", "true").session(c.sesion())
                .header("X-CSRF-TOKEN", c.csrf());
    }

    @Test
    void calculaFormulasSinResultadoGuardado() throws Exception {
        var lineas = LibroNecesidades.leer(libro(new String[]{"98001", "OFICINA ASESORA DE PLANEACIÓN", "500"}), 2098);
        assertEquals("2400", lineas.getFirst().area());
        assertEquals("1000", lineas.getFirst().datos().get("total").toString());
    }

    @Test
    void leeImportesEscritosComoTexto() {
        assertEquals("5771097", LibroNecesidades.numero("$ 5.771.097").toPlainString());
        assertEquals("1200.50", LibroNecesidades.numero("1.200,50").toPlainString());
        assertEquals("11.3333", LibroNecesidades.numero("11.3333").toPlainString());
        assertNull(LibroNecesidades.numero("NO APLICA"));
    }

    @Test
    void soloPlaneacionCargaYElAreaVeLoSuyo() throws Exception {
        var oap = cuenta("OAP");
        dependencia = "2300";
        var enlace = cuenta("ENLACE");
        var bytes = libro(new String[]{"98001", "OFICINA CONTROL INTERNO", "500"},
                new String[]{"98002", "SECRETARÍA GENERAL", "700"}, new String[]{"98002", "SECRETARÍA GENERAL", "700"});

        mvc.perform(carga(enlace, bytes)).andExpect(status().isForbidden());
        mvc.perform(carga(cuenta("DAC"), bytes)).andExpect(status().isForbidden());
        assertEquals(3, recibir(carga(oap, bytes)).path("filas").asInt());

        var todas = leer(oap, RUTA).path("lineas");
        assertEquals(3, todas.size());
        var propias = leer(enlace, RUTA).path("lineas");
        assertEquals(1, propias.size());
        var linea = propias.get(0);
        assertEquals("98001", linea.path("idNecesidad").asText());

        mvc.perform(postJson(enlace, RUTA + "/prioridad", Map.of("id", linea.path("id").asText(), "prioridad", "ALTA")))
                .andExpect(status().isOk());
        for (var otra : todas) {
            if (otra.path("area").asText().equals("2100")) {
                mvc.perform(postJson(enlace, RUTA + "/prioridad",
                        Map.of("id", otra.path("id").asText(), "prioridad", "BAJA"))).andExpect(status().isBadRequest());
            }
        }
        var manual = recibir(postJson(enlace, RUTA + "/linea", Map.of("area", "2100",
                "objeto", "Necesidad que no figura en el plan", "mensual", "100", "duracion", "3")));
        assertEquals("M1", manual.path("idNecesidad").asText());

        // Una nueva carga conserva prioridad y líneas manuales, y retira las que ya no vienen.
        recibir(carga(oap, libro(new String[]{"98001", "OFICINA CONTROL INTERNO", "900"})));
        var despues = leer(enlace, RUTA).path("lineas");
        assertEquals(2, despues.size(), "la manual queda en el área del enlace aunque pidiera otra");
        assertEquals(1, leer(oap, RUTA).path("lineas").findValuesAsText("prioridad").stream()
                .filter("ALTA"::equals).count());
        assertEquals(2, leer(oap, RUTA).path("lineas").size());
    }
}
