package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.UnaryOperator;
import java.util.zip.*;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

class FormatoEstudioTest {
    private static final String OBJETO = "Prestar asistencia técnica en la validación de los indicadores de gestión.";
    private static final String OBLIGACIONES = "Revisar la consistencia de las fichas por vigencia.\n" +
        "Identificar diferencias de cobertura entre los registros del área.\n" +
        "Entregar el informe de validación y los soportes.";
    private static final String DOC = "word/document.xml";
    private static final String REL = "word/_rels/document.xml.rels";

    private static Map<String,Object> ejemplo() {
        return Map.ofEntries(
            Map.entry("objeto", OBJETO), Map.entry("obligaciones", OBLIGACIONES),
            Map.entry("dependencia", "Despacho del Comisionado III"),
            Map.entry("contrato", "ENSAYO-001"), Map.entry("vigencia", 2027),
            Map.entry("necesidadTexto", "La dependencia requiere validar los indicadores del primer trimestre."),
            Map.entry("justificacion", "La revisión permitirá corregir las diferencias antes del reporte anual."),
            Map.entry("alcance", "Se analizarán las fichas del trimestre y sus anexos técnicos."),
            Map.entry("entregables", "Informe de validación y soportes."),
            Map.entry("plazo", "tres (3) meses"), Map.entry("valor",15516420),
            Map.entry("idNecesidad", "N-72"), Map.entry("perfil","Profesional A"),
            Map.entry("categoria", "Profesional"), Map.entry("nivel","A"),
            Map.entry("estudios","Título profesional"), Map.entry("experiencia","Sin experiencia"),
            Map.entry("supervision", "Servidor por designar"),
            Map.entry("honorarios", "Resolución 12983 del 17 de diciembre de 2026"),
            Map.entry("formaPago", "Tres mensualidades vencidas de $5.172.140 cada una."));
    }

    private static byte[] original() throws Exception {
        try (var in = FormatoEstudio.class.getResourceAsStream("/estudios/F-GC-003.docx")) {
            return Objects.requireNonNull(in).readAllBytes();
        }
    }

