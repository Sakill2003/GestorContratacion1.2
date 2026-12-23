package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.ZipInputStream;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.*;
import org.junit.jupiter.api.Test;

class FormatoExperienciaTest {
    private static final LocalDate CORTE=LocalDate.of(2027,1,10);
    private static final LocalDate HITO=LocalDate.of(2022,2,1);
    private static final List<Map<String,Object>> MINIMOS=List.of(
        Map.of("tipo","profesional","anios",2),Map.of("tipo","profesional relacionada","anios",1));

    private static Map<String,Object> tramo(String inicio,String fin,String tipo,String soporte){
        return new LinkedHashMap<>(Map.of("desde",inicio,"hasta",fin,"tipo",tipo,"cotejado",true,"soporte",soporte));
    }

    private static Map<String,Object> caso(List<Map<String,Object>> tramos,LocalDate hito){
        var datos=new LinkedHashMap<String,Object>();
        datos.put("contrato","ENSAYO-007");
        datos.put("vigencia","2027");
        datos.put("nombre","Persona ficticia de ensayo");
        datos.put("documento","000000001");
        datos.put("jefe","Jefatura ficticia del ejercicio");
        datos.put("perfil","3D · Profesional D");
        datos.put("objeto","Prestar servicios profesionales para analizar los indicadores y las fuentes de datos de la planeación institucional.");
        datos.put("formacion","Formación profesional de prueba");
        datos.put("experienciaRequerida","2 años de experiencia profesional y 1 año de experiencia profesional relacionada");
        datos.put("tramos",tramos);
        datos.put("corte",CORTE.toString());
        datos.put("hito",hito==null?"":hito.toString());
        datos.put("clasificacion",ClasificadorCps.evaluar(MINIMOS,tramos,CORTE,hito));
        return datos;
    }

    private static byte[] parte(byte[] contenido,String nombre)throws IOException{
        try(var z=new ZipInputStream(new ByteArrayInputStream(contenido))){
            for(var e=z.getNextEntry();e!=null;e=z.getNextEntry())if(e.getName().equals(nombre))return z.readAllBytes();
            throw new AssertionError("Falta "+nombre);
        }
    }

    private static String celda(XWPFTable t,int fila,int columna){
        return t.getRow(fila).getCell(columna).getText();
    }

