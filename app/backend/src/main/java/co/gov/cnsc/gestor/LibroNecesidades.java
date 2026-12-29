package co.gov.cnsc.gestor;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Lee la hoja Plan_Necesidades del Excel de Planeación. Las columnas se buscan por su título. */
final class LibroNecesidades {
    private LibroNecesidades() {}

    record Linea(int fila, String idNecesidad, String dependencia, String area, Map<String, Object> datos) {}

    static final String HOJA = "Plan_Necesidades";
    private static final Set<String> DINERO = Set.of("mensual", "total", "actual", "futura", "programado",
            "solicitado", "comprometido", "obligado", "saldo");

    /** Campo interno y comienzo del título normalizado. El orden importa: el primero que coincide gana. */
    private static final String[][] COLUMNAS = {
        {"idNecesidad", "ID_NECESIDAD"}, {"idPaa", "ID_PAA"}, {"vigencia", "VIGENCIA"}, {"objeto", "OBJETO"},
        {"mes", "MES DE INICIO"}, {"duracion", "DURACION"}, {"intervalo", "INTERVALO"},
        {"codigoModalidad", "CODIGO MODALIDAD"}, {"modalidad", "MODALIDAD"}, {"mensual", "VALOR MENSUAL"},
        {"total", "VALOR TOTAL"}, {"actual", "TOTAL VIGENCIA ACTUAL"}, {"futura", "TOTAL VIGENCIA FUTURA"},
        {"dependencia", "DEPENDENCIA"}, {"actividad", "ACTIVIDAD"}, {"concepto", "CONCEPTO_GASTO"},
        {"producto", "PRODUCTO"}, {"proyecto", "PROYECTO"}, {"programado", "PROGRAMACION VIGENTE"},
        {"solicitado", "SOLICITADO"}, {"comprometido", "COMPROMETIDO"}, {"obligado", "OBLIGADO"},
        {"saldo", "SALDO POR SOLICITAR"}, {"categoria", "CATEGORIA"}, {"contratista", "CONTRATISTA ACTUAL"}
    };

