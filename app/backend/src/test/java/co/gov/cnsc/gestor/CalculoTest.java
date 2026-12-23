package co.gov.cnsc.gestor;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static java.math.BigDecimal.ZERO;
import static org.junit.jupiter.api.Assertions.*;

class CalculoTest {
    private static final List<Map<String, Object>> TABLA = List.of(
            Map.of("vigencia", 2027, "codigo", "3A", "mensual", 5_172_140),
            Map.of("vigencia", 2027, "codigo", "1A", "mensual", 3_165_858));

    private static Map<String, Object> personal() {
        return new HashMap<>(Map.of("tipo", "PERSONAL", "perfil", "3A", "unidad", "MESES",
                "mes", 10, "duracion", 3, "directo", 15_519_000));
    }

    private static void monto(Map<String, Object> resultado, String campo, String esperado) {
        BigDecimal valor = assertInstanceOf(BigDecimal.class, resultado.get(campo));
        assertEquals(0, valor.compareTo(new BigDecimal(esperado)), () -> campo + " = " + valor);
    }

    private static void error(Map<String, Object> resultado, String texto) {
        assertTrue(resultado.get("errores").toString().contains(texto), resultado::toString);
    }

    @Test
    void tablaDelPlanIgnoraIncrementoYMontosCalculadosDeOrigen() {
        var fila = personal();
        fila.putAll(Map.of("actual", 1, "futura", 1, "total", 1, "diferencia", 100));
        var r = Calculo.evaluar(fila, TABLA, 2027, new BigDecimal("0.068"));
        assertEquals(false, r.get("proyectada"));
        assertEquals(List.of(), r.get("errores"));
        assertTrue(r.get("alertas").toString().contains("E8"));
        monto(r, "mensual", "5172140");
        monto(r, "actual", "15519000");
        monto(r, "futura", "0");
        monto(r, "total", "15519000");
        monto(r, "diferencia", "0");
        assertEquals(1, fila.get("actual"));
    }

    @Test
    void proyeccionSeAnunciaYAplicaE8UnaVezAntesDelRedondeo() {
        var r = Calculo.evaluar(personal(), List.of(Map.of("vigencia", 2026L, "codigo", "3A",
                "mensual", 4_842_828L)), 2027, new BigDecimal("0.068"));
        assertEquals(true, r.get("proyectada"));
        assertTrue(r.get("alertas").toString().contains("2026"));
        assertTrue(r.get("alertas").toString().contains("2027"));
        assertEquals(List.of(), r.get("errores"));
        monto(r, "mensual", "4842828");
        monto(r, "actual", "15519000");
    }

    @Test
    void cruceCalculaLiteralmenteKYLConDecimalesPeroNoPermiteEnviar() {
        var fila = personal();
        fila.put("mes", 11);
        fila.put("directo", 16_296_000);
        var r = Calculo.evaluar(fila, TABLA, 2028, new BigDecimal("0.05001"));
        // I = 5 172 140. El valor proyectado antes del redondeo es 5 430 798,7214.
        monto(r, "actual", "16293000");
        monto(r, "futura", "5430798.7214");
        monto(r, "total", "21723798.7214");
        monto(r, "diferencia", "-3000");
        error(r, "diciembre");
        error(r, "diferencia");
    }