    @Test void proyectoParcialConservaElOriginalYDejaConceptosYFirmasPendientes() throws Exception {
        byte[] original;
        try(var recurso=getClass().getResourceAsStream("/estudios/formatos.zip")){
            original=parte(Objects.requireNonNull(recurso).readAllBytes(),
                "precontractual/f-gc-007_evaluacion_de_experiencia_v6_20210510_este_si.docx");
        }
        assertEquals("5d5bc56448e91b5679406cfa13c46e1c4c106ae1124e84a14332026aba4d5f27",
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original)));
        var bytes=FormatoExperiencia.generar(Map.of());
        for(String parte:List.of("word/media/image1.jpeg","word/styles.xml","word/numbering.xml","word/_rels/document.xml.rels"))
            assertArrayEquals(parte(original,parte),parte(bytes,parte));
        String cabecera=new String(parte(bytes,"word/header1.xml"),java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(cabecera.contains("NUMPAGES"));
        cabecera=cabecera.replaceAll("<[^>]+>","");
        for(String valor:List.of("F-GC-007","6.0","30/11/2021","PROYECTO SIN FIRMA"))
            assertTrue(cabecera.contains(valor),valor);
        try(var doc=new XWPFDocument(new ByteArrayInputStream(bytes))){
            String t=new XWPFWordExtractor(doc).getText();
            assertEquals(3,doc.getTables().size());
            assertEquals(7,doc.getTables().getLast().getNumberOfRows());
            for(String s:List.of("PROYECTO SIN FIRMA","Habilitación legal","Concepto del área pendiente",
                        "Cotejo incompleto","Firma ___","[Por completar]","[Cotejar título","[Cotejar fecha de grado"))
                assertTrue(t.contains(s),s);
            for(String s:List.of("certifico que cumple","está legalmente habilitado","Revisó: DAC","XXXX","null"))
                assertFalse(t.contains(s),s);
        }
    }

    @Test void trasladaDatosTramosCotejadosYAdvertenciaDeSimultaneidad() throws Exception {
        var datos=caso(List.of(
            tramo("2025-01-01","2027-04-01","PROFESIONAL_RELACIONADA","Folio ficticio 3. Análisis de indicadores y fuentes institucionales."),
            tramo("2022-01-01","2023-12-31","PROFESIONAL","Folio ficticio 1. Análisis profesional de datos."),
            tramo("2023-10-01","2024-12-31","PROFESIONAL","Folio ficticio 2. Seguimiento técnico de proyectos.")),HITO);
        var bytes=FormatoExperiencia.generar(datos);
        try(var doc=new XWPFDocument(new ByteArrayInputStream(bytes))){
            String t=new XWPFWordExtractor(doc).getText();
            for(String k:List.of("vigencia","contrato","nombre","documento","jefe","perfil","formacion","objeto","experienciaRequerida"))
                assertTrue(t.contains(datos.get(k).toString()),k);
            assertTrue(t.contains("simultaneidad"));
            var tabla=doc.getTables().getLast();
            assertEquals(8,tabla.getNumberOfRows());
            assertTrue(celda(tabla,2,2).contains("01/01/2022"));
            assertTrue(celda(tabla,2,1).contains("01/02/2022"));
            assertTrue(celda(tabla,4,1).contains("10/01/2027"));
            for(int i=2;i<=4;i++){
                assertTrue(celda(tabla,i,1).contains("Folio ficticio "+(i-1)));
                assertEquals("[Por completar]",celda(tabla,i,0));
                assertEquals("X",celda(tabla,i,4));
            }
            assertEquals("X",celda(tabla,4,5));
            assertEquals("",celda(tabla,4,6));
            for(int i=5;i<=7;i++)assertEquals("[Por validar]",celda(tabla,i,1));
        }
        String archivo=System.getProperty("ejemplo.fgc007");
        if(archivo!=null && !archivo.isBlank())Files.write(Path.of(archivo),bytes,StandardOpenOption.CREATE_NEW);
    }

    @Test void omiteExcluidosPendientesIncompatiblesYNoVerificados() throws Exception {
        var filas=new ArrayList<Map<String,Object>>();
        for(String tipo:List.of("EXCLUIDA","PENDIENTE","LABORAL","GENERAL","RELACIONADA","PROFESIONAL"))
            filas.add(tramo("2023-01-01","2024-05-01",tipo,"OMITIR "+tipo));
        filas.getLast().put("cotejado",false);
        filas.add(tramo("2020-02-01","2020-12-12","PROFESIONAL","OMITIR antes del hito"));
        filas.add(tramo("2027-02-01","2027-02-20","PROFESIONAL","OMITIR después del corte"));
        filas.add(tramo("2022-03-01","2023-03-01","PROFESIONAL","Cotejo ficticio A & B <prueba>"));
        var datos=caso(filas,HITO);
        try(var doc=new XWPFDocument(new ByteArrayInputStream(FormatoExperiencia.generar(datos)))){
            String t=new XWPFWordExtractor(doc).getText();
            assertFalse(t.contains("OMITIR"));
            assertTrue(t.contains("Cotejo ficticio A & B <prueba>"));
            assertTrue(t.contains("Cotejo incompleto"));
        }
    }

    @Test void esperaElHitoProfesionalAntesDePrecargarLaExperiencia() throws Exception {
        var datos=caso(List.of(tramo("2022-01-01","2025-12-31","PROFESIONAL","Tramo sin hito")),null);
        try(var doc=new XWPFDocument(new ByteArrayInputStream(FormatoExperiencia.generar(datos)))){
            String t=new XWPFWordExtractor(doc).getText();
            assertFalse(t.contains("Tramo sin hito"));
            assertTrue(t.contains("Hito profesional pendiente"));
        }
    }

    @Test void noTransformaLaExperienciaGeneralEnLaboral() throws Exception {
        var tramos=List.of(tramo("2022-01-01","2023-12-31","GENERAL","Tiempo de prueba"));
        var datos=caso(tramos,null);
        datos.put("perfil","Técnico 2B");
        datos.put("experienciaRequerida","1 año de experiencia general y 1 año de experiencia relacionada");
        datos.put("clasificacion",ClasificadorCps.evaluar(List.of(Map.of("tipo","general","anios",1),
            Map.of("tipo","relacionada","anios",1)),tramos,CORTE,null));
        try(var doc=new XWPFDocument(new ByteArrayInputStream(FormatoExperiencia.generar(datos)))){
            var tabla=doc.getTables().getLast();
            assertTrue(celda(tabla,2,1).contains("Experiencia general"));
            for(int i=4;i<=6;i++)assertEquals("",celda(tabla,2,i));
            assertTrue(new XWPFWordExtractor(doc).getText().contains("faltante de experiencia"));
        }
    }
}
