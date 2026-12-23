package co.gov.cnsc.gestor;

import java.text.NumberFormat;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Valor, plazo y forma de pago a partir del honorario mensual: primero la fracción en días (mes de 30)
 * y luego las mensualidades completas, repartidas por vigencia.
 */
final class PlazoEstudio {
    private static final Locale ES = Locale.forLanguageTag("es-CO");

    private PlazoEstudio() {}

    /** Completa valor, plazo y formaPago. Si faltan los datos del cálculo, deja lo que escribió el área. */
    static void calcular(Map<String, Object> d) {
        long mensual = numero(d, "mensual");
        int meses = (int) numero(d, "meses"), dias = (int) numero(d, "dias");
        String inicio = Objects.toString(d.get("inicio"), "");
        Gestor.validar(meses <= 24 && dias <= 29, "Revise el plazo: hasta 24 meses y 29 días.");
        if (mensual == 0 || inicio.isBlank() || meses + dias == 0) return;
        Gestor.validar(inicio.matches("20\\d\\d-(0[1-9]|1[0-2])"), "Indique el mes de inicio.");
        var mes = YearMonth.parse(inicio);
        var porVigencia = new LinkedHashMap<Integer, List<String>>();
        long total = 0;
        if (dias > 0) {
            long valor = Math.round(mensual * dias / 30.0);
            total += valor;
            porVigencia.computeIfAbsent(mes.getYear(), k -> new ArrayList<>()).add("Un primer pago por la suma de "
                    + letras(valor) + ", correspondiente a " + cantidad(dias) + " días del mes de " + nombre(mes)
                    + ", o proporcional al servicio efectivamente prestado.");
            mes = mes.plusMonths(1);
        }
        // Agrupar los meses completos por vigencia: ej. «diez (10) mensualidades vencidas cada una por la suma de...».
        var mesesPorVigencia = new LinkedHashMap<Integer, List<YearMonth>>();
        for (int i = 0; i < meses; i++, mes = mes.plusMonths(1)) {
            total += mensual;
            mesesPorVigencia.computeIfAbsent(mes.getYear(), k -> new ArrayList<>()).add(mes);
        }
        mesesPorVigencia.forEach((anio, lista) -> {
            var pagos = porVigencia.computeIfAbsent(anio, k -> new ArrayList<>());
            if (lista.size() == 1) {
                pagos.add("Una (1) mensualidad vencida por la suma de " + letras(mensual)
                        + ", correspondiente al mes de " + nombre(lista.getFirst()) + ".");
            } else {
                String primero = lista.getFirst().getMonth().getDisplayName(TextStyle.FULL, ES);
                String ultimo = nombre(lista.getLast());
                pagos.add(cantidad(lista.size()) + " mensualidades vencidas, cada una por la suma de "
                        + letras(mensual) + ", correspondientes a los meses de " + primero + " a " + ultimo + ".");
            }
        });
        var texto = new ArrayList<String>();
        porVigencia.forEach((anio, pagos) -> {
            if (porVigencia.size() > 1) texto.add("Para la vigencia " + anio + ":");
            for (int i = 0; i < pagos.size(); i++) texto.add((char) ('a' + i % 26) + ") " + pagos.get(i));
        });
        var plazo = new ArrayList<String>();
        if (dias > 0) plazo.add(cantidad(dias) + (dias == 1 ? " día" : " días"));
        if (meses > 0) plazo.add(cantidad(meses) + (meses == 1 ? " mes" : " meses"));
        d.put("valor", Long.toString(total));
        d.put("plazo", "de " + String.join(" y ", plazo));
        d.put("formaPago", String.join("\n", texto));
    }

    /** Reparto del valor calculado entre la vigencia y las siguientes; nulo si no hubo cálculo. */
    static long[] vigencias(Map<String, Object> d, int vigencia) {
        long mensual = numero(d, "mensual");
        int meses = (int) numero(d, "meses"), dias = (int) numero(d, "dias");
        String inicio = Objects.toString(d.get("inicio"), "");
        if (mensual == 0 || inicio.isBlank() || meses + dias == 0) return null;
        var mes = YearMonth.parse(inicio);
        long actual = 0, futura = 0;
        for (int i = dias > 0 ? -1 : 0; i < meses; i++, mes = mes.plusMonths(1)) {
            long valor = i < 0 ? Math.round(mensual * dias / 30.0) : mensual;
            if (mes.getYear() > vigencia) futura += valor;
            else actual += valor;
        }
        return new long[] {actual, futura};
    }

    private static long numero(Map<String, Object> d, String campo) {
        String v = Objects.toString(d.get(campo), "").strip();
        Gestor.validar(v.matches("\\d{0,12}"), "Escriba solo números en " + campo + ".");
        return v.isEmpty() ? 0 : Long.parseLong(v);
    }

    private static String nombre(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.FULL, ES) + " de " + m.getYear();
    }

    private static String letras(long v) {
        return FormatoCdp.letras(v) + " ($" + NumberFormat.getIntegerInstance(ES).format(v) + ")";
    }

    /** «veinte (20)». */
    static String cantidad(int n) {
        return FormatoCdp.letras(n).replaceFirst(" PESOS?.*$", "").toLowerCase(ES) + " (" + n + ")";
    }
}