    @Test
    void elUltimoMesEsValidoYUnMillarExactoNoSeIncrementa() {
        var fila = personal();
        fila.putAll(Map.of("mes", 12, "duracion", 1, "directo", 500_000, "indirecto", 500_000));
        var r = Calculo.evaluar(fila, List.of(Map.of("vigencia", 2027, "codigo", "3A",
                "mensual", 1_000_000)), 2027, ZERO);
        monto(r, "actual", "1000000");
        monto(r, "futura", "0");
        assertEquals(List.of(), r.get("errores"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"DIAS", "ANIOS"})
    void intervalosDePersonalSinConversionAprobadaQuedanEnBorrador(String unidad) {
        var fila = personal();
        fila.put("unidad", unidad);
        var r = Calculo.evaluar(fila, TABLA, 2027, ZERO);
        error(r, "plazo en meses");
        monto(r, "actual", "0");
        monto(r, "futura", "0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FINANCIERA", "TECNOLOGICA"})
    void losOtrosTiposUsanKYLDigitadosYComparanCostosSoloConK(String tipo) {
        var r = Calculo.evaluar(Map.of("tipo", tipo, "mes", 11, "duracion", 90,
                "unidad", "DIAS", "actual", "1000.75", "futura", "400.55", "directo", "300.40",
                "indirecto", "700.35"), List.of(), 2028, new BigDecimal("0.07"));
        assertEquals(List.of(), r.get("errores"));
        assertEquals(false, r.get("proyectada"));
        monto(r, "mensual", "0");
        monto(r, "total", "1401.30");
        monto(r, "diferencia", "0");
    }

    @Test
    void importeImportadoSeConservaHastaQueHayaPerfilYSeAdvierteSiDifiere() {
        var fila = personal();
        fila.remove("perfil");
        fila.put("mensual", 4_842_828);
        var sinPerfil = Calculo.evaluar(fila, TABLA, 2027, ZERO);
        monto(sinPerfil, "mensual", "4842828");
        error(sinPerfil, "perfil");
        fila.put("perfil", "3A");
        var conPerfil = Calculo.evaluar(fila, TABLA, 2027, ZERO);
        monto(conPerfil, "mensual", "5172140");
        assertTrue(conPerfil.get("alertas").toString().contains("4842828"));
        assertEquals(List.of(), conPerfil.get("errores"));
    }

    @Test
    void noSeAceptanTablasFuturasAusentesNiPerfilesAmbiguos() {
        var fila = personal();
        error(Calculo.evaluar(fila, TABLA, 2026, ZERO), "vigencia de la tabla");
        error(Calculo.evaluar(fila, List.of(), 2027, ZERO), "Cargue la tabla");
        error(Calculo.evaluar(fila, List.of(TABLA.getFirst(), TABLA.getFirst()), 2027, ZERO), "única tarifa");
        fila.put("perfil", "8Z");
        error(Calculo.evaluar(fila, TABLA, 2027, ZERO), "perfil");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "13", "1.5", "mal", "1E99999999"})
    void borradorSinDatosOConMesInvalidoNoSeEnvia(String mes) {
        var fila = personal();
        fila.put("mes", mes);
        error(Calculo.evaluar(fila, TABLA, 2027, ZERO), "entre 1 y 12");
        error(Calculo.evaluar(Map.of(), List.of(), 2027, null), "tipo");
    }

    @Test
    void losImportesManualesNegativosNoDesaparecenAlRevisarElBorrador() {
        var fila = new HashMap<String, Object>(Map.of("tipo", "FINANCIERA", "unidad", "MESES",
                "duracion", 3, "mes", 1, "actual", 500, "directo", 500, "futura", -100));
        var borrador = Calculo.evaluar(fila, List.of(), 2027, ZERO);
        monto(borrador, "futura", "-100");
        fila.putAll(borrador);
        error(Calculo.evaluar(fila, List.of(), 2027, ZERO), "vigencia futura");
        fila.put("futura", 0);
        assertEquals(List.of(), Calculo.evaluar(fila, List.of(), 2027, ZERO).get("errores"));
    }

    @Test
    void noSeCompensanValoresNegativosConOtrosPositivos() {
        var r = Calculo.evaluar(Map.of("tipo", "FINANCIERA", "unidad", "ANIOS", "duracion", 0,
                "mes", 1, "actual", -500, "futura", 500, "directo", -500), List.of(), 2027, ZERO);
        error(r, "Costo directo");
        error(r, "Valor de la vigencia actual");
        error(r, "duración");
        error(Calculo.evaluar(Map.of("tipo", "TECNOLOGICA", "mes", 1,
                "unidad", "MESES", "duracion", 1), List.of(), 2027, ZERO), "valor total");
        error(Calculo.evaluar(personal(), TABLA, 2028, new BigDecimal("-0.01")), "incremento");
    }
}
