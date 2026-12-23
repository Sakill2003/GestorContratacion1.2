package co.gov.cnsc.gestor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static java.math.BigDecimal.ONE;
import static java.math.BigDecimal.ZERO;

/** Cálculo del F-GF-004 v4. Los errores se guardan con el borrador e impiden su envío. */
public final class Calculo {
    private Calculo() {}

    public static Map<String, Object> evaluar(Map<String, Object> entrada, List<Map<String, Object>> tarifas,
                                             int vigencia, BigDecimal incremento) {
        List<String> alertas = new ArrayList<>();
        List<String> errores = new ArrayList<>();
        String tipo = texto(entrada, "tipo");
        String unidad = texto(entrada, "unidad");
        BigDecimal mes = numero(entrada, "mes", "Mes de inicio (F)", errores);
        BigDecimal duracion = numero(entrada, "duracion", "Duración (G)", errores);
        BigDecimal directo = numero(entrada, "directo", "Costo directo (R)", errores);
        BigDecimal indirecto = numero(entrada, "indirecto", "Costo indirecto (S)", errores);
        boolean mesValido = mes.signum() > 0 && mes.compareTo(BigDecimal.valueOf(12)) <= 0
                && mes.stripTrailingZeros().scale() <= 0;
        if (!mesValido) errores.add("El mes de inicio (F) debe ser un entero entre 1 y 12.");
        if (duracion.signum() <= 0) errores.add("Indique una duración (G) mayor que cero.");
        boolean unidadValida = Set.of("DIAS", "MESES", "ANIOS").contains(unidad);
        if (!unidadValida) errores.add("Seleccione el intervalo (H) en días, meses o años.");

        BigDecimal mensual = ZERO;
        BigDecimal actual = ZERO;
        BigDecimal futura = ZERO;
        boolean proyectada = false;
        if ("PERSONAL".equals(tipo)) {
            Referencia tarifa = referencia(entrada, tarifas, vigencia, alertas, errores);
            mensual = tarifa.mensual();
            proyectada = tarifa.proyectada();
            if (!proyectada && tarifa.identificada() && incremento != null && incremento.signum() > 0) {
                alertas.add("La tabla de " + vigencia + " ya contiene los valores del año. Se omite el incremento de E8.");
            }
            if (mensual.signum() <= 0) errores.add("Se requiere un valor mensual (I) mayor que cero.");
            BigDecimal tasa = proyectada && incremento != null ? incremento : ZERO;
            if (tasa.signum() < 0 || !acotado(tasa)) {
                errores.add("Revise el incremento de E8. Debe ser un número no negativo.");
                tasa = ZERO;
            }
            if ("MESES".equals(unidad)) {
                // I se conserva al peso de la tabla. Únicamente K redondea al millar antes de multiplicar.
                BigDecimal base = mensual.multiply(ONE.add(tasa));
                actual = base.setScale(-3, RoundingMode.UP).setScale(0).multiply(duracion);
                if (mesValido) {
                    BigDecimal excedente = duracion.subtract(BigDecimal.valueOf(13).subtract(mes));
                    if (excedente.signum() > 0) {
                        futura = excedente.multiply(base);
                        errores.add("La duración supera diciembre. K ya incluye la duración completa y L vuelve a sumar "
                                + excedente.stripTrailingZeros().toPlainString()
                                + " mes(es). Separe las vigencias y revise la autorización de vigencias futuras antes de enviar.");
                    }
                }
            } else if (unidadValida) {
                errores.add("En personal, las fórmulas K y L interpretan la duración como meses. "
                        + "Registre el plazo en meses para evitar calcular días o años como mensualidades.");
            }
        } else if ("FINANCIERA".equals(tipo) || "TECNOLOGICA".equals(tipo)) {
            actual = numero(entrada, "actual", "Valor de la vigencia actual (K)", errores);
            futura = numero(entrada, "futura", "Valor de la vigencia futura (L)", errores);
        } else {
            errores.add("Seleccione el tipo de necesidad.");
        }

        BigDecimal total = actual.add(futura);                        // J = K + L
        BigDecimal diferencia = actual.subtract(directo).subtract(indirecto); // T = K − R − S
        if (total.signum() <= 0) errores.add("El valor total (J) debe ser mayor que cero.");
        if (diferencia.signum() != 0) errores.add("La diferencia (T) debe ser cero. Revise que R y S sumen el valor de K.");
        return Map.of("mensual", mensual, "actual", actual, "futura", futura, "total", total,
                "diferencia", diferencia, "proyectada", proyectada, "alertas", alertas, "errores", errores);
    }