    private static byte[] modificar(byte[] bytes, String parte, UnaryOperator<String> funcion) throws Exception {
        var out = new ByteArrayOutputStream();
        boolean encontro=false;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes)); var salida = new ZipOutputStream(out)) {
            for (ZipEntry entrada; (entrada=zip.getNextEntry())!=null; ) {
                var original=zip.readAllBytes();
                salida.putNextEntry(new ZipEntry(entrada.getName()));
                if (entrada.getName().equals(parte)) {
                    String texto=new String(original, StandardCharsets.UTF_8);
                    String modificado=funcion.apply(texto);
                    assertNotEquals(texto,modificado);
                    salida.write(modificado.getBytes(StandardCharsets.UTF_8));
                    encontro=true;
                } else salida.write(original);
                salida.closeEntry();
            }
            if (!encontro) {
                salida.putNextEntry(new ZipEntry(parte));
                salida.write(funcion.apply("").getBytes(StandardCharsets.UTF_8));
                salida.closeEntry();
            }
        }
        return out.toByteArray();
    }

    @Test void plantillaIntegraEInsuficienteComoEstudio() throws Exception {
        var bytes=original();
        assertEquals("29d5d4add9dad8dc5f64e780fabbeed3717b69870656b73df06b9ce8b5deb19d",
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        var e = assertThrows(IllegalArgumentException.class,()->FormatoEstudio.leer(bytes));
        assertTrue(e.getMessage().contains("Complete el objeto"),e.getMessage());
    }

    @Test void docxEditableEnLosApartadosOriginales() throws Exception {
        var bytes=FormatoEstudio.generar(ejemplo());
        var leido=FormatoEstudio.leer(bytes);
        assertEquals(OBJETO,leido.get("objeto"));
        assertEquals(OBLIGACIONES,leido.get("obligaciones"));
        assertEquals("2027",leido.get("vigenciaDocumento"));
        assertEquals("ENSAYO-001",leido.get("contratoDocumento"));
        try (var doc=new XWPFDocument(new ByteArrayInputStream(bytes))) {
            assertEquals(3,doc.getTables().size());
            assertTrue(doc.getTables().getFirst().getText().contains("N-72"));
            assertTrue(doc.getFooterList().getFirst().getText().contains("BORRADOR SIN FIRMA"));
            assertTrue(doc.getHeaderList().getFirst().getText().contains("F-GC-003"));
            var lineas=doc.getParagraphs().stream().map(p->p.getText().strip()).toList();
            var texto=String.join("\n",lineas);
            for (String s:List.of("ENSAYO-001","Despacho del Comisionado III","Informe de validación y soportes.","$15.516.420","tres (3) meses",
                    "Profesional A","Servidor por designar","Resolución 12983","Obligaciones Generales o Comunes.")) {
                assertTrue(texto.contains(s),s);
            }
            assertFalse(texto.contains("Esta necesidad está incluida"));
            assertFalse(texto.contains("(Firmado)"));
            assertEquals(OBJETO,lineas.get(lineas.indexOf("Objeto")+1));
            var inicio=lineas.indexOf("Obligaciones Específicas:")+1;
            assertEquals(OBLIGACIONES.lines().toList(),lineas.subList(inicio,inicio+3));
            for (int i=0;i<3;i++) assertNotNull(doc.getParagraphs().get(inicio+i).getNumID());
        }
        String salida=System.getProperty("ejemplo.fgc003","");
        if (!salida.isBlank()) Files.write(Path.of(salida),bytes,StandardOpenOption.CREATE_NEW);
    }

    @Test void leeLoQueWordContieneAunqueCambieElObjeto() throws Exception {
        String otro="Revisar el indicador A &amp; B y el consolidado &lt;2027&gt;.";
        var bytes=modificar(FormatoEstudio.generar(ejemplo()),DOC,
            s->s.replace(OBJETO,otro.replace("indicador","indi</w:t></w:r><w:r><w:t>cador")));
        assertEquals("Revisar el indicador A & B y el consolidado <2027>.",FormatoEstudio.leer(bytes).get("objeto"));
    }

    @Test void admitePlantillaDiligenciadaFueraDelGestor() throws Exception {
        var bytes=modificar(original(),DOC,s->s.replace("XXXXXX</w:t></w:r><w:r w:rsidR=\"00FB4490\"",
            "Prestar servicios técnicos</w:t></w:r><w:r w:rsidR=\"00FB4490\"").replace(">xxx</w:t>",">Preparar informes.</w:t>"));
        var dato=FormatoEstudio.leer(bytes);
        assertEquals("Prestar servicios técnicos.",dato.get("objeto"));
        assertEquals("Preparar informes.",dato.get("obligaciones"));
        assertFalse(dato.containsKey("vigenciaDocumento"));
        assertFalse(dato.containsKey("contratoDocumento"));
    }

    @Test void detectaLaReferenciaRealDelArchivoQueSeCarga() throws Exception {
        var docx=FormatoEstudio.generar(ejemplo());
        var otro=modificar(docx,DOC,s->s.replace("2027 · Ref. ENSAYO-001","2028 · Ref. OTRA-002"));
        assertEquals("OTRA-002",FormatoEstudio.leer(otro).get("contratoDocumento"));
        assertEquals("2028",FormatoEstudio.leer(otro).get("vigenciaDocumento"));
        var incompleto=modificar(docx,DOC,s->s.replace("2027 · Ref. ENSAYO-001","Ref. ENSAYO-001"));
        assertThrows(IllegalArgumentException.class,()->FormatoEstudio.leer(incompleto));
    }

    @Test void conservaCaracteresYNoInventaValor() throws Exception {
        var ejemplo=Map.<String,Object>of("objeto","Prestar servicios para A & B <prueba>.","obligaciones","Verificar A & B.");
        var docx=FormatoEstudio.generar(ejemplo);
        assertEquals(ejemplo,FormatoEstudio.leer(docx));
        try (var doc=new XWPFDocument(new ByteArrayInputStream(docx))) {
            assertTrue(doc.getParagraphs().stream().anyMatch(p->p.getText().contains("([por completar])")));
        }
    }

    @Test void rechazaEstudioSinNumeralCuatroODeOtraVersion() throws Exception {
        var docx=FormatoEstudio.generar(ejemplo());
        for (var err:List.of(
            modificar(docx,DOC,s->s.replace(OBJETO,"xxxx.")),
            modificar(docx,DOC,s->s.replace("Obligaciones Específicas", "Otra sección")),
            modificar(docx,"word/header1.xml",s->s.replace(">14<",">15<")),
            modificar(docx,DOC,s->s.replace(OBJETO,"</w:t></w:r><w:r><w:rPr><w:vanish/></w:rPr><w:t>"+OBJETO)))) {
            assertThrows(IllegalArgumentException.class,()->FormatoEstudio.leer(err));
        }
    }

    @Test void rechazaAdjuntosActivosVinculosYXmlInvalido() throws Exception {
        var docx=FormatoEstudio.generar(ejemplo());
        for (var err:List.of(
            modificar(docx,"word/vbaProject.bin",s->"prueba"),
            modificar(docx,"[Content_Types].xml",s->s.replace("wordprocessingml.document.main","word.macroEnabled.main")),
            modificar(docx,REL,s->s.replace("</Relationships>","<Relationship Id=\"rIdExtra\" Type=\"link\" Target=\"https://example.invalid\" TargetMode=\"External\"/></Relationships>")),
            modificar(docx,DOC,s->s.replace("<w:document ","<!DOCTYPE document><w:document ")),
            modificar(docx,DOC,s->s.replace("</w:body>","<w:altChunk/></w:body>")))) {
            assertThrows(IllegalArgumentException.class,()->FormatoEstudio.leer(err));
        }
    }

    @Test void rechazaOtroArchivoYTruncamiento() throws Exception {
        var bytes=original();
        for (var err:List.of(new byte[0],new byte[FormatoEstudio.MAX_DOCX+1],Arrays.copyOf(bytes,bytes.length-32)))
            assertThrows(IllegalArgumentException.class,()->FormatoEstudio.leer(err));
    }

    @Test void exigeLosCamposYElValorEnteroAlGenerar() {
        for (var datos:List.of(Map.of("objeto","","obligaciones","Emitir el informe."),
            Map.of("objeto",OBJETO,"obligaciones","xxx"),Map.of("objeto",OBJETO,"obligaciones",OBLIGACIONES,"valor","2.5"))) {
            assertThrows(IllegalArgumentException.class,()->FormatoEstudio.generar(new HashMap<>(datos)));
        }
    }
}
