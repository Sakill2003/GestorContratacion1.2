package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "gestor.documentos=target/documentos-ensayo")
@AutoConfigureMockMvc
@Transactional
@EnabledIfSystemProperty(named = "ensayo.pg", matches = "si")
class TableroTest extends EnsayoCps {
    private static final String BASE = "/api/2098";

    @Test
    void loResueltoSaleDePendientes() throws Exception {
        dependencia = "2300";
        var enlace = cuenta("ENLACE");
        var jefe = cuenta("JEFEOAJ");
        var juridico = cuenta("OAJ");
        var supervisor = cuenta("SUPERVISOR");
        recibir(postJson(enlace, BASE + "/plan/linea", Map.of("objeto", "Necesidad de ensayo del tablero",
                "mensual", "500000", "duracion", "3")));
        String linea = leer(enlace, BASE + "/plan").path("lineas").get(0).path("id").asText();
        String estudio = BASE + "/estudio-plan/linea/" + linea;
        String tablero = BASE + "/tablero";

        var inicio = leer(supervisor, tablero);
        assertEquals(1, inicio.path("areas").get(0).path("sinTramite").asInt());
        assertTrue(inicio.path("sugerencias").get(0).path("consejos").toString().contains("Sin contratista"));
        assertEquals(1, leer(supervisor, BASE + "/plan").path("lineas").size());

        var datos = Map.of("revision", 0, "objeto", "Prestar servicios de ensayo", "valor", "1500000",
                "plazo", "3 meses", "necesidadTexto", "Texto", "nbc", "Derecho", "formaPago", "Mensual",
                "poliza", "NO", "obligaciones", "Una obligación");
        recibir(postJson(enlace, estudio, datos));
        assertEquals(1, leer(enlace, tablero).path("mias").size());
        recibir(postJson(jefe, BASE + "/estudios/asignar", Map.of("area", "2300", "usuario", juridico.usuario())));
        recibir(postJson(enlace, estudio + "/enviar", Map.of("revision", 1)));
        assertEquals(0, leer(enlace, tablero).path("mias").size());
        assertEquals(1, leer(enlace, tablero).path("otras").size());
        assertEquals(1, leer(juridico, tablero).path("mias").size());

        var devolver = multipart(estudio + "/revisar").param("revision", "2").param("accion", "DEVOLVER")
                .param("nota", "Corregir").session(juridico.sesion()).header("X-CSRF-TOKEN", juridico.csrf());
        mvc.perform(devolver).andExpect(status().isOk());
        var devuelto = leer(enlace, tablero);
        assertTrue(devuelto.path("mias").get(0).path("devuelta").asBoolean());
        assertEquals(1, devuelto.path("areas").get(0).path("devueltas").asInt());

        // Tras una devolución el área guarda y vuelve a enviar.
        var corregido = new java.util.LinkedHashMap<String, Object>(datos);
        corregido.put("revision", 3);
        recibir(postJson(enlace, estudio, corregido));
        recibir(postJson(enlace, estudio + "/enviar", Map.of("revision", 4)));
        var firmar = multipart(estudio + "/revisar").file(new MockMultipartFile("archivo", "e.pdf", "application/pdf",
                "%PDF-1.4 ensayo".getBytes())).param("revision", "5").param("accion", "APROBAR")
                .session(juridico.sesion()).header("X-CSRF-TOKEN", juridico.csrf());
        mvc.perform(firmar).andExpect(status().isOk());
        var resuelto = leer(supervisor, tablero);
        assertEquals(0, resuelto.path("otras").size() + resuelto.path("mias").size());
        assertEquals(0, resuelto.path("areas").get(0).path("pendientes").asInt());

        mvc.perform(get(estudio).session(supervisor.sesion())).andExpect(status().isForbidden());
    }
}
