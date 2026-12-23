package co.gov.cnsc.gestor;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static co.gov.cnsc.gestor.Cuadre.filas;
import static java.math.BigDecimal.valueOf;
import static org.junit.jupiter.api.Assertions.*;

class CuadreTest {
    private static final String SERVICIOS = "A-02-02-02-008-003|20";
    private static final String PROYECTO = "C-0504-1000-6-20306D";
    private static final String PRODUCTO = PROYECTO + "-0504010-02";
    private static final long K = 5_000_000L;
    private Map<String, Object> exp, necesidad, imputacion;
    private List<Map<String, Object>> cierres;

    private static Map<String, Object> leer(String archivo) throws IOException {
        try (var entrada = CuadreTest.class.getResourceAsStream("/" + archivo)) {
            assertNotNull(entrada, archivo);
            return new ObjectMapper().readValue(entrada, new TypeReference<>() {});
        }
    }

    @BeforeEach
    void preparar() throws IOException {
        exp = leer("presupuesto2026.json");
        filas(exp, "actos").forEach(a -> a.put("verificado", true));
        cierres = filas(leer("catalogo.json"), "areas");
        cierres.forEach(a -> a.put("lista", true));
        necesidad = new HashMap<>(Map.of("id", 42, "revision", 3, "estado", "PRIORIZADA",
                "tipo", "PERSONAL", "gasto", "FUNCIONAMIENTO", "rubro", "A-02-02-02-008-003",
                "actual", K, "futura", 0, "total", K, "diferencia", 0));
        imputacion = new HashMap<>(Map.of("id", 42, "revision", 3, "rubro", SERVICIOS,
                "valor", K, "linea", "PAA-17"));
        exp.put("distribucion", List.of(imputacion));
    }

    private Map<String, Object> informe() {
        return Cuadre.comparar(2026, exp, List.of(necesidad), cierres);
    }

    private List<Map<String, Object>> partidas(int nivel) {
        return filas(filas(exp, "actos").get(nivel), "partidas");
    }

    private Map<String, Object> partida(int nivel, String clave) {
        return partidas(nivel).stream().filter(p -> Cuadre.llave(p).equals(clave)).findFirst().orElseThrow();
    }

    private static Map<String, Object> techo(Map<String, Object> r, String clave) {
        return filas(r, "techos").stream().filter(t -> clave.equals(t.get("rubro"))).findFirst().orElseThrow();
    }

    private static void bloquea(Map<String, Object> r, String texto) {
        assertEquals(false, r.get("conciliable"));
        assertTrue(r.get("alertas").toString().contains(texto), () -> r.get("alertas").toString());
    }

    @Test
    void cadaActoSumaUnaSolaVezLaSeccion3801() {
        var r = informe();
        assertEquals(List.of(), r.get("alertas"));
        assertEquals(true, r.get("conciliable"));
        assertEquals(4, r.get("nivel"));
        var cuadros = filas(r, "cuadros");
        assertEquals(List.of(7, 18, 18, 79), cuadros.stream().map(c -> c.get("filas")).toList());
        for (var c : cuadros) {
            assertEquals(valueOf(154_869_049_000L), c.get("ingresos"));
            assertEquals(valueOf(154_869_049_000L), c.get("gastos"));
            assertEquals(valueOf(38_432_674_000L), c.get("funcionamiento"));
            assertEquals(valueOf(116_436_375_000L), c.get("inversion"));
        }
        var techos = filas(r, "techos");
        assertEquals(71, techos.size());
        assertEquals(71, techos.stream().map(t -> t.get("rubro")).distinct().count());
        assertEquals(154_869_049_000L, sumar(techos, "", ""));
        assertEquals(6_826_256_000L, sumar(techos, "", "|10"));
        assertEquals(127_618_365_000L, sumar(techos, "", "|20"));
        assertEquals(20_424_428_000L, sumar(techos, "", "|21"));
        assertEquals(9_322_225_000L, sumar(techos, "A-02-", "|20"));
        // La Resolución 015, p. 4, repite el subtotal del grupo en la subcuenta 001.
        assertEquals(1_305_595_000L, sumar(techos, "A-01-01-03-", "|20"));
        assertEquals(947_267_452L, sumar(techos, "A-01-01-03-001-", "|20"));
    }

