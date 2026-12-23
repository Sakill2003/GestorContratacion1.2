package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.util.*;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

class ProyectosTest {
    private static Map<String,Object> p(String clase,String codigo,String recurso,Object valor) {
        return new LinkedHashMap<>(Map.of("clase",clase,"codigo",codigo,"nombre","Concepto de prueba",
            "recurso",recurso,"valor",valor,"pagina","1"));
    }
    private static List<Map<String,Object>> cuadro() {
        return new ArrayList<>(List.of(
            p("INGRESO","APORTE-NACION","NACION",1500),
            p("INGRESO","31011","PROPIOS",7000),
            p("INGRESO","31012","PROPIOS",3000),
            p("GASTO","A-01-01-01","10",1500),
            p("GASTO","A-02","20",7000),
            p("GASTO","C-0504-1000-6","21",3000)));
    }
    private static Map<String,Object> acto(String tipo,String num,String fecha,List<Map<String,Object>> f) {
        return new LinkedHashMap<>(Map.of("tipo",tipo,"numero",num,"fecha",fecha,"partidas",f,
                "archivo","ensayo.pdf","verificado",true));
    }
    private static Map<String,Object> exp(List<Map<String,Object>> desglose) {
        return Map.of("vigencia",2026,"actos", List.of(
            acto("LEY","2559","2025-12-22",cuadro()),
            acto("DECRETO","1477","2025-12-30",cuadro()),
            acto("ADOPCION","14499","2025-12-31",cuadro()),
            acto("DESAGREGACION","015","2026-01-02",desglose)));
    }
    private static String texto(XWPFDocument d) {
        return String.join("\n",d.getParagraphs().stream().map(p->p.getText()).toList());
    }
    private static XWPFDocument leer(int y,String t,Map<String,Object> e) throws IOException {
        return new XWPFDocument(new ByteArrayInputStream(Proyectos.generar(y,t,e)));
    }
    @Test void adopcionConservaSeisArticulosSinNumerarNiPresuponerSesion() throws IOException {
        try(var d=leer(2026,"ADOPCION",exp(cuadro()))){
            String s=texto(d);
            assertTrue(d.getHeaderList().getFirst().getTables().getFirst().getText().contains("PROYECTO SIN FIRMA"));
            assertTrue(s.contains("ARTÍCULO SEXTO"));
            assertTrue(s.contains("[por asignar]"));
            assertTrue(s.contains("Ejercicio de referencia"));
            assertFalse(s.contains("14499"));
            assertFalse(s.contains("aprobó"));
            assertTrue(s.contains("Ley 2559"));
            assertTrue(s.contains("Decreto 1477"));
            assertTrue(s.contains("sección 3801"));
            assertEquals(2,d.getTables().size());
            for(var tabla:d.getTables()){
                assertTrue(tabla.getRow(0).isRepeatHeader());
                assertEquals("11.500",tabla.getRows().getLast().getCell(3).getText());
            }
        }
    }
    @Test void desagregaSinRepetirLaAdopcion() throws IOException {
        try(var d=leer(2026,"DESAGREGACION",exp(cuadro()))){
            String s=texto(d);
            assertTrue(s.contains("Resolución CNSC 14499 del 31 de diciembre de 2025"));
            assertTrue(s.contains("ARTÍCULO CUARTO"));
            assertFalse(s.contains("ARTÍCULO QUINTO"));
            assertFalse(s.contains("ARTÍCULO PRIMERO. Adoptar"));
            assertTrue(s.contains("SIIF Nación"));
            assertTrue(s.contains("$1.500 (recurso 10)"));
            assertTrue(s.contains("$7.000 del recurso 20"));
            assertTrue(s.contains("$3.000 del recurso 21"));
        }
    }
    @Test void evitaTratarElPresupuestoPorDecretoComoLeyOLiquidacion() throws IOException {
        var anual=acto("LEY","1599","2026-10-22",cuadro());
        anual.put("instrumento","DECRETO");
        var liquida=acto("DECRETO","","",cuadro());liquida.put("verificado",false);
        var propia=acto("DESAGREGACION","","",cuadro());propia.put("verificado",false);
        Map<String,Object> e=Map.of("vigencia",2027,"actos",List.of(anual,liquida,propia));
        try(var doc=leer(2027,"DESAGREGACION",e)){
            String s=texto(doc);
            assertTrue(s.contains("Decreto 1599 del 22 de octubre de 2026"));
            assertTrue(s.contains("Cifras provisionales"));
            assertFalse(s.contains("Ley 1599"));
            assertFalse(s.contains("se adoptó"));
            assertFalse(s.contains("2559"));
            assertFalse(s.contains("1477"));
        }
        liquida.put("numero","1599"); liquida.put("fecha","2026-10-22");
        assertThrows(IllegalArgumentException.class,()->Proyectos.generar(2027,"DESAGREGACION",e));
    }
    @Test void rechazaUnPesoDeDiferenciaYFraccionesDePeso() {
        for (String importe:List.of("2999","3000.25","-1","3.000,00")){
            var d=cuadro();d.getLast().put("valor",importe);
            assertThrows(IllegalArgumentException.class,()->Proyectos.generar(2026,"DESAGREGACION",exp(d)));
        }
    }
    @Test void rechazaDuplicacionDelRubroYDelRecurso() {
        var d=cuadro();d.add(d.getLast());
        assertThrows(IllegalArgumentException.class,()->Proyectos.generar(2026,"DESAGREGACION",exp(d)));
    }
    @Test void detectaMovimientoEntreRecursosAunqueElTotalCuadre() {
        var d=cuadro();d.getLast().put("recurso","20");
        assertThrows(IllegalArgumentException.class,()->Proyectos.generar(2026,"DESAGREGACION",exp(d)));
    }
    @Test void detectaCambioDeFuncionamientoAInversionConIgualFuenteYTotal() {
        var d=cuadro();d.get(4).put("codigo","C-0599-1000-3");
        assertThrows(IllegalArgumentException.class,()->Proyectos.generar(2026,"DESAGREGACION",exp(d)));
    }
    @Test void impideCruceDeVigenciaOVaciadoDeLasPartidas() {
        assertThrows(IllegalArgumentException.class,()->Proyectos.generar(2027,"DESAGREGACION",exp(cuadro())));
        assertThrows(IllegalArgumentException.class,()->Proyectos.generar(2026,"DESAGREGACION",exp(List.of())));
        assertThrows(IllegalArgumentException.class,()->Proyectos.generar(2026,"TRASLADO",exp(cuadro())));
    }
}
