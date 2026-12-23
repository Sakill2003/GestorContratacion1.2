package co.gov.cnsc.gestor;

import java.io.*;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.*;
import javax.xml.XMLConstants;
import javax.xml.stream.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;

/** Lectura excepcional de F-GF-004 sin ejecutar fórmulas ni usar resultados almacenados. */
public final class Libro {
    private Libro() {}
    private static final int MIB = 1024 * 1024;
    private static final String[] TITULOS = {
        "ÍTEM", "RUBRO", "ID PAA", "ID NECESIDAD", "OBJETO", "MES DE INICIO", "DURACION",
        "INTERVALO", "VALOR MENSUAL", "VALOR TOTAL", "TOTAL VIGENCIA ACTUAL", "TOTAL VIGENCIA FUTURA",
        "ACTIVIDAD", "PRODUCTO", "PROYECTO", "CONCEPTO DEL GASTO", "CONTRATISTA ACTUAL",
        "VALOR COSTO DIRECTO DEL TOTAL VIGENCIA ACTUAL ( J)",
        "VALOR COSTO INDIRECTO DEL TOTAL VIGENCIA ACTUAL ( J)", "DIFERENCIA", "OBSERVACIONES"
    };
    private static final String[] CAMPOS = {
        "item", "rubro", "idPaa", "idAnterior", "objeto", "mes", "duracion", "unidad", "mensual",
        "", "actual", "futura", "actividad", "producto", "proyecto", "concepto", "contratista",
        "directo", "indirecto", "", "observaciones"
    };

