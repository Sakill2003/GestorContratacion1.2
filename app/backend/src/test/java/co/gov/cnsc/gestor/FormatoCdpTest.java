package co.gov.cnsc.gestor;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FormatoCdpTest {
    private static final String A="A-02-02-02-008-003|20";
    private static final String C="C-0504-1000-6-20306D-0504010-02";

    private static Map<String,Object> caso(){
        return new LinkedHashMap<>(Map.ofEntries(
            Map.entry("vigencia",2027),Map.entry("contrato","ENSAYO-001"),
            Map.entry("necesidad",72),Map.entry("fecha","2027-01-08"),
            Map.entry("dependencia","Despacho del Comisionado III"),
            Map.entry("solicitante","Persona solicitante de prueba"),Map.entry("cargo","Comisionado"),
            Map.entry("objetivo","Fortalecer las capacidades institucionales para la mejora de la gestión integral de la CNSC."),
            Map.entry("objeto","Prestar asistencia técnica en la validación de los indicadores de gestión."),
            Map.entry("anexos","Estudio previo y evaluación de experiencia de prueba"),
            Map.entry("plazo","Tres meses"),Map.entry("honorarios","$5.172.140 mensuales"),
            Map.entry("profesional","Profesional de prueba"),Map.entry("responsableDac","Responsable de prueba"),
            Map.entry("ordenador","Ordenador de prueba"),Map.entry("total",15516420),
            Map.entry("observaciones","Ejercicio ficticio de la solicitud. Sin efectos presupuestales."),
            Map.entry("distribucion",List.of(linea(A,"2.3.4",15516420)))));
    }

    private static Map<String,Object> linea(String rubro,String uso,long valor){
        return new LinkedHashMap<>(Map.of("rubro",rubro,"linea","PAA-25","uso",uso,"valor",valor));
    }

    private static Map<String,Object> inversion(){
        var d=caso();
        d.put("proyecto","Desarrollo integral de la carrera administrativa nacional");
        d.put("producto","Servicio de selección de candidatos para la provisión de cargos de carrera");
        d.put("viabilidad","VI-123");
        d.put("responsableOap","Responsable OAP de prueba");
        d.put("distribucion",List.of(linea(C+"|20","1.3.8",10000000),linea(C+"|21","1.3.8",5516420)));
        return d;
    }

    private static XSSFCell c(XSSFSheet s,String ref) {
        var id=new CellReference(ref);
        return s.getRow(id.getRow()).getCell(id.getCol());
    }

    private static void importe(XSSFSheet s,String ref,long n){
        var celda=c(s,ref);
        assertEquals(CellType.FORMULA,celda.getCellType(),ref);
        assertEquals(CellType.NUMERIC,celda.getCachedFormulaResultType(),ref);
        assertEquals((double)n,celda.getNumericCellValue(),ref);
    }

    @Test void conservaPlantillaYDejaEspaciosDeFirma() throws Exception {
        try(var modelo=FormatoCdp.class.getResourceAsStream("/cdp/F-GF-001.xlsx")){
            assertEquals("1f405335f497b7fed02d98210db11f8d22c76e1d0e25b9b68eeba3c3c7a551ea",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Objects.requireNonNull(modelo).readAllBytes())));
        }
        var bytes=FormatoCdp.generar(caso());
        try(var w=new XSSFWorkbook(new ByteArrayInputStream(bytes))){
            var s=w.getSheet("F-GF-001");
            assertEquals(2,w.getNumberOfSheets());
            assertTrue(c(w.getSheet("Instrucciones"),"A25").getStringCellValue().contains("ID PAA"));
            assertTrue(c(s,"O2").getStringCellValue().contains("11"));
            assertTrue(c(s,"O3").getStringCellValue().contains("05/05/2025"));
            assertTrue(w.getPrintArea(0).contains("$A$1:$P$39"));
            assertEquals(1,w.getAllPictures().size());
            assertEquals(12,s.getDataValidations().size());
            assertEquals(LocalDate.of(2027,1,8),c(s,"L8").getLocalDateTimeCellValue().toLocalDate());
            assertEquals(CellType.NUMERIC,c(s,"L8").getCellType());
            assertEquals("Despacho del Comisionado III",c(s,"A8").getStringCellValue());
            assertEquals(c(s,"T10").getStringCellValue(),c(s,"J12").getStringCellValue());
            assertEquals(20,c(s,"K12").getNumericCellValue());
            importe(s,"O12",15516420);
            importe(s,"O13",0);
            importe(s,"L14",15516420);
            importe(s,"N14",0);
            importe(s,"O14",15516420);
            assertTrue(c(s,"A16").getStringCellValue().contains("QUINCE MILLONES QUINIENTOS DIECISÉIS MIL CUATROCIENTOS VEINTE PESOS"));
            for(String dato:List.of("ENSAYO-001","ID necesidad 72","ID PAA PAA-25","A-02-02-02-008-003","100 %","$5.172.140"))
                assertTrue(c(s,"A29").getStringCellValue().contains(dato),dato);
            for(String ref:List.of("A34","A36","A38","I38"))
                assertTrue(c(s,ref).getStringCellValue().startsWith("Firma:\n\n"),ref);
            assertTrue(c(s,"A38").getStringCellValue().contains("DAC"));
        }
        String destino=System.getProperty("ejemplo.cdp","");
        if(!destino.isBlank())Files.write(Path.of(destino),bytes,StandardOpenOption.CREATE_NEW);
    }

    @Test void separaRecursosYExtiendeElModeloSinDesplazarListas() throws Exception {
        try(var w=new XSSFWorkbook(new ByteArrayInputStream(FormatoCdp.generar(inversion())))){
            var s=w.getSheetAt(0);
            assertEquals("Inversión",c(s,"A14").getStringCellValue());
            assertEquals(20,c(s,"K13").getNumericCellValue());
            assertEquals(21,c(s,"K14").getNumericCellValue());
            assertEquals(c(s,"W11").getStringCellValue(),c(s,"J14").getStringCellValue());
            importe(s,"O12",0);
            importe(s,"O13",10000000);
            importe(s,"O14",5516420);
            importe(s,"O15",15516420);
            assertEquals("SUM(L12:L14)",c(s,"L15").getCellFormula());
            assertEquals(12,s.getDataValidations().size());
            assertTrue(s.getDataValidations().stream().flatMap(v->Arrays.stream(v.getRegions().getCellRangeAddresses()))
                .anyMatch(r->r.formatAsString().equals("J13:J14")));
            assertTrue(s.isColumnHidden(16));
            assertEquals("Secretaría General",c(s,"Q14").getStringCellValue().strip());
            assertTrue(w.getPrintArea(0).contains("$A$1:$P$40"));
            assertTrue(c(s,"A39").getStringCellValue().contains("VI-123"));
            assertTrue(c(s,"A30").getStringCellValue().contains("Recurso 21"));
            assertTrue(c(s,"E21").getStringCellValue().startsWith("Desarrollo integral"));
        }
    }

    @Test void corrienteYFuturaPorSeparadoConRespaldo() throws Exception {
        var d=inversion();
        var l=linea(C+"|20","1.3.8",11000000);
        l.put("recursoFuturo","21");l.put("futura",4516420);
        d.put("distribucion",List.of(l));
        assertThrows(IllegalArgumentException.class,()->FormatoCdp.generar(d));
        l.put("soporteVF","Aprobación de ensayo VF-001");
        try(var w=new XSSFWorkbook(new ByteArrayInputStream(FormatoCdp.generar(d)))){
            var s=w.getSheetAt(0);
            importe(s,"L14",11000000); importe(s,"N14",4516420); importe(s,"O14",15516420);
            assertEquals(21,c(s,"M13").getNumericCellValue());
            assertTrue(c(s,"A29").getStringCellValue().contains("VF-001"));
        }
    }

    @Test void admiteFuncionamientoEInversionYProporcionesQueSumanCien() throws Exception {
        var d=inversion();
        d.put("total",3);
        d.put("distribucion",List.of(linea(A,"2.3.4",1),linea("A-02-02-02-008-005|20","2.3.4",1),linea(C+"|21","1.3.8",1)));
        try(var w=new XSSFWorkbook(new ByteArrayInputStream(FormatoCdp.generar(d)))){
            var s=w.getSheetAt(0);
            assertEquals("Funcionamiento",c(s,"A13").getStringCellValue());
            assertEquals("Inversión",c(s,"A14").getStringCellValue());
            importe(s,"O15",3);
            assertTrue(c(s,"A30").getStringCellValue().contains("33,3334 %"));
            assertTrue(c(s,"A39").getStringCellValue().contains("DAC"));
            assertTrue(c(s,"A39").getStringCellValue().contains("OAP"));
        }
    }

    @Test void rechazaPartidasIncoherentesYSaldosDeUnPeso(){
        var d=caso();
        for(var filas:List.of(List.of(linea(A,"2.3.4",15516419)), List.of(linea(A,"2.3.4",15516421)),
                List.of(linea(A,"1.3.8",15516420)), List.of(linea("A-02-02-02-008-003|10","2.3.4",15516420)),
                List.of(linea("A-02-02-02-008|20","2.3.4",1),linea(A,"2.3.4",15516419)))){
            d.put("distribucion",filas);
            assertThrows(IllegalArgumentException.class,()->FormatoCdp.generar(d));
        }
        for(String campo:List.of("necesidad","fecha","dependencia","solicitante","total","anexos","objetivo","plazo","honorarios")){
            var incompleto=caso();incompleto.remove(campo);
            assertThrows(IllegalArgumentException.class,()->FormatoCdp.generar(incompleto),campo);
        }
        for(String monto:List.of("1.5","1000000000000001","-10","0")){
            var prueba=caso();prueba.put("total",monto);
            assertThrows(IllegalArgumentException.class,()->FormatoCdp.generar(prueba));
        }
    }

    @Test void letrasEnPesosEnteros(){
        assertEquals("UN PESO MONEDA CORRIENTE",FormatoCdp.letras(1));
        assertEquals("VEINTIÚN MIL CIEN PESOS MONEDA CORRIENTE",FormatoCdp.letras(21100));
        assertEquals("UN MILLÓN DE PESOS MONEDA CORRIENTE",FormatoCdp.letras(1000000));
        assertEquals("MIL MILLONES DE PESOS MONEDA CORRIENTE",FormatoCdp.letras(1000000000));
        assertEquals("UN BILLÓN TREINTA Y UN PESOS MONEDA CORRIENTE",FormatoCdp.letras(1000000000031L));
    }
}