    private record Referencia(BigDecimal mensual, boolean proyectada, boolean identificada) {}

    private static Referencia referencia(Map<String, Object> entrada, List<Map<String, Object>> tarifas,
                                         int vigencia, List<String> alertas, List<String> errores) {
        String perfil = texto(entrada, "perfil");
        BigDecimal ingresado = numero(entrada, "mensual", "Valor mensual (I)", errores);
        if (perfil.isBlank()) errores.add("Seleccione el perfil para validar el valor mensual (I).");
        if (tarifas == null || tarifas.isEmpty()) {
            errores.add("Cargue la tabla de honorarios de " + vigencia + " o seleccione una tabla anterior para proyectar.");
            return new Referencia(ingresado, false, false);
        }

        BigDecimal anio = numero(tarifas.getFirst(), "vigencia", "Vigencia de la tabla", errores);
        if (anio.signum() <= 0 || anio.stripTrailingZeros().scale() > 0 || anio.compareTo(BigDecimal.valueOf(vigencia)) > 0) {
            errores.add("La vigencia de la tabla debe corresponder al año del plan o a un año anterior.");
            return new Referencia(ingresado, false, false);
        }
        boolean proyeccion = anio.intValueExact() < vigencia;
        if (proyeccion) {
            alertas.add("Proyección para " + vigencia + " con la tabla de " + anio.intValueExact()
                    + ". Solicite la tabla de " + vigencia + " y revise la estimación cuando esté disponible.");
        }
        if (perfil.isBlank()) return new Referencia(ingresado, proyeccion, false);

        List<Map<String, Object>> filas = tarifas.stream().filter(f -> perfil.equals(texto(f, "codigo"))).toList();
        if (filas.size() != 1 || numero(filas.getFirst(), "vigencia", "Vigencia del perfil", errores).compareTo(anio) != 0) {
            errores.add("Revise el perfil. Debe existir una única tarifa en la tabla seleccionada.");
            return new Referencia(ingresado, proyeccion, false);
        }
        BigDecimal mensual = numero(filas.getFirst(), "mensual", "Tarifa del perfil", errores);
        if (ingresado.signum() > 0 && ingresado.compareTo(mensual) != 0) {
            alertas.add("El valor mensual ingresado (" + ingresado.toPlainString()
                    + " COP) difiere de la referencia. Se usa la tarifa del perfil " + perfil
                    + " (" + mensual.toPlainString() + " COP). Revise si corresponde tramitar una excepción.");
        }
        return new Referencia(mensual, proyeccion, true);
    }

    private static String texto(Map<String, Object> fila, String clave) {
        Object valor = fila.get(clave);
        return valor == null ? "" : valor.toString().strip().toUpperCase(Locale.ROOT);
    }

    // Limita exponentes y precisión antes de operar con datos de una carga externa.
    private static boolean acotado(BigDecimal valor) {
        return valor.precision() <= 38 && valor.scale() >= -18 && valor.scale() <= 18;
    }

    private static BigDecimal numero(Map<String, Object> fila, String clave, String campo, List<String> errores) {
        String cadena = texto(fila, clave);
        if (cadena.isEmpty()) return ZERO;
        try {
            if (cadena.length() <= 64) {
                BigDecimal valor = new BigDecimal(cadena);
                if (acotado(valor)) {
                    if (valor.signum() >= 0) return valor;
                    errores.add(campo + " debe ser un número válido no negativo.");
                    // K y L manuales vuelven a ser entrada al revisar un borrador. Mantener
                    // el valor con su error evita que el envío lo acepte como un cero válido.
                    return "actual".equals(clave) || "futura".equals(clave) ? valor : ZERO;
                }
            }
        } catch (NumberFormatException ex) {
            // Las filas incompletas conservan sus datos originales y pueden revisarse en borrador.
        }
        errores.add(campo + " debe ser un número válido no negativo.");
        return ZERO;
    }
}
