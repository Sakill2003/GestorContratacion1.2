package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.*;
import org.junit.jupiter.api.Test;

class FormatoNecesidadesTest {
    private static final LocalDate FECHA=LocalDate.of(2026,12,22);
    private static final String AREA="Dependencia de ensayo";
    private static final List<Map<String,Object>> TARIFAS=List.of(Map.of(
        "codigo","3A","vigencia",2027,"perfil","3 Profesional A","mensual",5172140));

    private static Planeacion.Escenario escenario(int y){
        return new Planeacion.Escenario(y,2027,y>2027?new BigDecimal("0.05"):BigDecimal.ZERO,
            "Referencia ficticia de ensayo",true,TARIFAS);
    }

    private static Map<String,Object> ficha(int y,String tipo,int item){
        var d=new LinkedHashMap<String,Object>();
        d.put("tipo",tipo);d.put("estado","BORRADOR");d.put("id",100L+item);d.put("prioridad",item);
        d.put("item",item);d.put("revision",2);d.put("fecha","2026-11-15");d.put("gasto","FUNCIONAMIENTO");
        d.put("objeto","Servicios de evaluación en el escenario ficticio "+item);
        d.put("idPaa","000123");d.put("idAnterior","00456");d.put("rubro","A-02-02-02-008-003");
        d.put("mes",1);d.put("duracion",3);d.put("unidad","MESES");d.put("concepto","Servicios de apoyo");
        d.put("observaciones","Caso sintético "+item);
        if(tipo.equals("PERSONAL")){
            d.put("perfil","3A");d.put("base",2027);
            d.put("directo",y==2027?15519000:16293000);
        }else{
            d.put("actual",123456);d.put("futura",500);d.put("directo",100000);d.put("indirecto",23456);
        }
        d.putAll(Calculo.evaluar(d,TARIFAS,y,escenario(y).incremento()));
        return d;
    }
    private static XSSFCell c(XSSFSheet s,String ref){
        var a=new CellReference(ref);
        return s.getRow(a.getRow()).getCell(a.getCol());
    }
    private static void calculada(XSSFSheet s,String ref,long esperado){
        var celda=c(s,ref);
        assertEquals(CellType.FORMULA,celda.getCellType(),ref);
        assertEquals(CellType.NUMERIC,celda.getCachedFormulaResultType(),ref);
        assertEquals((double)esperado,celda.getNumericCellValue(),ref);
    }

    @Test void extiendeTablaConservaModeloYReparaFilaDoce() throws Exception {
        try(var in=getClass().getResourceAsStream("/necesidades/F-GF-004-V4.xlsx")){
            assertEquals("1ca8e9a1dc698dcbc85dca3674ec41404f231a8f07e7e4c6c037d363a8e4bba1",
                Planeacion.sha(Objects.requireNonNull(in).readAllBytes()));
        }
        var filas=new ArrayList<Map<String,Object>>();
        for(int n=1;n<=10;n++)filas.add(ficha(2027,n==3?"TECNOLOGICA":n==4?"FINANCIERA":"PERSONAL",n));
        var bytes=FormatoNecesidades.generar(AREA,escenario(2027),filas,FECHA);
        try(var w=new XSSFWorkbook(new ByteArrayInputStream(bytes))){
            var s=w.getSheet("F-GF-004");
            assertEquals(4,w.getNumberOfSheets());
            assertTrue(w.isSheetHidden(w.getSheetIndex("CLASIFICADORES")));
            assertNotNull(w.getSheet("Instructivo"));
            assertEquals(1,w.getAllPictures().size());
            assertEquals("C10:U20",s.getTables().getFirst().getCTTable().getRef());
            assertEquals("C10:U20",s.getTables().getFirst().getCTTable().getAutoFilter().getRef());
            assertEquals("'F-GF-004'!$E$8",w.getName("INCREMENTOVF").getRefersToFormula());
            assertEquals(AREA,c(s,"E7").getStringCellValue());
            assertEquals(FECHA,c(s,"D6").getLocalDateTimeCellValue().toLocalDate());
            assertEquals(0,c(s,"E8").getNumericCellValue());
            for(int n:new int[]{11,12,20}){
                assertEquals(5172140,c(s,"I"+n).getNumericCellValue());
                assertTrue(c(s,"J"+n).getCellFormula().contains("Tabla8"));
                assertTrue(c(s,"L"+n).getCellFormula().contains("INCREMENTOVF"));
                assertEquals("ROUNDUP((I"+n+"*$E$8)+I"+n+",-3)*G"+n,c(s,"K"+n).getCellFormula());
                calculada(s,"J"+n,15519000);calculada(s,"K"+n,15519000);
                calculada(s,"L"+n,0);calculada(s,"T"+n,0);
            }
            for(int n:new int[]{13,14}){
                assertEquals(CellType.BLANK,c(s,"I"+n).getCellType());
                assertEquals(CellType.NUMERIC,c(s,"K"+n).getCellType());
                assertEquals(123456,c(s,"K"+n).getNumericCellValue());
                assertEquals(500,c(s,"L"+n).getNumericCellValue());
                calculada(s,"J"+n,123956);calculada(s,"T"+n,0);
            }
            var control=w.getSheet("Control");
            assertEquals("101",c(control,"B5").getStringCellValue());
            assertEquals("BORRADOR",c(control,"C5").getStringCellValue());
            assertEquals("3A",c(control,"G5").getStringCellValue());
            assertEquals("3 Profesional A",c(control,"H5").getStringCellValue());
            assertEquals(15519000,c(control,"N5").getNumericCellValue());
        }
        var lectura=Libro.leer(bytes);
        assertEquals(AREA,lectura.get("dependencia"));
        assertEquals(FECHA.toString(),lectura.get("fecha"));
        var leidas=Cuadre.filas(lectura,"filas");
        assertEquals(10,leidas.size());
        assertEquals("000123",leidas.getLast().get("idPaa"));
        assertEquals("00456",leidas.getLast().get("idAnterior"));
        assertEquals("MESES",leidas.getLast().get("unidad"));
        assertFalse(leidas.toString().contains("fórmula distinta"));
        String destino=System.getProperty("ejemplo.fgf004");
        if(destino!=null&&!destino.isBlank())Files.write(Path.of(destino),bytes,StandardOpenOption.CREATE_NEW);
    }

