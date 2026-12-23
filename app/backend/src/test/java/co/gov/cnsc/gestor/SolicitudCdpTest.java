package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.util.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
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
class SolicitudCdpTest extends EnsayoCps {
    private static final String BASE = "/api/2098";

    private static byte[] pdf(int paginas) throws Exception {
        try (var d = new PDDocument(); var s = new ByteArrayOutputStream()) {
            for (int i = 0; i < paginas; i++) d.addPage(new PDPage());
            d.save(s);
            return s.toByteArray();
        }
    }

    private RequestBuilder paso(Cuenta c, String linea, int revision, String accion, byte[] archivo, String... extra) {
        var b = multipart(BASE + "/solicitud-cdp/linea/" + linea + "/paso");
        if (archivo != null) b.file(new MockMultipartFile("archivo", "f.pdf", "application/pdf", archivo));
        b.param("revision", String.valueOf(revision)).param("accion", accion);
        for (int i = 0; i + 1 < extra.length; i += 2) b.param(extra[i], extra[i + 1]);
        return b.session(c.sesion()).header("X-CSRF-TOKEN", c.csrf());
    }

    private Map<String, Object> solicitud(int revision, String valor, String futura) {
        var fila = new LinkedHashMap<String, Object>();
        fila.put("rubro", "C-0505-1000-1");
        fila.put("recurso", "20");
        fila.put("uso", "1.3.8");
        fila.put("valor", valor);
        fila.put("futura", futura);
        fila.put("centroCostos", "CC-01");
        fila.put("proyecto", "Proyecto de ensayo");
        fila.put("producto", "Producto de ensayo");
        fila.put("soporteVF", "Acta de ensayo");
        var d = new LinkedHashMap<String, Object>();
        d.put("revision", revision);
        d.put("gasto", "INVERSION");
        d.put("fecha", "2098-01-15");
        d.put("solicitante", "Solicitante de ensayo");
        d.put("cargo", "Jefe de área");
        d.put("ordenador", "Ordenador de ensayo");
        d.put("objetivo", "Objetivo de ensayo");
        d.put("anexos", "Estudio previo");
        d.put("distribucion", List.of(fila));
        return d;
    }

    @Test
    void cuatroFirmasHastaElCdp() throws Exception {
        dependencia = "2300";
        var enlace = cuenta("ENLACE");
        var jefe = cuenta("JEFEOAJ");
        var juridico = cuenta("OAJ");
        var oap = cuenta("OAP");
        var sg = cuenta("SG");
        var dac = cuenta("DAC");
        recibir(postJson(enlace, BASE + "/plan/linea", Map.of("objeto", "Necesidad de ensayo para el CDP",
                "mensual", "500000", "duracion", "3")));
        String linea = leer(enlace, BASE + "/plan").path("lineas").get(0).path("id").asText();
        String estudio = BASE + "/estudio-plan/linea/" + linea;
        String ruta = BASE + "/solicitud-cdp/linea/" + linea;

        // Sin estudio firmado no hay solicitud.
        mvc.perform(get(ruta).session(enlace.sesion())).andExpect(status().isBadRequest());
        var datos = new LinkedHashMap<String, Object>(Map.of("revision", 0, "objeto", "Prestar servicios de ensayo",
                "valor", "1500000", "plazo", "3 meses", "necesidadTexto", "Texto", "nbc", "Derecho",
                "formaPago", "Mensual", "poliza", "NO", "obligaciones", "Una obligación"));
        recibir(postJson(enlace, estudio, datos));
        recibir(postJson(jefe, BASE + "/estudios/asignar", Map.of("area", "2300", "usuario", juridico.usuario())));
        recibir(postJson(enlace, estudio + "/enviar", Map.of("revision", 1)));
        var firmado = multipart(estudio + "/revisar").file(new MockMultipartFile("archivo", "e.pdf",
                "application/pdf", "%PDF-1.4 ensayo".getBytes())).param("revision", "2").param("accion", "APROBAR")
                .session(juridico.sesion()).header("X-CSRF-TOKEN", juridico.csrf());
        mvc.perform(firmado).andExpect(status().isOk());

        // Topes: saldo de la línea, 15 % y cupo de vigencias futuras.
        mvc.perform(postJson(enlace, ruta, solicitud(0, "1500001", "0"))).andExpect(status().isBadRequest());
        mvc.perform(postJson(enlace, ruta, solicitud(0, "100", "1000"))).andExpect(status().isBadRequest());
        var guardada = recibir(postJson(enlace, ruta, solicitud(0, "1500000", "0")));
        assertEquals("980001", guardada.path("numero").asText());
        assertTrue(mvc.perform(get(ruta + "/excel").session(enlace.sesion())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray().length > 5000);

        mvc.perform(get(ruta).session(sg.sesion())).andExpect(status().isForbidden());
        var primero = pdf(1);
        recibir(paso(enlace, linea, 1, "FIRMAR", primero));
        mvc.perform(paso(sg, linea, 2, "FIRMAR", pdf(2))).andExpect(status().isForbidden());
        mvc.perform(paso(juridico, linea, 2, "FIRMAR", primero)).andExpect(status().isBadRequest());
        assertEquals("DEVUELTO", recibir(paso(juridico, linea, 2, "DEVOLVER", null, "nota", "Corregir"))
                .path("estado").asText());
        recibir(postJson(enlace, ruta, solicitud(3, "1500000", "0")));
        recibir(paso(enlace, linea, 4, "FIRMAR", pdf(1)));
        recibir(paso(juridico, linea, 5, "FIRMAR", pdf(2)));
        mvc.perform(paso(dac, linea, 6, "FIRMAR", pdf(3))).andExpect(status().isForbidden());
        mvc.perform(paso(oap, linea, 6, "FIRMAR", pdf(3))).andExpect(status().isBadRequest());
        recibir(paso(oap, linea, 6, "FIRMAR", pdf(3), "viabilidad", "VB-2098-00001"));
        assertTrue(leer(sg, BASE + "/solicitud-cdp").path("filas").get(0).path("leToca").asBoolean());
        recibir(paso(sg, linea, 7, "FIRMAR", pdf(4)));
        assertEquals("EXPEDIDO", recibir(paso(dac, linea, 8, "CDP", pdf(5), "numeroCdp", "1234",
                "fechaCdp", "2098-02-01")).path("estado").asText());
        recibir(paso(dac, linea, 9, "RP", pdf(6)));

        try (var archivos = java.nio.file.Files.walk(java.nio.file.Path.of("target/documentos-ensayo/2098"))) {
            var nombres = archivos.map(a -> a.getFileName().toString()).toList();
            assertTrue(nombres.stream().anyMatch(n -> n.startsWith("Firma4_Ordenador_980001")));
            assertTrue(nombres.stream().anyMatch(n -> n.startsWith("CDP_1234_980001")));
        }
    }
}