    private static long sumar(List<Map<String, Object>> techos, String prefijo, String recurso) {
        return techos.stream().filter(t -> t.get("rubro").toString().startsWith(prefijo)
                        && t.get("rubro").toString().endsWith(recurso))
                .mapToLong(t -> ((BigDecimal) t.get("techo")).longValueExact()).sum();
    }

    @Test
    void en2027ElDecreto1599EsSoloElPrimerNivel() throws IOException {
        var base = Presupuesto.vacio(2027);
        var actos = new ArrayList<>(filas(base, "actos"));
        var fuentes = filas(leer("presupuesto2027.json"), "actos");
        assertEquals(1, fuentes.size());
        var decreto = fuentes.getFirst();
        assertEquals("1599", decreto.get("numero"));
        assertEquals("DECRETO", decreto.get("instrumento"));
        decreto.put("verificado", true);
        actos.set(0, decreto);
        base.put("actos", actos);
        var pendientes = List.of("DECRETO", "ADOPCION", "DESAGREGACION");
        var r = Cuadre.comparar(2027, base, List.of(), cierres);
        assertEquals(1, r.get("nivel"));
        assertEquals(pendientes, r.get("faltan"));
        assertEquals(List.of(), r.get("techos"));
        var primero = filas(r, "cuadros").getFirst();
        assertEquals(valueOf(179_469_072_766L), primero.get("ingresos"));
        assertEquals(valueOf(179_469_072_766L), primero.get("gastos"));
        assertEquals(valueOf(40_849_580_000L), primero.get("funcionamiento"));
        assertEquals(valueOf(138_619_492_766L), primero.get("inversion"));
        bloquea(r, "Faltan documentos cotejados");
    }

    @ParameterizedTest
    @CsvSource({"0,A|NACION", "1,A-01-01-01|10", "2,A-02|20", "3,A-02-02-02-008-003|20"})
    void unPesoDeMasInvalidaDesdeElNivelAfectado(int nivel, String clave) {
        var p = partida(nivel, clave);
        p.put("valor", ((Number) p.get("valor")).longValue() + 1);
        var r = informe();
        assertEquals(nivel, r.get("nivel"));
        bloquea(r, Cuadre.TIPOS.get(nivel) + " · Ingresos menos gastos = -1 COP");
        bloquea(r, "Diferencia de financiación " + (nivel < 2 ? "NACION" : "PROPIOS") + ": 1 COP");
    }

    @Test
    void compensarUnPesoEntreRecursosDelMismoProductoNoCuadra() {
        partida(3, PRODUCTO + "|20").put("valor", 80_510_730_155L);
        partida(3, PRODUCTO + "|21").put("valor", 20_424_428_001L);
        var r = informe();
        assertEquals(3, r.get("nivel"));
        assertEquals(valueOf(154_869_049_000L), filas(r, "cuadros").getLast().get("gastos"));
        bloquea(r, PROYECTO + "|20 · diferencia frente al superior de 1 COP");
        bloquea(r, PROYECTO + "|21 · diferencia frente al superior de -1 COP");
    }

    @Test
    void noAdmiteDuplicarPartidasAunqueLaSumaSeaIgual() {
        var p = partida(3, SERVICIOS);
        var otra = new HashMap<>(p);
        otra.put("valor", 1);
        p.put("valor", 1_179_902_453L);
        partidas(3).add(otra);
        bloquea(informe(), "Partida duplicada GASTO:" + SERVICIOS);
    }

    @Test
    void detectaPadreAusenteYRecursoIncompatible() {
        var p = partida(3, PRODUCTO + "|21");
        p.put("padre", "C-9999|21");
        bloquea(informe(), "sin correspondencia en ADOPCION");
        p.put("padre", PROYECTO + "|20");
        bloquea(informe(), "Fuente incompatible para " + PRODUCTO + "|21");
    }