    public static Map<String, Object> leer(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > 5 * MIB) {
            throw new IllegalArgumentException("Seleccione un XLSX F-GF-004 no vacío de hasta 5 MB.");
        }
        try {
            comprobarPaquete(bytes);
            try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                if (libro.isMacroEnabled() || !libro.getExternalLinksTable().isEmpty()) {
                    throw new Invalido("Retire las macros y los vínculos externos antes de importar.");
                }
                var hoja = libro.getSheet("F-GF-004");
                if (hoja == null || !clave(encabezado(hoja, 1, 'U')).equals("CODIGO:F-GF-004")
                        || !clave(encabezado(hoja, 2, 'U')).matches("VERSION:4([.,]0)?")) {
                    throw new Invalido("Verifique la hoja F-GF-004 y su identificación en U1 y U2. Se requiere la versión 4.");
                }
                for (int i = 0; i < TITULOS.length; i++) {
                    char letra = (char) ('A' + i);
                    if (!clave(TITULOS[i]).equals(clave(encabezado(hoja, 10, letra)))) {
                        throw new Invalido("Revise " + letra + "10. Se esperaba «" + TITULOS[i] + "».");
                    }
                }
                String d = encabezado(hoja, 7, 'D'), e = encabezado(hoja, 7, 'E');
                if (!d.isBlank() && !e.isBlank() && !clave(d).equals(clave(e))) {
                    throw new Invalido("D7 y E7 indican dependencias distintas. Cargue una sola dependencia.");
                }
                BigDecimal tasa = incremento(hoja, 'E'), alterna = incremento(hoja, 'D');
                if (alterna != null && (tasa == null || alterna.compareTo(tasa) != 0)) {
                    throw new Invalido("Verifique D8 y E8. El incremento usado por el formato debe estar en E8.");
                }
                List<String> notas = new ArrayList<>();
                var nombre = libro.getName("INCREMENTOVF");
                if (nombre == null || !"'F-GF-004'!$E$8".equalsIgnoreCase(nombre.getRefersToFormula())) {
                    notas.add("Revise el nombre INCREMENTOVF del libro. La aplicación toma el incremento de E8.");
                }
                for (Sheet s : libro) if (!Set.of("F-GF-004", "Instructivo", "CLASIFICADORES").contains(s.getSheetName())) {
                    notas.add("Se encontró una hoja adicional. Solo se lee F-GF-004.");
                    break;
                }
                var filas = new ArrayList<Map<String, Object>>();
                for (Row fila : hoja) {
                    if (fila.getRowNum() < 10) continue;
                    if (fila.getRowNum() >= 3010) throw new Invalido("El límite es de 3000 filas por archivo.");
                    var datos = leerFila(fila, notas);
                    if (datos != null) filas.add(datos);
                }
                Map<String, Object> resultado = new LinkedHashMap<>();
                resultado.put("dependencia", d.isBlank() ? e : d);
                resultado.put("fecha", fecha(hoja));
                resultado.put("incremento", tasa);
                resultado.put("filas", filas);
                return resultado;
            }
        } catch (Invalido ex) {
            throw new IllegalArgumentException(ex.getMessage());
        } catch (Exception | StackOverflowError ex) {
            // Evitar exponer al usuario mensajes del analizador con datos de celdas.
            throw new IllegalArgumentException("No se pudo leer el XLSX. Verifique que sea el F-GF-004 v4 sin contraseña ni daños.");
        }
    }

    private static Map<String, Object> leerFila(Row fila, List<String> notas) {
        int n = fila.getRowNum() + 1;
        var datos = new LinkedHashMap<String, Object>();
        var avisos = new ArrayList<>(notas);
        boolean contenido = false;
        for (Cell c : fila) {
            var celda = (XSSFCell) c;
            if (vacia(celda)) continue;
            int i = c.getColumnIndex();
            String ref = c.getAddress().formatAsString();
            if (i >= CAMPOS.length) {
                avisos.add(ref + " está fuera del formato y no se importó.");
                contenido = true;
                continue;
            }
            char col = (char) ('A' + i);
            if (c.getCellType() == CellType.FORMULA) {
                if ("JKLT".indexOf(col) >= 0) {
                    if (!formulaEsperada(celda, col, n)) {
                        avisos.add(ref + " tiene una fórmula distinta. Se descartó el cálculo de Excel.");
                    }
                } else {
                    contenido = true;
                    avisos.add(ref + " contiene una fórmula en un campo de entrada. Ingrese el valor manualmente.");
                }
                continue;
            }
            // Los ítems prenumerados y las fórmulas de la plantilla no representan solicitudes.
            if (i != 0) contenido = true;
            if (col == 'J' || col == 'T') {
                avisos.add(ref + " tiene un valor fijo. La aplicación volverá a calcularlo.");
                continue;
            }
            try {
                Object valor = switch (col) {
                    case 'A', 'F' -> numero(celda).intValueExact();
                    case 'G', 'I', 'K', 'L', 'R', 'S' -> numero(celda);
                    case 'H' -> unidad(texto(celda));
                    default -> texto(celda);
                };
                datos.put(CAMPOS[i], valor);
                if (i == 0 && !Objects.equals(valor, n - 10)) contenido = true;
                if (i == 5 && ((Integer) valor < 1 || (Integer) valor > 12)) {
                    avisos.add(ref + " debe indicar un mes entre 1 y 12.");
                }
                if (valor instanceof BigDecimal x && (x.signum() < 0 || (i == 6 && x.signum() == 0))) {
                    avisos.add("Revise el valor de " + ref + " antes de enviar.");
                }
            } catch (RuntimeException ex) {
                contenido = true;
                avisos.add(ref + " no se pudo leer. Revise el campo «" + TITULOS[i] + "».");
            }
        }
        if (!contenido) return null;
        if (fila.getZeroHeight()) avisos.add("La fila está oculta en Excel. Confirme si debe incluirse.");
        for (int i : new int[]{9, 19}) {
            if (vacia((XSSFCell) fila.getCell(i))) avisos.add("" + (char) ('A' + i) + n + " está vacía. Se calculará en la aplicación.");
        }
        if (datos.containsKey("mensual")) {
            if (vacia((XSSFCell) fila.getCell(10))) avisos.add("Falta K" + n + ". Revise la tarifa y la duración.");
            if (datos.containsKey("actual") || datos.containsKey("futura")) {
                avisos.add("Hay importes manuales en K o L junto con honorarios. Contraste los valores antes de enviar.");
            }
        }
        datos.put("fila", n);
        datos.put("avisos", avisos);
        return datos;
    }

    private static boolean formulaEsperada(XSSFCell c, char col, int n) {
        try {
            String formula = clave(c.getCellFormula())
                    .replace("TABLA8[[#THISROW],[TOTALVIGENCIAACTUAL]]", "K" + n)
                    .replace("TABLA8[[#THISROW],[TOTALVIGENCIAFUTURA]]", "L" + n)
                    .replace("TABLA8[[#THISROW],[MESDEINICIO]]", "F" + n)
                    .replace("TABLA8[[#THISROW],[DURACION]]", "G" + n)
                    .replace("TABLA8[[#THISROW],[VALORMENSUAL]]", "I" + n);
            String esperada = switch (col) {
                case 'J' -> "K@+L@";
                case 'K' -> "ROUNDUP((I@*$E$8)+I@,-3)*G@";
                case 'L' -> "IF(13-F@<G@,(G@-(13-F@))*I@*(1+INCREMENTOVF),0)";
                case 'T' -> "K@-R@-S@";
                default -> "";
            };
            return esperada.replace("@", Integer.toString(n)).equals(formula);
        } catch (RuntimeException ex) { return false; }
    }

    private static String clave(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("[\\p{M}\\s\\p{Z}]", "").toUpperCase(Locale.ROOT);
    }

    private static String unidad(String valor) {
        return switch (clave(valor).replace("(", "").replace(")", "")) {
            case "DIA", "DIAS" -> "DIAS";
            case "MES", "MESES", "MESS" -> "MESES";
            case "ANO", "ANOS", "ANIO", "ANIOS" -> "ANIOS";
            default -> throw new IllegalArgumentException();
        };
    }

    private static boolean vacia(XSSFCell c) {
        return c == null || c.getCellType() == CellType.BLANK
                || (c.getCellType() == CellType.STRING && c.getStringCellValue().isBlank());
    }

    private static String texto(XSSFCell c) {
        if (c.getCellType() == CellType.STRING) return c.getStringCellValue().replace("_x000D_", "").strip();
        if (c.getCellType() == CellType.NUMERIC) {
            var numero = numero(c);
            String patron = c.getCellStyle().getDataFormatString();
            if (patron != null && patron.matches("0{2,24}") && numero.scale() == 0) {
                return String.format(Locale.ROOT, "%0" + patron.length() + "d", numero.toBigIntegerExact());
            }
            return numero.toPlainString();
        }
        throw new IllegalArgumentException();
    }

    private static BigDecimal numero(XSSFCell c) {
        String valor;
        if (c.getCellType() == CellType.NUMERIC && !DateUtil.isCellDateFormatted(c)) {
            valor = c.getRawValue();
        } else if (c.getCellType() == CellType.STRING) {
            valor = texto(c).replace('\u00a0', ' ').strip();
            if (valor.length() > 48) throw new IllegalArgumentException();
            // Solo los importes admiten agrupación de millares. Por ejemplo, E8 = 0.052 es 5,2 %.
            if (c.getRowIndex() >= 10 && c.getColumnIndex() >= 8) {
                if (valor.startsWith("$")) valor = valor.substring(1).strip();
                if (valor.matches("-?[1-9][0-9]{0,2}([. ][0-9]{3})+(,[0-9]+)?")) {
                    valor = valor.replace(".", "").replace(" ", "");
                }
            }
            valor = valor.replace(',', '.');
        } else throw new IllegalArgumentException();
        if (valor == null || valor.length() > 48) throw new IllegalArgumentException();
        BigDecimal x = new BigDecimal(valor);
        if (x.scale() < -18 || x.scale() > 18 || x.precision() - x.scale() > 18) throw new IllegalArgumentException();
        x = x.stripTrailingZeros();
        return x.scale() < 0 ? x.setScale(0) : x;
    }

    private static XSSFCell celda(XSSFSheet hoja, int fila, char columna) {
        var r = hoja.getRow(fila - 1);
        return r == null ? null : r.getCell(columna - 'A');
    }

    private static String encabezado(XSSFSheet hoja, int fila, char columna) {
        var c = celda(hoja, fila, columna);
        if (vacia(c)) return "";
        try { return texto(c); }
        catch (RuntimeException ex) {
            throw new Invalido("Revise " + columna + fila + ". Se requiere un valor sin fórmula.");
        }
    }

    private static String fecha(XSSFSheet hoja) {
        var c = celda(hoja, 6, 'D');
        if (vacia(c)) return "";
        try {
            if (c.getCellType() == CellType.NUMERIC) return c.getLocalDateTimeCellValue().toLocalDate().toString();
            String s = texto(c);
            if (clave(s).matches("DD/MM/AA(AA)?")) return "";
            if (s.contains("/")) {
                String[] p = s.split("/", -1);
                if (p.length != 3 || !p[2].matches("[0-9]{2}([0-9]{2})?")) throw new IllegalArgumentException();
                int anio = Integer.parseInt(p[2]) + (p[2].length() == 2 ? 2000 : 0);
                return LocalDate.of(anio, Integer.parseInt(p[1]), Integer.parseInt(p[0])).toString();
            }
            return LocalDate.parse(s).toString();
        } catch (RuntimeException ex) {
            throw new Invalido("Verifique la fecha de D6. Use día/mes/año.");
        }
    }

    private static BigDecimal incremento(XSSFSheet hoja, char col) {
        var c = celda(hoja, 8, col);
        if (vacia(c)) return null;
        try {
            if (c.getCellType() == CellType.STRING && texto(c).endsWith("%")) {
                String s = texto(c);
                if (!s.matches("[0-9]{1,3}([.,][0-9]{1,8})?\\s*%")) throw new IllegalArgumentException();
                return new BigDecimal(s.substring(0, s.length() - 1).strip().replace(',', '.')).movePointLeft(2);
            }
            return numero(c);
        } catch (RuntimeException ex) {
            throw new Invalido("Verifique el incremento de " + col + "8. Use un porcentaje numérico sin fórmulas.");
        }
    }

    // Límites acumulados antes de cargar el modelo de objetos de POI.
    private static void comprobarPaquete(byte[] bytes) throws IOException, XMLStreamException {
        var fabrica = XMLInputFactory.newDefaultFactory();
        fabrica.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        fabrica.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        fabrica.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        Set<String> partes = new HashSet<>();
        int restante = 16 * MIB;
        int celdas = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry entrada; (entrada = zip.getNextEntry()) != null; ) {
                String ruta = entrada.getName().toLowerCase(Locale.ROOT);
                if (!partes.add(ruta) || partes.size() > 256 || ruta.contains("..") || ruta.startsWith("/")
                        || ruta.contains("\\") || ruta.endsWith(".bin") || ruta.contains("vbaproject")
                        || ruta.startsWith("xl/externallinks/") || ruta.startsWith("xl/embeddings/")
                        || ruta.startsWith("xl/activex/") || ruta.startsWith("xl/macrosheets/")
                        || ruta.startsWith("xl/querytables/") || ruta.equals("xl/connections.xml")) {
                    throw new Invalido("Use un XLSX sin macros, objetos incrustados ni conexiones externas.");
                }
                byte[] parte = zip.readNBytes(Math.min(restante, 8 * MIB) + 1);
                restante -= parte.length;
                if (restante < 0 || parte.length > 8 * MIB) throw new Invalido("El contenido del XLSX es demasiado grande.");
                if (!ruta.endsWith(".xml") && !ruta.endsWith(".rels")) continue;
                var xml = fabrica.createXMLStreamReader(new ByteArrayInputStream(parte));
                int profundidad = 0;
                try {
                    while (xml.hasNext()) {
                        int evento = xml.next();
                        if (evento == XMLStreamConstants.DTD || evento == XMLStreamConstants.ENTITY_REFERENCE) {
                            throw new Invalido("El XML del libro contiene entidades no admitidas.");
                        }
                        if (evento == XMLStreamConstants.END_ELEMENT) profundidad--;
                        if (evento != XMLStreamConstants.START_ELEMENT) continue;
                        if (++profundidad > 64 || ("c".equals(xml.getLocalName()) && ++celdas > 80000)) {
                            throw new Invalido("El libro supera la capacidad de lectura del formato.");
                        }
                        if ("Relationship".equals(xml.getLocalName())) {
                            String destino = xml.getAttributeValue(null, "Target");
                            if ("External".equalsIgnoreCase(xml.getAttributeValue(null, "TargetMode"))
                                    || (destino != null && (destino.contains(":") || destino.startsWith("//")))) {
                                throw new Invalido("Retire los vínculos externos del archivo antes de importarlo.");
                            }
                        }
                        String tipo = xml.getAttributeValue(null, "ContentType");
                        if (tipo != null && tipo.toLowerCase(Locale.ROOT).matches(".*(macro|vba|activex|oleobject).*")) {
                            throw new Invalido("No se admiten libros con macros ni controles activos.");
                        }
                    }
                } finally { xml.close(); }
            }
        }
        if (!partes.contains("xl/workbook.xml") || !partes.contains("[content_types].xml")) {
            throw new Invalido("El archivo no es un libro XLSX válido.");
        }
    }

    private static final class Invalido extends RuntimeException {
        Invalido(String mensaje) { super(mensaje); }
    }
}

