package co.gov.cnsc.gestor;

import java.io.*;
import java.text.NumberFormat;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * Genera el formato oficial F-GC-003 V14 (Estudios previos de contratación directa) en PDF
 * con la misma estructura del Word oficial: encabezado institucional con logo CNSC en cada página
 * (Código F-GC-003, Versión 14, Fecha 26/11/2025, Página X de Y), tabla PAA, tabla UNSPSC,
 * secciones 1 a 10 (incluyendo 8.1 cuando lleva póliza), matriz de riesgos y firmas.
 */
final class FormatoEstudioPdf {
    private static final float M = 48f;
    private static final float W = PDRectangle.LETTER.getWidth() - 2 * M;
    private static final float H = PDRectangle.LETTER.getHeight();
    private static final float TOP_AFTER_HDR = H - 102f;
    private static final float BOTTOM = 48f;
    private static final Locale ES = Locale.forLanguageTag("es-CO");

    private FormatoEstudioPdf() {}

    static byte[] generar(Map<String, Object> d, String dependencia, String idNec, int y) {
        try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            byte[] logo = leerLogo();
            PDImageXObject logoImg = logo == null ? null : PDImageXObject.createFromByteArray(doc, logo, "cnsc-logo");

            // Construimos los bloques y luego paginamos para conocer el total real de páginas (Página X de Y).
            var ctx = new Ctx(doc, reg, bold, logoImg);
            ctx.newPage();

            ctx.centerWrap(reg, 7.6f, 9.5f,
                "(Artículo 2.2.1.2.1.4.9 del Decreto 1082 de 2015, Manual de Contratación, Supervisión e Interventoría adoptado mediante Resolución No. 1700 del 17 de febrero de 2023 modificada por la Resolución 3431 del 29 de abril de 2026 y la Resolución 7752 de 2025, por la cual se adoptan las cláusulas comunes de todos los contratos de prestación de servicios profesionales y de apoyo a la gestión que se celebren con la Comisión Nacional del Servicio Civil - CNSC)");
            ctx.gap(8f);

            // 1
            ctx.h1("1 Descripción de la necesidad");
            ctx.para("La Comisión Nacional del Servicio Civil (CNSC), fue creada por el artículo 130 de la Constitución Política y conformada por la Ley 909 de 2004, como un organismo autónomo de carácter permanente del nivel nacional, independiente de las ramas y órganos del poder público, dotada de personería jurídica, autonomía administrativa y patrimonio propio, tiene dentro de sus funciones la administración y vigilancia de las carreras de los servidores públicos en el país.");
            String nec = str(d.get("necesidadTexto"));
            if (!nec.isBlank()) ctx.para(nec);
            String req = str(d.get("requiere"));
            if (!req.isBlank()) ctx.para("Así las cosas, la CNSC requiere la contratación de " + req);
            String pe = str(d.get("planEstrategico"));
            if (!pe.isBlank()) ctx.para(pe + ", el cual se ve reflejado para la presente necesidad en el Plan Anual de Adquisiciones, vigencia " + y + ", conforme se evidencia en la siguiente tabla:");
            ctx.tabla(
                new float[]{0.25f, 0.17f, 0.20f, 0.38f},
                new String[]{"Objetivo", "Estrategia", "Meta", "Línea del Plan Anual"},
                List.<String[]>of(new String[]{
                    str(d.get("objetivo")),
                    str(d.get("estrategia")).isBlank() ? "N/A" : str(d.get("estrategia")),
                    str(d.get("meta")),
                    "ID Necesidad No. " + idNec + " · ID PAA " + str(d.get("idPaa")) + " · Objeto: " + str(d.get("objeto"))
                })
            );
            ctx.para("Dependencia solicitante: " + dependencia + ".");
            String paaSes = str(d.get("paaSesion")), paaAct = str(d.get("paaActa")), paaMem = str(d.get("paaMemorando"));
            if (!paaSes.isBlank() || !paaAct.isBlank()) {
                ctx.para("Esta necesidad está incluida en el Plan Anual de Adquisiciones, vigencia " + y
                    + ", aprobado por la Sala Plena en sesión del " + paaSes + ", según consta en el Acta No. "
                    + paaAct + ", comunicada mediante Memorando " + paaMem + " de igual fecha.");
            }
            String sala = str(d.get("salaActa"));
            if (!sala.isBlank()) ctx.para("Lo anterior fue aprobado de acuerdo al acta No. " + sala + ".");
            String planta = switch (str(d.get("planta"))) {
                case "1" -> "no hay personal de planta para ejecutar el servicio a contratar.";
                case "3" -> "no hay personal de planta que pueda desarrollar el objeto y obligaciones del contrato, debido al grado de especialización que implica la contratación del servicio.";
                default -> "no hay personal de planta suficiente para ejecutar el servicio a contratar.";
            };
            ctx.para("Por último, es preciso señalar que " + planta);

            // 2
            ctx.h1("2 Identificador del bien o servicio");
            ctx.para("La presente contratación encaja en el siguiente código estándar de productos y servicios de las Naciones Unidas - V.14.801:");
            ctx.tabla(
                new float[]{0.20f, 0.14f, 0.66f},
                new String[]{"Nivel", "Código", "Descripción"},
                List.<String[]>of(
                    new String[]{"Grupo", "F", "Servicios"},
                    new String[]{"Segmento", "80", "Servicios de Gestión, Servicios Profesionales de Empresa y Servicios Administrativos"},
                    new String[]{"Familia", "11", "Servicios de Recursos Humanos"},
                    new String[]{"Clase", "16", "Servicios de Personal Temporal"},
                    new String[]{"Codificación", "80 11 16 00", "Servicios de prestación de servicios profesionales y de apoyo"}
                )
            );

            // 3
            ctx.h1("3 Estudio del sector al que pertenece el objeto para la superación de la necesidad");
            ctx.h2("3.1 Identificación del sector económico al cual pertenece la necesidad");
            ctx.para("La presente necesidad corresponde al sector terciario o sector de servicios, en el cual se agrupan aquellas actividades necesarias para el funcionamiento de la economía y la gestión pública, incluidos los servicios profesionales y de apoyo a la gestión.");
            ctx.h2("3.2 Análisis del mercado, oferta y demanda");
            ctx.para("Frente a la determinación del marco económico de la presente modalidad contractual, la CNSC estandarizó una tabla de honorarios, teniendo en cuenta que el contrato de prestación de servicios es un contrato intuito personae, atendiendo las necesidades comunes en esta materia.");
            ctx.para("En atención a lo informado por la Secretaría de Sesiones de la CNSC mediante memorando No. 2026RI004695 del 17 de diciembre de 2026, la Sala de Comisionados aprobó la tabla de honorarios en sesión de la CNSC del 17 de diciembre de 2026, según consta en acta No. 102, así:");
            ctx.para("• Categoría: " + str(d.get("categoria")) + "\n• Nivel: " + str(d.get("nivel"))
                + "\n• Estudios: " + str(d.get("estudios")) + "\n• Experiencia: " + str(d.get("experiencia")));
            ctx.para("La CNSC requiere de una persona natural con formación en disciplinas pertenecientes a los NBC de " + str(d.get("nbc")) + ".");

            // 4
            ctx.h1("4 Descripción del objeto a contratar con sus especificaciones técnicas");
            ctx.h2("4.1 Objeto");
            ctx.para(str(d.get("objeto")));
            ctx.h2("4.2 Obligaciones del contratista");
            ctx.h2("4.2.1 Obligaciones específicas");
            int n = 1;
            for (String line : str(d.get("obligaciones")).split("\\r?\\n")) {
                String l = line.strip();
                if (l.isEmpty()) continue;
                ctx.para(n++ + " " + l.replaceFirst("^\\d{1,2}[.)]\\s*", ""));
            }
            String pct = str(d.get("porcentajesCentros"));
            if (!pct.isBlank()) {
                ctx.paraBold("Distribución porcentual por centro de costos:");
                ctx.para(pct);
            }
            ctx.h2("4.2.2 Obligaciones generales o comunes");
            ctx.para("Sin perjuicio de las anteriores, se encuentran contenidas en la Resolución No. 7752 de 2025 o la que la modifique o derogue, la cual hace parte integral del presente estudio.");

            ctx.h2("4.3 Plazo");
            ctx.para("El plazo de ejecución del contrato será de " + str(d.get("plazo"))
                + ", contado a partir de la fecha de suscripción del acta de inicio, previo cumplimiento de los requisitos de perfeccionamiento y ejecución del contrato. La vigencia del contrato será igual al plazo de ejecución y seis (6) meses más.");
            ctx.h2("4.4 Domicilio contractual y lugar de ejecución");
            ctx.para("Para todos los efectos legales, el domicilio contractual será Bogotá D. C. El contratista desarrollará su labor en Bogotá D. C.; no obstante, cuando las necesidades del servicio lo requieran, podrá ejecutarla en lugar distinto al domicilio contractual.");
            ctx.h2("4.5 Valor");
            long valNum = num(d.get("valor"));
            ctx.para("El valor del contrato será hasta por la suma de " + cop(valNum) + " (" + FormatoCdp.letras(valNum)
                + "), valor que incluye todos los gastos y costos en que deba incurrir el contratista para el debido cumplimiento del objeto contractual.");
            ctx.paraBold("Forma de pago");
            ctx.para("La CNSC pagará al contratista el valor de los servicios objeto del contrato así: " + str(d.get("formaPago")));
            ctx.para("No obstante lo anterior, los pagos se realizarán de manera proporcional al servicio efectivamente prestado, previa presentación de la factura o documento equivalente firmado por el contratista y el supervisor del contrato, junto con la acreditación del pago de los aportes al Sistema de Seguridad Social Integral (numeral 4.8) y el recibo a satisfacción.");
            ctx.h2("4.6 Supervisión");
            ctx.para("La supervisión del contrato estará a cargo de quien designe la Secretaría General, previa concertación con el despacho o responsable de área.");
            ctx.h2("4.7 Identificación del contrato a celebrar");
            ctx.para("Prestación de servicios.");
            ctx.h2("4.8 Aportes al Sistema de Seguridad Social Integral");
            ctx.para("Para la celebración del contrato, el futuro contratista debe estar afiliado al Sistema de Seguridad Social Integral como trabajador independiente, en cumplimiento de la normativa vigente.");

            // 5 - 10
            ctx.h1("5 Fundamentos jurídicos que soportan la modalidad de selección");
            ctx.para("Contratación directa para la prestación de servicios profesionales y de apoyo a la gestión, según lo establecido en el literal h del numeral 4 del artículo 2 de la Ley 1150 de 2007, en concordancia con el artículo 2.2.1.2.1.4.9 del Decreto 1082 de 2015.");
            ctx.h1("6 Criterios de la oferta más favorable");
            ctx.para("Por ser un contrato de prestación de servicios y de apoyo a la gestión, la CNSC escogerá directamente a la persona natural o jurídica que cumpla con los requisitos de idoneidad y experiencia y se ajuste a la tabla de honorarios vigente.");
            ctx.h1("7 Análisis de los riesgos y asignación de los mismos");
            ctx.para("El contratista tendrá la absoluta responsabilidad en la ejecución de todas las actividades necesarias para el cumplimiento del objeto contractual, considerando los aspectos técnicos, económicos, financieros y del mercado.");
            String mat = str(d.get("matrizRiesgos"));
            if (!mat.isBlank()) {
                var filasR = new ArrayList<String[]>();
                for (String r : mat.split("\\r?\\n")) {
                    if (r.isBlank()) continue;
                    String[] cols = r.split("\\|");
                    filasR.add(new String[]{
                        cols.length > 0 ? cols[0].strip() : "",
                        cols.length > 1 ? cols[1].strip() : "",
                        cols.length > 2 ? cols[2].strip() : "",
                        cols.length > 3 ? cols[3].strip() : "",
                        cols.length > 4 ? cols[4].strip() : ""
                    });
                }
                if (!filasR.isEmpty()) {
                    ctx.tabla(new float[]{0.14f, 0.30f, 0.14f, 0.14f, 0.28f},
                        new String[]{"Clase / Fuente", "Descripción del riesgo", "Probabilidad", "Impacto", "Tratamiento / Asignación"},
                        filasR);
                }
            }

            ctx.h1("8 Análisis que sustenta la exigencia de las garantías");
            if ("SI".equalsIgnoreCase(str(d.get("poliza")))) {
                ctx.h2("8.1 Mecanismos de cobertura del riesgo");
                ctx.para("Teniendo en cuenta la naturaleza del objeto a contratar, la forma de pago y el valor del contrato, se considera necesario exigir garantía de cumplimiento por un valor asegurado equivalente al diez por ciento (10 %) del valor del contrato y una duración igual al plazo del mismo y seis (6) meses más.");
            } else {
                ctx.para("Teniendo en cuenta la naturaleza del objeto a contratar, la forma de pago y el valor del contrato, de acuerdo con lo previsto en el artículo 2.2.1.2.1.4.5 del Decreto 1082 de 2015, NO se considera necesario exigir garantías.");
            }
            ctx.h1("9 Proceso de contratación cobijado por un acuerdo comercial");
            ctx.para("De conformidad con el Decreto 1082 de 2015 y el Manual M-MACPC de Colombia Compra Eficiente, por tratarse de contratación directa, el presente proceso no se encuentra cubierto por acuerdos comerciales.");
            ctx.h1("10 Proceso de contratación incluido en el plan de adquisiciones");
            ctx.para("SÍ: X    NO: ___");

            ctx.gap(16f);
            ctx.para("Dado en Bogotá D. C., el " + str(d.get("fechaTexto")) + ".");
            ctx.gap(22f);
            ctx.paraBold(str(d.get("firmante")).toUpperCase(ES));
            ctx.para(str(d.get("firmanteCargo")).isBlank() ? "Responsable de área" : str(d.get("firmanteCargo")));
            ctx.gap(8f);
            ctx.para("Proyectó: " + str(d.get("proyecto"))
                + (str(d.get("aprobo")).isBlank() ? "" : "\nAprobó: " + str(d.get("aprobo"))));

            ctx.finish();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No fue posible generar el PDF oficial F-GC-003 V14.", e);
        }
    }

    private static class Ctx {
        final PDDocument doc;
        final PDFont reg, bold;
        final PDImageXObject logo;
        final List<PDPage> pages = new ArrayList<>();
        PDPageContentStream cs;
        float y;

        Ctx(PDDocument doc, PDFont reg, PDFont bold, PDImageXObject logo) {
            this.doc = doc; this.reg = reg; this.bold = bold; this.logo = logo;
        }

        void newPage() throws IOException {
            if (cs != null) cs.close();
            var page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);
            pages.add(page);
            cs = new PDPageContentStream(doc, page);
            y = TOP_AFTER_HDR;
        }

        void ensure(float need) throws IOException {
            if (y - need < BOTTOM) newPage();
        }

        void gap(float g) { y -= g; }

        void h1(String t) throws IOException {
            ensure(26f);
            gap(6f);
            cs.beginText(); cs.setFont(bold, 9.6f); cs.newLineAtOffset(M, y); cs.showText(limpio(t)); cs.endText();
            y -= 13f;
        }

        void h2(String t) throws IOException {
            ensure(20f);
            gap(3f);
            cs.beginText(); cs.setFont(bold, 8.8f); cs.newLineAtOffset(M, y); cs.showText(limpio(t)); cs.endText();
            y -= 12f;
        }

        void paraBold(String t) throws IOException {
            drawWrap(bold, 8.5f, 11.2f, t);
            gap(2f);
        }

        void para(String t) throws IOException {
            drawWrap(reg, 8.4f, 11.0f, t);
            gap(3.5f);
        }

        void centerWrap(PDFont f, float size, float lead, String text) throws IOException {
            for (String line : wrap(f, size, limpio(text), W - 12f)) {
                ensure(lead + 2f);
                float tw = f.getStringWidth(line) / 1000f * size;
                cs.beginText(); cs.setFont(f, size); cs.newLineAtOffset(M + (W - tw) / 2f, y); cs.showText(line); cs.endText();
                y -= lead;
            }
        }

        void drawWrap(PDFont f, float size, float lead, String text) throws IOException {
            if (text == null || text.isBlank()) return;
            for (String p : text.split("\\r?\\n")) {
                for (String line : wrap(f, size, limpio(p), W)) {
                    ensure(lead + 2f);
                    cs.beginText(); cs.setFont(f, size); cs.newLineAtOffset(M, y); cs.showText(line); cs.endText();
                    y -= lead;
                }
            }
        }

        void tabla(float[] ws, String[] headers, List<String[]> rows) throws IOException {
            float hh = 17f;
            ensure(hh + 20f);
            cs.setNonStrokingColor(0.90f, 0.92f, 0.94f);
            cs.addRect(M, y - hh, W, hh); cs.fill();
            cs.setNonStrokingColor(0f, 0f, 0f);
            cs.setLineWidth(0.5f);
            float x = M;
            for (int i = 0; i < ws.length; i++) {
                float cw = W * ws[i];
                cs.addRect(x, y - hh, cw, hh); cs.stroke();
                cs.beginText(); cs.setFont(bold, 7.2f); cs.newLineAtOffset(x + 3f, y - 11.5f);
                cs.showText(limpio(headers[i])); cs.endText();
                x += cw;
            }
            y -= hh;
            for (String[] r : rows) {
                var wrapped = new ArrayList<List<String>>();
                int maxL = 1;
                for (int i = 0; i < ws.length; i++) {
                    var wl = wrap(reg, 7.0f, limpio(i < r.length ? r[i] : ""), W * ws[i] - 6f);
                    wrapped.add(wl);
                    maxL = Math.max(maxL, wl.size());
                }
                float rh = Math.max(15f, maxL * 9.0f + 6f);
                ensure(rh + 4f);
                x = M;
                for (int i = 0; i < ws.length; i++) {
                    float cw = W * ws[i];
                    cs.addRect(x, y - rh, cw, rh); cs.stroke();
                    float ty = y - 10f;
                    for (String line : wrapped.get(i)) {
                        cs.beginText(); cs.setFont(reg, 7.0f); cs.newLineAtOffset(x + 3f, ty);
                        cs.showText(line); cs.endText();
                        ty -= 9.0f;
                    }
                    x += cw;
                }
                y -= rh;
            }
            gap(5f);
        }

        void finish() throws IOException {
            if (cs != null) cs.close();
            int total = pages.size();
            for (int i = 0; i < total; i++) {
                try (var h = new PDPageContentStream(doc, pages.get(i), PDPageContentStream.AppendMode.APPEND, true)) {
                    float top = H - 28f, hh = 56f;
                    h.setLineWidth(0.75f);
                    h.addRect(M, top - hh, W, hh); h.stroke();
                    float c1 = M + W * 0.25f, c2 = M + W * 0.78f;
                    h.moveTo(c1, top - hh); h.lineTo(c1, top); h.stroke();
                    h.moveTo(c2, top - hh); h.lineTo(c2, top); h.stroke();
                    for (int k = 1; k <= 3; k++) {
                        float yy = top - hh * k / 4f;
                        h.moveTo(c2, yy); h.lineTo(M + W, yy); h.stroke();
                    }
                    if (logo != null) h.drawImage(logo, M + 8f, top - hh + 8f, W * 0.25f - 16f, hh - 16f);
                    else { h.beginText(); h.setFont(bold, 11f); h.newLineAtOffset(M + 26f, top - 32f); h.showText("CNSC"); h.endText(); }
                    float tw = W * 0.53f;
                    String[] tit = {"FORMATO", "ESTUDIOS PREVIOS DE CONTRATACIÓN DIRECTA", "PRESTACIÓN DE SERVICIOS PROFESIONALES Y DE APOYO"};
                    float ty = top - 16f;
                    for (int t = 0; t < tit.length; t++) {
                        float sz = t == 1 ? 8.0f : 7.0f;
                        float sw = bold.getStringWidth(tit[t]) / 1000f * sz;
                        h.beginText(); h.setFont(bold, sz); h.newLineAtOffset(c1 + (tw - sw) / 2f, ty); h.showText(tit[t]); h.endText();
                        ty -= 12f;
                    }
                    h.beginText(); h.setFont(bold, 6.8f); h.newLineAtOffset(c2 + 4f, top - 10f); h.showText("Código: F-GC-003"); h.endText();
                    h.beginText(); h.setFont(reg, 6.8f); h.newLineAtOffset(c2 + 4f, top - 24f); h.showText("Versión: 14"); h.endText();
                    h.beginText(); h.setFont(reg, 6.8f); h.newLineAtOffset(c2 + 4f, top - 38f); h.showText("Fecha: 26/11/2025"); h.endText();
                    h.beginText(); h.setFont(reg, 6.8f); h.newLineAtOffset(c2 + 4f, top - 52f); h.showText("Página " + (i + 1) + " de " + total); h.endText();
                }
            }
        }
    }

    private static List<String> wrap(PDFont f, float size, String text, float maxW) throws IOException {
        var out = new ArrayList<String>();
        if (text == null || text.isBlank()) { out.add(""); return out; }
        var cur = new StringBuilder();
        for (String w : text.split("\\s+")) {
            if (w.isEmpty()) continue;
            String cand = cur.isEmpty() ? w : cur + " " + w;
            if (f.getStringWidth(cand) / 1000f * size <= maxW) {
                cur.setLength(0); cur.append(cand);
            } else {
                if (!cur.isEmpty()) out.add(cur.toString());
                cur.setLength(0); cur.append(w);
            }
        }
        if (!cur.isEmpty()) out.add(cur.toString());
        return out;
    }

    private static byte[] leerLogo() {
        try (var in = FormatoEstudioPdf.class.getResourceAsStream("/estudios/F-GC-003.docx")) {
            if (in == null) return null;
            try (var z = new ZipInputStream(in)) {
                ZipEntry e;
                while ((e = z.getNextEntry()) != null) {
                    if (e.getName().toLowerCase(Locale.ROOT).startsWith("word/media/")
                            && e.getName().toLowerCase(Locale.ROOT).endsWith(".jpeg")) {
                        return z.readAllBytes();
                    }
                }
            }
        } catch (IOException ignored) {}
        return null;
    }

    private static String str(Object o) { return o == null ? "" : o.toString().strip(); }
    private static long num(Object o) {
        String s = str(o).replaceAll("[^0-9]", "");
        return s.isEmpty() ? 0L : Long.parseLong(s);
    }
    private static String cop(long v) { return "$ " + NumberFormat.getIntegerInstance(ES).format(v); }
    private static String limpio(String s) {
        if (s == null) return "";
        return s.replace('\u2013', '-').replace('\u2014', '-').replace('\u2018', '\'').replace('\u2019', '\'')
                .replace('\u201c', '"').replace('\u201d', '"').replace('\u2022', '*').replace('\u00a0', ' ')
                .replace('\u2026', '.').replace('\r', ' ').replace('\t', ' ')
                .replaceAll("[^\\x20-\\x7E\\xA0-\\xFF]", "");
    }
}
