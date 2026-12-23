package co.gov.cnsc.gestor;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.*;
import org.apache.poi.xssf.usermodel.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

class LibroTest {
    // Plantilla sintética en memoria. No se guardan datos de personal ni copias del formato.
    private byte[] libro(Consumer<XSSFSheet> preparar) throws IOException {
        try (var w = new XSSFWorkbook(); var b = new ByteArrayOutputStream()) {
            var h = w.createSheet("F-GF-004");
            h.createRow(0).createCell(20).setCellValue("Código: F-GF-004");
            h.createRow(1).createCell(20).setCellValue("Versión: 4.0");
            h.createRow(5).createCell(3).setCellValue("DD/MM/AA");
            h.createRow(6);
            h.createRow(7);
            var tasa = w.createName();
            tasa.setNameName("INCREMENTOVF");
            tasa.setRefersToFormula("'F-GF-004'!$E$8");
            String[] encabezados = ("ÍTEM|RUBRO|ID PAA|ID NECESIDAD|OBJETO|MES DE INICIO|DURACION|INTERVALO|"
                    + "VALOR MENSUAL|VALOR TOTAL|TOTAL VIGENCIA ACTUAL|TOTAL VIGENCIA FUTURA|ACTIVIDAD|PRODUCTO|"
                    + "PROYECTO|CONCEPTO DEL GASTO|CONTRATISTA ACTUAL|VALOR COSTO DIRECTO DEL TOTAL VIGENCIA ACTUAL ( J)  |"
                    + "VALOR COSTO INDIRECTO DEL TOTAL VIGENCIA ACTUAL ( J)  |DIFERENCIA|OBSERVACIONES").split("\\|");
            var titulo = h.createRow(9);
            for (int i = 0; i < encabezados.length; i++) titulo.createCell(i).setCellValue(encabezados[i]);
            for (int n = 11; n <= 18; n++) {
                var r = h.createRow(n - 1);
                r.createCell(0).setCellValue(n - 10);
                String f = "" + n;
                if (n != 12) {
                    r.createCell(9).setCellFormula(("K@+L@").replace("@", f));
                    r.createCell(10).setCellFormula(("ROUNDUP((I@*$E$8)+I@,-3)*G@").replace("@", f));
                }
                r.createCell(11).setCellFormula(("IF(13-F@<G@,(G@-(13-F@))*I@*(1+INCREMENTOVF),0)").replace("@", f));
                r.createCell(19).setCellFormula(("K@-R@-S@").replace("@", f));
            }
            preparar.accept(h);
            w.write(b);
            return b.toByteArray();
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> filas(Map<String, Object> plan) {
        return (List<Map<String, Object>>) plan.get("filas");
    }

    @Test
    void noCreaSolicitudesPorItemsNiFormulas() throws IOException {
        var plan = Libro.leer(libro(h -> {}));
        assertEquals("", plan.get("dependencia"));
        assertEquals("", plan.get("fecha"));
        assertNull(plan.get("incremento"));
        assertTrue(filas(plan).isEmpty());
    }

    @Test
    void distingueCeroDeVacioYConservaAvanceDespuesDeLaTabla() throws IOException {
        var plan = Libro.leer(libro(h -> {
            h.getRow(5).getCell(3).setCellValue("29/10/26");
            h.getRow(6).createCell(4).setCellValue("Dependencia de prueba_x000D_");
            h.getRow(7).createCell(4).setCellValue(0.052);
            var r = h.getRow(10);
            r.createCell(1).setCellValue("C-0001");
            r.createCell(2).setCellValue("0012");
            r.createCell(3).setCellValue(135);
            r.createCell(4).setCellValue("Necesidad de prueba");
            r.createCell(5).setCellValue(2);
            r.createCell(6).setCellValue(8);
            r.createCell(7).setCellValue("Mes (s)");
            r.createCell(8).setCellValue(1500000);
            r.createCell(17).setCellValue(0);
            r.getCell(10).getCTCell().setV("99999999");
            h.getRow(11).createCell(8).setCellValue(5000000);
            h.createRow(25).createCell(20).setCellValue("Avance sin objeto");
        }));
        assertEquals("2026-10-29", plan.get("fecha"));
        assertEquals("Dependencia de prueba", plan.get("dependencia"));
        assertEquals(new BigDecimal("0.052"), plan.get("incremento"));
        var lista = filas(plan);
        assertEquals(3, lista.size());
        var r = lista.get(0);
        assertEquals(11, r.get("fila"));
        assertEquals(1, r.get("item"));
        assertEquals("C-0001", r.get("rubro"));
        assertEquals("0012", r.get("idPaa"));
        assertEquals("135", r.get("idAnterior"));
        assertEquals("MESES", r.get("unidad"));
        assertEquals(2, r.get("mes"));
        assertEquals(new BigDecimal("8"), r.get("duracion"));
        assertEquals(new BigDecimal("1500000"), r.get("mensual"));
        assertEquals(BigDecimal.ZERO, r.get("directo"));
        assertFalse(r.containsKey("indirecto"));
        assertFalse(r.containsKey("actual"));
        assertFalse(r.containsKey("futura"));
        assertEquals(List.of(), r.get("avisos"));
        assertTrue(lista.get(1).get("avisos").toString().contains("K12"));
        assertTrue(lista.get(1).get("avisos").toString().contains("J12"));
        assertEquals(26, lista.get(2).get("fila"));
        assertEquals("Avance sin objeto", lista.get(2).get("observaciones"));
    }

    @Test
    void conservaMontosManualesYDescartaFormulasDeEntrada() throws IOException {
        var plan = Libro.leer(libro(h -> {
            h.getRow(5).getCell(3).setCellValue(LocalDate.of(2026, 12, 19));
            h.getRow(6).createCell(3).setCellValue("Oficina piloto");
            h.getRow(7).createCell(4).setCellValue("5,2%");
            var r = h.getRow(11);
            r.createCell(7).setCellValue("Año(s)");
            r.createCell(10).setCellValue("$ 1.230.000,50");
            r.getCell(11).removeFormula();
            r.getCell(11).setCellValue(0);
            r.createCell(17).setCellFormula("2+3");
            r.getCell(17).getCTCell().setV("5");
            r.getCell(19).setCellFormula("1+1");
            r.createCell(9).setCellValue(15);
            h.getRow(12).createCell(7).setCellValue("Día(s)");
            h.getRow(13).createCell(5).setCellValue("desconocido");
        }));
        assertEquals("2026-12-19", plan.get("fecha"));
        assertEquals(new BigDecimal("0.052"), plan.get("incremento"));
        assertEquals("Oficina piloto", plan.get("dependencia"));
        var lista = filas(plan);
        var r = lista.get(0);
        assertEquals("ANIOS", r.get("unidad"));
        assertEquals(new BigDecimal("1230000.5"), r.get("actual"));
        assertEquals(BigDecimal.ZERO, r.get("futura"));
        assertFalse(r.containsKey("directo"));
        for (String ref : List.of("R12", "T12", "J12")) assertTrue(r.get("avisos").toString().contains(ref));
        assertEquals("DIAS", lista.get(1).get("unidad"));
        assertTrue(lista.get(2).get("avisos").toString().contains("F14"));
    }

    @Test
    void tasaDecimalEnTextoNoEsUnMontoEnMiles() throws IOException {
        var plan = Libro.leer(libro(h -> {
            h.getRow(7).createCell(4).setCellValue("0.052");
            var r = h.getRow(11);
            r.createCell(6).setCellValue("1,25");
            r.createCell(10).setCellValue("2.500.000");
        }));
        assertEquals(new BigDecimal("0.052"), plan.get("incremento"));
        assertEquals(new BigDecimal("1.25"), filas(plan).getFirst().get("duracion"));
        assertEquals(new BigDecimal("2500000"), filas(plan).getFirst().get("actual"));
    }

    @Test
    void rechazaOrigenAmbiguoVersionIncorrectaYDesplazamientoDeColumnas() {
        assertThrows(IllegalArgumentException.class, () -> Libro.leer(libro(h -> {
            h.getRow(6).createCell(3).setCellValue("Oficina 1");
            h.getRow(6).createCell(4).setCellValue("Oficina 2");
        })));
        assertThrows(IllegalArgumentException.class, () -> Libro.leer(libro(h -> h.getRow(7).createCell(3).setCellValue(.1))));
        assertThrows(IllegalArgumentException.class, () -> Libro.leer(libro(h -> h.getRow(1).getCell(20).setCellValue("Versión: 3"))));
        assertThrows(IllegalArgumentException.class, () -> Libro.leer(libro(h -> h.getRow(9).getCell(8).setCellValue("OTRO CAMPO"))));
        assertThrows(IllegalArgumentException.class, () -> Libro.leer(libro(h -> h.createRow(3010).createCell(2).setCellValue("1"))));
    }

    private byte[] paquete(String nombre, String contenido) throws IOException {
        var b = new ByteArrayOutputStream();
        try (var z = new ZipOutputStream(b)) {
            z.putNextEntry(new ZipEntry(nombre));
            z.write(contenido.getBytes(StandardCharsets.UTF_8));
        }
        return b.toByteArray();
    }

    @Test
    void controlaTamanosMacrosYVinculosAntesDeCargarElModelo() {
        assertThrows(IllegalArgumentException.class, () -> Libro.leer(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> Libro.leer(new byte[5 * 1024 * 1024 + 1]));
        var macro = assertThrows(IllegalArgumentException.class, () -> Libro.leer(paquete("xl/vbaProject.bin", "")));
        assertTrue(macro.getMessage().contains("macros"));
        var externo = assertThrows(IllegalArgumentException.class, () ->
                Libro.leer(paquete("_rels/.rels", "<Relationship TargetMode='External' Target='sitio'/>")));
        assertTrue(externo.getMessage().contains("externos"));
        assertThrows(IllegalArgumentException.class, () -> Libro.leer(paquete("xl/workbook.xml", "<!DOCTYPE x><x/>")));
    }

    @Test
    void casoSinteticoDeIntegracion() throws IOException {
        var bytes = libro(h -> {
            h.getRow(5).getCell(3).setCellValue(LocalDate.of(2026, 12, 21));
            h.getRow(6).createCell(3).setCellValue("Despacho III");
            h.getRow(7).createCell(4).setCellValue(0);
            for (int i = 10; i <= 11; i++) {
                var r = h.getRow(i);
                boolean personal = i == 10;
                r.createCell(1).setCellValue(personal ? "A-TEST-01" : "A-TEST-02");
                r.createCell(4).setCellValue(personal ? "Apoyo profesional de prueba" : "Adquisición de equipos de prueba");
                r.createCell(5).setCellValue(1);
                r.createCell(6).setCellValue(personal ? 3 : 1);
                r.createCell(7).setCellValue("Mes (s)");
                if (personal) r.createCell(8).setCellValue(5172140);
                else r.createCell(10).setCellValue(2000000);
                r.createCell(15).setCellValue(personal ? "OTROS SERVICIOS PROFESIONALES, CIENTÍFICOS Y TÉCNICOS"
                        : "MAQUINARIA DE OFICINA, CONTABILIDAD E INFORMÁTICA");
                r.createCell(17).setCellValue(personal ? 15519000 : 2000000);
                r.createCell(18).setCellValue(0);
            }
        });
        var plan = Libro.leer(bytes);
        assertEquals("Despacho III", plan.get("dependencia"));
        assertEquals("2026-12-21", plan.get("fecha"));
        var r = filas(plan);
        assertEquals(2, r.size());
        assertEquals(new BigDecimal("5172140"), r.getFirst().get("mensual"));
        assertEquals(new BigDecimal("15519000"), r.getFirst().get("directo"));
        assertEquals(new BigDecimal("2000000"), r.getLast().get("actual"));
        assertTrue(r.getLast().get("avisos").toString().contains("J12"));
        // Salida de ensayo opcional para pruebas/flujo.py. Nunca se escribe sobre un formato existente.
        String ruta = System.getProperty("avance.fgf004", "");
        if (!ruta.isBlank()) Files.write(Path.of(ruta), bytes, StandardOpenOption.CREATE_NEW);
    }

    @Test
    @EnabledIfSystemProperty(named = "plantilla.fgf004", matches = ".+")
    void validaPlantillaVaciaOriginalOpcionalSinEscribirEnElla() throws IOException {
        var bytes = Files.readAllBytes(Path.of(System.getProperty("plantilla.fgf004")));
        assertTrue(filas(Libro.leer(bytes)).isEmpty());
    }
}