    @ParameterizedTest
    @ValueSource(strings = {"D1", "D2", "D3", "PRES", "SG", "DACA", "DVRPCA", "DTIC", "DAC", "OAP", "OAJ", "OCI"})
    void cadaUnaDeLasDoceAreasDebeCerrar(String sigla) {
        assertEquals(12, cierres.size());
        cierres.stream().filter(c -> sigla.equals(c.get("sigla"))).findFirst().orElseThrow().put("lista", false);
        bloquea(informe(), "Falta cerrar el reporte de " + sigla + ".");
    }

    @Test
    void noSePuedeOmitirUnAreaNiSuplirlaConUnCierreDuplicado() {
        cierres.removeLast();
        bloquea(informe(), "doce reportes");
        cierres.add(new HashMap<>(cierres.getFirst()));
        bloquea(informe(), "doce reportes");
        cierres.clear();
        bloquea(informe(), "doce reportes");
    }

    @Test
    void laVigenciaFuturaExigeSoporteYNoConsumeElTechoPresente() {
        necesidad.putAll(Map.of("tipo", "TECNOLOGICA", "futura", 1_200_000_000L, "total", K + 1_200_000_000L));
        imputacion.put("soporteVF", "   ");
        bloquea(informe(), "soporte de vigencia futura");
        imputacion.put("soporteVF", "Autorización de prueba 001");
        var r = informe();
        assertEquals(List.of(), r.get("alertas"));
        assertEquals(valueOf(K), r.get("actual"));
        assertEquals(valueOf(1_200_000_000L), r.get("futura"));
        assertEquals(Map.of("PAA-17", valueOf(K)), r.get("porLinea"));
        assertEquals(valueOf(1_179_902_454L - K), techo(r, SERVICIOS).get("saldo"));
    }

    @Test
    void laProyeccionImpideElCierreAunqueLosCuatroActosCuadren() {
        necesidad.put("proyectada", true);
        var r = informe();
        assertEquals(List.of(), r.get("cuentas"));
        bloquea(r, "tarifa provisional");
    }

    @ParameterizedTest
    @ValueSource(strings = {"A-02-02-02-009-007|20", "A-02-02-02-008-003|21", "A-02|20", "31011|PROPIOS"})
    void rubroSinApropiacionRecursoIncorrectoSubtotalOIngresoNoFinancianElPlan(String clave) {
        imputacion.put("rubro", clave);
        var r = informe();
        bloquea(r, "sin apropiación " + clave);
        bloquea(r, "diferencia sin conciliar de " + K + " COP");
    }

    @Test
    void elSaldoDeOtroRecursoNoCubreExcesosNiCompromisosExternos() {
        necesidad.putAll(Map.of("gasto", "INVERSION", "rubro", PROYECTO));
        var clave = PRODUCTO + "|21";
        imputacion.putAll(Map.of("rubro", clave, "proyecto", PROYECTO));
        Map<String, Object> externo = new HashMap<>(Map.of("rubro", clave, "soporte", "CDP de prueba",
                "valor", 20_424_428_000L - K));
        exp.put("otros", List.of(externo));
        assertEquals(true, informe().get("conciliable"));
        externo.put("valor", 20_424_428_001L - K);
        var r = informe();
        bloquea(r, clave + " · se supera el techo en 1 COP");
        assertEquals(valueOf(-1), techo(r, clave).get("saldo"));
        assertEquals(valueOf(80_510_730_156L), techo(r, PRODUCTO + "|20").get("saldo"));
    }

    @Test
    void distribucionParcialYRevisionAnteriorNoPasan() {
        imputacion.putAll(Map.of("valor", K - 1, "revision", 2));
        var r = informe();
        bloquea(r, "diferencia sin conciliar de 1 COP");
        bloquea(r, "Actualice su distribución");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.001", "-1", "9007199254740992"})
    void noCorrigeImportesInvalidosRedondeando(String valor) {
        imputacion.put("valor", valor);
        assertThrows(IllegalArgumentException.class, this::informe);
    }
}
