package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.ZipInputStream;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.Test;

class CertificadoTest {
    private static Map<String,Object> caso() {
        return new LinkedHashMap<>(Map.ofEntries(
            Map.entry("firmante","Nombre ficticio para el ejercicio"),
            Map.entry("fundamento","Resolución CNSC 12315 del 7 de diciembre de 2026, artículo 3, numerales 14 y 15"),
            Map.entry("fecha","2027-01-08"), Map.entry("nombre","Persona de Prueba"),
            Map.entry("documento","000000001"), Map.entry("dependencia","Despacho del Comisionado III"),
            Map.entry("jefe","Jefatura de prueba"), Map.entry("perfil","Profesional"),
            Map.entry("experienciaRequerida","doce meses de experiencia profesional"),
            Map.entry("objeto","Prestar asistencia técnica en la validación de los indicadores de gestión"),
            Map.entry("formacion","título profesional en estadística"),
            Map.entry("experienciaAcreditada","dieciocho meses de experiencia profesional"),
            Map.entry("planta","INEXISTENCIA"),Map.entry("reviso","Revisión de prueba"),
            Map.entry("elaboro","Elaboración de prueba"),Map.entry("contrato","ENSAYO-001"),
            Map.entry("vigencia","2027")));
    }

    private static String texto(XWPFDocument doc) {
        return doc.getParagraphs().stream().map(XWPFParagraph::getText).collect(Collectors.joining("\n"));
    }

    @Test void generaProyectoEditableParaElSecretarioGeneral() throws Exception {
        var datos=caso();
        var bytes=Certificado.generar(datos);
        try(var doc=new XWPFDocument(new ByteArrayInputStream(bytes))) {
            var encabezado=doc.getHeaderList().getFirst();
            var tabla=encabezado.getTables().getFirst();
            assertEquals(2,tabla.getNumberOfRows());
            assertEquals(3,tabla.getRow(0).getTableCells().size());
            assertEquals(4,tabla.getRow(1).getTableCells().size());
            String titulos=tabla.getText();
            for (String t:List.of("CERTIFICADO DE IDONEIDAD Y EXPERIENCIA","F-GC-009","6.0","30/11/2021"))
                assertTrue(titulos.contains(t),t);
            assertTrue(encabezado.getText().contains("PROYECTO SIN FIRMA"));
            assertEquals(1,encabezado.getAllPictures().size());
            var cuerpo=texto(doc);
            for (String s:List.of("EL SECRETARIO GENERAL DE LA COMISIÓN NACIONAL DEL SERVICIO CIVIL",
                "Resolución CNSC 12315 del 7 de diciembre de 2026, artículo 3, numerales 14 y 15",
                "Grupo de Talento Humano", "SIGEP","8 de enero de 2027","no existe personal de planta",
                "Nombre ficticio para el ejercicio\nSecretario General"))
                assertTrue(cuerpo.contains(s),s);
            datos.forEach((k,v)->{
                if(!Set.of("fecha","planta").contains(k)) assertTrue(cuerpo.contains(v.toString()),k);
            });
            for (String s:List.of("3053","Apoyo Corporativo","Área jurídica","insuficiente","equivalencia","(Firmado)"))
                assertFalse(cuerpo.contains(s),s);
            assertTrue(doc.getParagraphs().stream().noneMatch(p->p.getRuns().stream()
                .anyMatch(r->!r.getEmbeddedPictures().isEmpty())));
            assertFalse(doc.getProperties().getCoreProperties().getTitle().contains("000000001"));
        }
        String salida=System.getProperty("ejemplo.certificado","");
        if (!salida.isBlank()) Files.write(Path.of(salida),bytes,StandardOpenOption.CREATE_NEW);
    }

    @Test void separaInsuficienciaYEquivalenciaExpresa() throws Exception {
        var datos=caso();
        datos.put("planta","INSUFICIENCIA");
        datos.put("equivalencia","la equivalencia acreditada en el soporte de prueba");
        datos.put("fundamento","Resolución 12.315 de 2026, artículo 3, numerales 14 y 15");
        try(var doc=new XWPFDocument(new ByteArrayInputStream(Certificado.generar(datos)))) {
            String texto=texto(doc);
            assertTrue(texto.contains("es insuficiente para atender la necesidad"));
            assertFalse(texto.contains("no existe personal de planta"));
            assertTrue(texto.contains("la equivalencia acreditada en el soporte de prueba."));
            assertTrue(texto.contains("Resolución CNSC 12315"));
        }
    }

    @Test void exigeDatosIndividualesSinInventarValores() {
        assertThrows(IllegalArgumentException.class,()->Certificado.generar(null));
        for(String campo:caso().keySet()) {
            var datos=caso();
            datos.remove(campo);
            assertThrows(IllegalArgumentException.class,()->Certificado.generar(datos),campo);
        }
    }

    @Test void rechazaDelegacionHistoricaYCambiosDeCompetenciaNoCotejados() {
        for(String s:List.of("Resolución 3053 de 2021","Resolución 16190 de 2023",
                             "DAC 12315 de 2026","Resolución 12315 y Dirección de Apoyo Corporativo",
                             "Resolución 2020211000030535 y 12315")) {
            var datos=caso();
            datos.put("fundamento",s);
            assertThrows(IllegalArgumentException.class,()->Certificado.generar(datos));
        }
    }

    @Test void rechazaFechasInvalidasYCamposIncompletos() {
        for(var par:List.of(Map.entry("fecha","2026-12-06"),Map.entry("fecha","2027-02-29"),
            Map.entry("fecha","1/2/2027"), Map.entry("documento","abc"),Map.entry("planta","SIN DATO"),
            Map.entry("perfil","xxx"),Map.entry("nombre"," \t "),Map.entry("vigencia","27"))) {
            var datos=caso();
            datos.put(par.getKey(),par.getValue());
            assertThrows(IllegalArgumentException.class,()->Certificado.generar(datos),par.getKey());
        }
    }

    @Test void originalYLogotipoCorrespondenAlArchivoEntregado() throws Exception {
        byte[] fuente;
        try(var in=Certificado.class.getResourceAsStream("/estudios/F-GC-009.doc")) {
            fuente=Objects.requireNonNull(in).readAllBytes();
        }
        assertEquals("09a59321b7f262bfa8e3e1f7ffa5b3d558168072cdddc97cf9245235e594db8c",
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(fuente)));
        try(var zip=new ZipInputStream(Objects.requireNonNull(Certificado.class.getResourceAsStream("/estudios/formatos.zip")))) {
            boolean encontrado=false;
            for(var entrada=zip.getNextEntry();entrada!=null;entrada=zip.getNextEntry()) {
                if (entrada.getName().toLowerCase(Locale.ROOT).contains("f-gc-009_")) {
                    assertArrayEquals(fuente,zip.readAllBytes());
                    encontrado=true;
                }
            }
            assertTrue(encontrado);
        }
        try(var doc=new XWPFDocument(new ByteArrayInputStream(Certificado.generar(caso())))) {
            var imagen=doc.getHeaderList().getFirst().getAllPictures().getFirst().getData();
            assertTrue(imagen.length>0);
            assertEquals(-1, Arrays.mismatch(fuente,9809,9809+imagen.length,imagen,0,imagen.length));
        }
    }
}