    @Test void proyeccionConIncrementoUnicoYCruceDeVigencias()throws Exception{
        var d=ficha(2028,"PERSONAL",1);d.put("mes",11);
        d.putAll(Calculo.evaluar(d,TARIFAS,2028,escenario(2028).incremento()));
        var bytes=FormatoNecesidades.generar(AREA,escenario(2028),List.of(d),FECHA);
        try(var w=new XSSFWorkbook(new ByteArrayInputStream(bytes))){
            var s=w.getSheetAt(0);
            assertEquals(0.05,c(s,"E8").getNumericCellValue());
            assertEquals(5172140,c(s,"I11").getNumericCellValue());
            calculada(s,"K11",16293000);calculada(s,"L11",5430747);
            calculada(s,"J11",21723747);calculada(s,"T11",0);
            assertTrue(c(w.getSheet("Control"),"P5").getStringCellValue().contains("Proyección"));
            assertTrue(c(w.getSheet("Control"),"Q5").getStringCellValue().contains("diciembre"));
        }
    }

    @Test void noInterpretaFormulasDeUsuarioNiPierdeImportesDeBorradores()throws Exception{
        var d=ficha(2027,"PERSONAL",1);d.put("unidad","DIAS");d.put("directo",0);
        d.put("observaciones","=1+2");d.put("objeto","+SUM(A1:A9)");
        d.putAll(Calculo.evaluar(d,TARIFAS,2027,BigDecimal.ZERO));
        var b=ficha(2027,"FINANCIERA",2);b.put("tipo","");
        var bytes=FormatoNecesidades.generar(AREA,escenario(2027),List.of(d,b),FECHA);
        try(var w=new XSSFWorkbook(new ByteArrayInputStream(bytes))){
            var s=w.getSheetAt(0);
            assertEquals("=1+2",c(s,"U11").getStringCellValue());
            assertEquals("+SUM(A1:A9)",c(s,"E11").getStringCellValue());
            assertEquals(0,c(s,"K11").getNumericCellValue());
            assertEquals(123456,c(s,"K12").getNumericCellValue());
            assertTrue(c(w.getSheet("Control"),"Q5").getStringCellValue().contains("fórmulas mensuales"));
            assertTrue(c(w.getSheet("Control"),"Q6").getStringCellValue().contains("clasificar"));
        }
    }

    @Test void sinFichasConservaUnModeloVacioYNoTruncaFilasNiImportes()throws Exception{
        var bytes=FormatoNecesidades.generar(AREA,escenario(2027),List.of(),FECHA);
        assertTrue(Cuadre.filas(Libro.leer(bytes),"filas").isEmpty());
        var d=ficha(2027,"FINANCIERA",1);
        assertThrows(IllegalArgumentException.class,()->FormatoNecesidades.generar(AREA,escenario(2027),
            Collections.nCopies(3001,d),FECHA));
        d.put("actual",1234567890123456L);
        assertThrows(IllegalArgumentException.class,()->FormatoNecesidades.generar(AREA,escenario(2027),List.of(d),FECHA));
        d.put("actual",1000);d.put("objeto","x".repeat(32768));
        assertThrows(IllegalArgumentException.class,()->FormatoNecesidades.generar(AREA,escenario(2027),List.of(d),FECHA));
    }
}
