package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.validar;

import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * Tiempo de experiencia. Cada periodo cuenta sus dos días extremos; los periodos simultáneos se cuentan una
 * sola vez y al sumar se usa el mes de 30 días y el año de 12 meses.
 */
final class Experiencia {
    private Experiencia() {}

    static final Set<String> TIPOS = Set.of("P", "PR", "R", "L");

    record Tramo(LocalDate desde, LocalDate hasta) {}

    static LocalDate fecha(Object o, String nombre) {
        try {
            return LocalDate.parse(Objects.toString(o, ""));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Indique " + nombre + ".");
        }
    }

    /** Días en convención 360 de la unión de los periodos. */
    static int dias(List<Tramo> tramos) {
        var orden = new ArrayList<>(tramos);
        orden.sort(Comparator.comparing(Tramo::desde));
        int total = 0;
        LocalDate desde = null, hasta = null;
        for (var t : orden) {
            if (desde != null && !t.desde().isAfter(hasta.plusDays(1))) {
                if (t.hasta().isAfter(hasta)) hasta = t.hasta();
                continue;
            }
            if (desde != null) total += entre(desde, hasta);
            desde = t.desde();
            hasta = t.hasta();
        }
        return desde == null ? total : total + entre(desde, hasta);
    }

    private static int entre(LocalDate desde, LocalDate hasta) {
        var p = Period.between(desde, hasta.plusDays(1));
        return p.getYears() * 360 + p.getMonths() * 30 + p.getDays();
    }

    static String texto(int dias) {
        return (dias / 360) + " años, " + (dias % 360 / 30) + " meses y " + (dias % 30) + " días";
    }

    /**
     * Completa cada fila con su tiempo y devuelve los totales. La experiencia profesional se cuenta desde la
     * fecha de grado.
     */
    static Map<String, Object> calcular(List<Map<String, Object>> filas, String grado, LocalDate hoy) {
        var relacionada = new ArrayList<Tramo>();
        var general = new ArrayList<Tramo>();
        var todas = new ArrayList<Tramo>();
        var avisos = new ArrayList<String>();
        int n = 0;
        for (var f : filas) {
            n++;
            String tipo = Objects.toString(f.get("tipo"), "");
            validar(TIPOS.contains(tipo), "Indique el tipo de experiencia de la fila " + n + ".");
            var desde = fecha(f.get("inicio"), "la fecha de inicio de la fila " + n);
            var hasta = fecha(f.get("fin"), "la fecha de fin de la fila " + n);
            validar(!hasta.isBefore(desde), "En la fila " + n + " la fecha de fin es anterior a la de inicio.");
            validar(!hasta.isAfter(hoy), "En la fila " + n + " la fecha de fin es posterior a hoy.");
            if (tipo.startsWith("P") && !grado.isEmpty()) {
                var g = fecha(grado, "la fecha de grado");
                if (desde.isBefore(g)) {
                    avisos.add("Fila " + n + ": la experiencia profesional se cuenta desde el grado.");
                    desde = g;
                }
            }
            if (hasta.isBefore(desde)) {
                f.put("tiempo", texto(0));
                continue;
            }
            var t = new Tramo(desde, hasta);
            f.put("tiempo", texto(entre(desde, hasta)));
            todas.add(t);
            if (tipo.endsWith("R")) relacionada.add(t);
            if (!tipo.equals("R")) general.add(t);
        }
        int suma = todas.stream().mapToInt(t -> entre(t.desde(), t.hasta())).sum();
        if (suma > dias(todas)) avisos.add("Hay periodos simultáneos: se cuentan una sola vez.");
        var r = new LinkedHashMap<String, Object>();
        r.put("relacionada", texto(dias(relacionada)));
        r.put("general", texto(dias(general)));
        r.put("total", texto(dias(todas)));
        r.put("avisos", avisos);
        return r;
    }
}