    static List<Linea> leer(byte[] bytes, int vigencia) {
        try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var hoja = libro.getSheet(HOJA);
            if (hoja == null) throw new IllegalArgumentException("El archivo no tiene la hoja " + HOJA + ".");
            var formulas = libro.getCreationHelper().createFormulaEvaluator();
            var columnas = new HashMap<String, Integer>();
            int titulos = -1;
            for (int f = 0; f <= 9 && titulos < 0; f++) {
                Row fila = hoja.getRow(f);
                if (fila == null) continue;
                columnas.clear();
                for (Cell c : fila) {
                    if (c.getCellType() != CellType.STRING) continue;
                    String titulo = normalizar(c.getStringCellValue());
                    for (String[] col : COLUMNAS) {
                        if (!columnas.containsKey(col[0]) && titulo.startsWith(col[1])) {
                            columnas.put(col[0], c.getColumnIndex());
                            break;
                        }
                    }
                }
                if (columnas.containsKey("idNecesidad")) titulos = f;
            }
            for (String campo : List.of("idNecesidad", "objeto", "dependencia")) {
                if (!columnas.containsKey(campo)) {
                    throw new IllegalArgumentException("No se encontró la columna " + campo + " en " + HOJA + ".");
                }
            }
            var lineas = new ArrayList<Linea>();
            for (int f = titulos + 1; f <= hoja.getLastRowNum(); f++) {
                Row fila = hoja.getRow(f);
                if (fila == null) continue;
                String id = texto(fila, columnas.get("idNecesidad"), formulas);
                String objeto = texto(fila, columnas.get("objeto"), formulas);
                // Filas de totales y filas vacías no tienen ID numérico ni objeto.
                if (!id.matches("\\d{3,10}") && objeto.isBlank()) continue;
                var datos = new LinkedHashMap<String, Object>();
                for (var col : columnas.entrySet()) {
                    String campo = col.getKey();
                    if (campo.equals("idNecesidad") || campo.equals("dependencia")) continue;
                    String valor = texto(fila, col.getValue(), formulas);
                    if (valor.isBlank()) continue;
                    if (DINERO.contains(campo)) {
                        var numero = numero(valor);
                        if (numero != null) datos.put(campo, numero.setScale(0, RoundingMode.HALF_UP));
                    } else {
                        datos.put(campo, valor);
                    }
                }
                Object anio = datos.remove("vigencia");
                if (anio == null || anio.toString().equals("0")) {
                    datos.put("sinVigencia", true);
                } else if (!anio.toString().equals(String.valueOf(vigencia))) {
                    throw new IllegalArgumentException("La fila " + (f + 1) + " es de la vigencia " + anio
                            + " y usted está cargando " + vigencia + ".");
                }
                String dependencia = texto(fila, columnas.get("dependencia"), formulas);
                // Una necesidad con objeto y dependencia no se pierde por faltarle el ID: entra con uno provisional.
                if (id.isBlank()) {
                    if (dependencia.isBlank()) continue;
                    id = "SIN-ID-" + (f + 1);
                }
                lineas.add(new Linea(f + 1, id, dependencia, area(dependencia), datos));
            }
            if (lineas.isEmpty()) throw new IllegalArgumentException("No se encontraron necesidades en " + HOJA + ".");
            if (lineas.size() > 5000) throw new IllegalArgumentException("El límite es de 5000 necesidades por carga.");
            return lineas;
        } catch (IOException | org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException e) {
            throw new IllegalArgumentException("No fue posible leer el archivo. Cargue un Excel .xlsx.");
        }
    }

    /** Código de área del gestor a partir del nombre escrito en el plan. Vacío si no se reconoce. */
    static String area(String dependencia) {
        String d = normalizar(dependencia);
        if (d.contains("DESPACHO 1") || d.contains("DESPACHO1")) return "1000";
        if (d.contains("EDWIN")) return "1100";
        if (d.contains("CLAUDIA")) return "1200";
        if (d.contains("PRESIDENCIA")) return "2000";
        if (d.contains("SECRETARIA GENERAL")) return "2100";
        if (d.contains("JURIDICA")) return "2200";
        if (d.contains("CONTROL INTERNO")) return "2300";
        if (d.contains("PLANEACION")) return "2400";
        if (d.contains("VIGILANCIA")) return "4000";
        if (d.contains("ADMINISTRACION DE") && d.contains("CARRERA")) return "3000";
        if (d.contains("APOYO CORPORATIVO")) return "5000";
        if (d.contains("TECNOLOG")) return "6000";
        return "";
    }

    static String normalizar(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("\\s+", " ").strip().toUpperCase(Locale.ROOT);
    }

    /** Admite también importes escritos como texto, por ejemplo «$ 5.771.097» o «1.200,50». */
    static BigDecimal numero(String valor) {
        String v = valor.replaceAll("[$\\s\u00a0]", "");
        if (v.matches("-?\\d{1,3}(\\.\\d{3})+(,\\d+)?")) v = v.replace(".", "");
        try {
            return new BigDecimal(v.replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Valor de la celda como texto. Las fórmulas sin resultado guardado se calculan aquí. */
    private static String texto(Row fila, Integer columna, FormulaEvaluator formulas) {
        if (columna == null) return "";
        Cell c = fila.getCell(columna);
        if (c == null) return "";
        CellValue calculado = null;
        CellType tipo = c.getCellType();
        if (tipo == CellType.FORMULA) {
            try {
                calculado = formulas.evaluate(c);
                tipo = calculado == null ? CellType.BLANK : calculado.getCellType();
            } catch (RuntimeException e) {
                tipo = c.getCachedFormulaResultType();
            }
        }
        return switch (tipo) {
            case STRING -> (calculado != null ? calculado.getStringValue() : c.getStringCellValue()).strip();
            case NUMERIC -> BigDecimal.valueOf(calculado != null ? calculado.getNumberValue() : c.getNumericCellValue())
                    .setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
            default -> "";
        };
    }
}
