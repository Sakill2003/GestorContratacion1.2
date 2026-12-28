package co.gov.cnsc.gestor;

import java.io.*;
import java.text.NumberFormat;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * Replica en PDF la estructura exacta de la hoja oficial F-GF-001 V11 (Solicitud de CDP) en Excel:
 * encabezado con logo CNSC, secciones numeradas grises (1..4), tabla de imputación de 9 columnas
 * (Funcionamiento / Inversión / Total), valor en letras, objetivo/proyecto/producto/convocatoria,
 * objeto, anexos, observaciones y bandas de firma apiladas a todo lo ancho.
 */
final class FormatoCdpPdf {
    private static final Locale ES = Locale.forLanguageTag("es-CO");
    private static final float M = 28f;
    private static final float W = PDRectangle.LETTER.getWidth() - 2 * M;
    private static final float H = PDRectangle.LETTER.getHeight();
    private static final float GRAY_R = 0.87f, GRAY_G = 0.88f, GRAY_B = 0.90f;

    private static final Map<String, String> USOS = Map.ofEntries(
            Map.entry("1.3.5", "1.3.5 Construcción"),
            Map.entry("1.3.6", "1.3.6 Alojamiento, comidas y bebidas"),
            Map.entry("1.3.7", "1.3.7 Financieros e inmobiliarios"),
            Map.entry("1.3.8", "1.3.8 Servicios Prestados a las Empresas y Servicios de Producción"),
            Map.entry("1.3.9", "1.3.9 Comunidad, sociales y personales"),
            Map.entry("1.3.10", "1.3.10 Viáticos"),
            Map.entry("2.3.1", "2.3.1 Construcción"),
            Map.entry("2.3.2", "2.3.2 Distribución y alojamiento"),
            Map.entry("2.3.3", "2.3.3 Financieros e inmobiliarios"),
            Map.entry("2.3.4", "2.3.4 Servicios Prestados a las Empresas y Servicios de Producción"),
            Map.entry("2.3.5", "2.3.5 Comunidad, sociales y personales"),
            Map.entry("2.3.6", "2.3.6 Viáticos")
    );

    private FormatoCdpPdf() {}

    static byte[] generar(Map<String, Object> d, String dependencia, String numero, int y, String estado,
            Map<String, Object> centros) {
        try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            var page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);

            try (var cs = new PDPageContentStream(doc, page)) {
                float cur = H - 24f;

                // ===== ENCABEZADO OFICIAL (igual al Excel) =====
                float hh = 54f;
                rect(cs, M, cur - hh, W, hh, 1.0f);
                lineV(cs, M + 108f, cur - hh, cur);
                lineV(cs, M + W - 110f, cur - hh, cur);
                lineH(cs, M + 108f, M + W - 110f, cur - 22f);
                for (int i = 1; i <= 3; i++) lineH(cs, M + W - 110f, M + W, cur - hh * i / 4f);

                byte[] logoBytes = leerLogo();
                if (logoBytes != null) {
                    var img = PDImageXObject.createFromByteArray(doc, logoBytes, "cnsc-logo");
                    cs.drawImage(img, M + 6f, cur - hh + 8f, 96f, 38f);
                } else {
                    text(cs, bold, 12f, M + 32f, cur - 31f, "CNSC");
                }
                textCenter(cs, bold, 8.5f, M + 108f, W - 218f, cur - 14f, "FORMATO");
                textCenter(cs, bold, 11f, M + 108f, W - 218f, cur - 42f, "SOLICITUD DE CDP");

                text(cs, bold, 7f, M + W - 104f, cur - 10f, "Código: F-GF-001");
                text(cs, reg, 7f, M + W - 104f, cur - 23.5f, "Versión: 11");
                text(cs, reg, 7f, M + W - 104f, cur - 37f, "Fecha: 05/05/2025");
                text(cs, reg, 7f, M + W - 104f, cur - 50.5f, "Página 1 de 1");
                cur -= hh;

                // ===== 1. Datos del Solicitante =====
                cur = grayBar(cs, bold, cur, "1. Datos del Solicitante");
                cur = twoColHeader(cs, bold, cur, 0.62f, "Despacho / Dependencia Solicitante", "Fecha de Solicitud (DD/MM/AAAA)");
                cur = twoColVal(cs, reg, cur, 0.62f, limpio(dependencia), fechaLat(str(d.get("fecha"))));

                // ===== 2. Imputación del Gasto (9 columnas exactas del Excel) =====
                cur = grayBar(cs, bold, cur, "2. Imputación del Gasto");
                float[] cw = {0.11f, 0.13f, 0.13f, 0.17f, 0.06f, 0.11f, 0.06f, 0.11f, 0.12f};
                String[] ch = {"Tipo de Gasto", "Concepto de Gasto", "Detalle de Gasto", "Uso", "Recurso",
                        "Vigencia Corriente", "Recurso", "Vigencia Futura", "Total"};
                float hH = 22f;
                rect(cs, M, cur - hH, W, hH, 0.6f);
                float x = M;
                for (int i = 0; i < cw.length; i++) {
                    float w = W * cw[i];
                    if (i > 0) lineV(cs, x, cur - hH, cur);
                    textCenterWrap(cs, bold, 6.2f, x, w, cur - 8.5f, ch[i]);
                    x += w;
                }
                cur -= hH;

                boolean esInv = "INVERSION".equalsIgnoreCase(str(d.get("gasto")));
                long vaTotal = 0, vfTotal = 0;
                String usoTxt = "", recTxt = "", proyecto = "", producto = "", convocatoria = "";
                var obsLineas = new ArrayList<String>();
                if (d.get("distribucion") instanceof List<?> fs) {
                    for (Object o : fs) {
                        if (!(o instanceof Map<?, ?> row)) continue;
                        long va = num(row.get("valor")), vf = num(row.get("futura"));
                        vaTotal += va; vfTotal += vf;
                        String u = str(row.get("uso"));
                        if (usoTxt.isBlank()) usoTxt = USOS.getOrDefault(u, u);
                        if (recTxt.isBlank()) recTxt = str(row.get("recurso"));
                        if (proyecto.isBlank()) proyecto = str(row.get("proyecto"));
                        if (producto.isBlank()) producto = str(row.get("producto"));
                        if (convocatoria.isBlank()) convocatoria = str(row.get("convocatoria"));
                        String cc = str(row.get("centroCostos"));
                        obsLineas.add(str(row.get("rubro")) + " · Recurso " + str(row.get("recurso"))
                                + " · Corriente: " + cop(va)
                                + (vf > 0 ? " · Futura: " + cop(vf) : "")
                                + " · Centro de costos " + cc
                                + (centros != null && centros.get(cc) instanceof Map<?, ?> info
                                        ? " (" + str(info.get("nombre")) + ")" : ""));
                    }
                }
                long grandTotal = vaTotal + vfTotal;

                // Fila Funcionamiento
                cur = impRow(cs, reg, cur, 28f, cw,
                        new String[]{"Funcionamiento",
                                esInv ? "" : "2. Adquisición de Bienes y Servicios",
                                esInv ? "" : "2.2 Adquisición de Servicios",
                                esInv ? "" : usoTxt,
                                esInv ? "" : recTxt,
                                esInv ? "" : money(vaTotal),
                                "",
                                esInv ? "" : (vfTotal > 0 ? money(vfTotal) : ""),
                                esInv ? money(0) : money(grandTotal)});
                // Fila Inversión
                cur = impRow(cs, reg, cur, 34f, cw,
                        new String[]{"Inversión",
                                esInv ? "1. Adquisición de Bienes y Servicios" : "",
                                esInv ? "1.3 Adquisición de Servicios" : "",
                                esInv ? usoTxt : "",
                                esInv ? recTxt : "",
                                esInv ? money(vaTotal) : "",
                                "",
                                esInv ? (vfTotal > 0 ? money(vfTotal) : "") : "",
                                esInv ? money(grandTotal) : money(0)});
                // Fila Total
                cur = impRow(cs, bold, cur, 16f, cw,
                        new String[]{"Total", "", "", "", "", money(vaTotal), "", money(vfTotal), money(grandTotal)});

                // Fila 15 (espaciador en blanco)
                cur = spacerRow(cs, cur, 7f);

                // Valor en Letras (Filas 16-17)
                String letras = "Valor en Letras de la Solicitud: " + FormatoCdp.letras(grandTotal);
                cur = simpleWrappedBox(cs, bold, 6.8f, cur, letras, 18f);

                // Fila 18 (espaciador en blanco)
                cur = spacerRow(cs, cur, 9f);

                // Objetivo / Proyecto / Producto / Convocatoria (Filas 19-22)
                cur = labelValRow(cs, reg, bold, cur, 0.22f, "Objetivo Estratégico", str(d.get("objetivo")), 22f, false);
                cur = labelValRow(cs, reg, bold, cur, 0.22f, "Proyecto de Inversión (Si Aplica)", proyecto, 20f, false);
                cur = labelValRow(cs, reg, bold, cur, 0.22f, "Productos Proyectos de Inversión (Si Aplica)", producto, 22f, false);
                cur = labelValRow(cs, reg, bold, cur, 0.22f, "Convocatoria, Proceso Misional o Despacho (Si Aplica)", convocatoria, 22f, true);

                // Fila 23 (espaciador en blanco)
                cur = spacerRow(cs, cur, 7f);

                // ===== 3. Objeto del Gasto (Filas 24-26) =====
                cur = grayBar(cs, bold, cur, "3. Objeto del Gasto");
                cur = simpleWrappedBox(cs, reg, 7.2f, cur, str(d.get("objeto")), 32f);
                cur = labelValRow(cs, reg, bold, cur, 0.22f, "Documentos Anexos",
                        str(d.get("anexos")).isBlank() ? "Estudio previo aprobado" : str(d.get("anexos")), 18f, false);

                // Fila 27 (espaciador en blanco)
                cur = spacerRow(cs, cur, 7f);

                // ===== 4. Observaciones (Filas 28-31) =====
                cur = grayBar(cs, bold, cur, "4. Observaciones");
                StringBuilder obs = new StringBuilder();
                if (!str(d.get("notasFormato")).isBlank()) {
                    obs.append(str(d.get("notasFormato")).replaceAll("(\\d)\\s*(Contrato)", "$1 · $2"));
                } else {
                    obs.append("Solicitud para firma · Vigencia ").append(y).append(" · Contrato ").append(numero).append('\n');
                    for (String ol : obsLineas) obs.append(ol).append('\n');
                    if (!str(d.get("observaciones")).isBlank()) obs.append(str(d.get("observaciones")).replaceAll("(\\d)\\s*(Contrato)", "$1 · $2"));
                }
                cur = simpleWrappedBox(cs, reg, 6.5f, cur, obs.toString().strip(), 46f);

                // Fila 32 (espaciador en blanco)
                cur = spacerRow(cs, cur, 7f);

                // ===== BANDAS DE FIRMA EXACTAS AL F-GF-001 V11 =====
                cur = firmaBand(cs, reg, bold, cur, 60f, "Solicitante",
                        str(d.get("solicitante")), str(d.get("cargo")), dependClean(dependencia));
                cur = firmaBand(cs, reg, bold, cur, 46f, "VoBo Profesional Especializado_Contratación",
                        str(d.get("profesional")), "", "");
                // Última fila dividida en 2 columnas lado a lado (exacta al PDF oficial)
                float leftW = W * 0.29f;
                float rightW = W - leftW;
                float hdrH = 22f;
                float bodyH = 70f;
                rect(cs, M, cur - hdrH, leftW, hdrH, 0.7f);
                rect(cs, M + leftW, cur - hdrH, rightW, hdrH, 0.7f);
                textCenter(cs, bold, 6.1f, M, leftW, cur - 9f, "Viabilidad Técnica OAP Proyecto de Inversión o");
                textCenter(cs, bold, 6.1f, M, leftW, cur - 17f, "Visto Bueno DAC Funcionamiento");
                textCenter(cs, bold, 6.5f, M + leftW, rightW, cur - 13f, "Punto de Control_Ordenador del gasto");
                cur -= hdrH;
                rect(cs, M, cur - bodyH, leftW, bodyH, 0.7f);
                rect(cs, M + leftW, cur - bodyH, rightW, bodyH, 0.7f);
                float ly = cur - 12f;
                text(cs, reg, 6.4f, M + 4f, ly, "Firma:");
                ly -= 14f;
                text(cs, reg, 6.4f, M + 4f, ly, "Nombre:");
                ly -= 10f;
                text(cs, reg, 6.3f, M + 4f, ly, esInv ? "Cargo: Jefe de la Oficina Asesora de Planeación" : "Cargo: Director de Apoyo Corporativo");
                ly -= 10f;
                text(cs, reg, 6.3f, M + 4f, ly, esInv ? "Dependencia: OAP · Inversión" : "Dependencia: DAC · Funcionamiento");
                ly -= 10f;
                text(cs, reg, 6.3f, M + 4f, ly, limpio("N.º de viabilidad: " + str(d.get("viabilidad"))));

                float ry = cur - 12f;
                text(cs, reg, 6.4f, M + leftW + 4f, ry, "Firma:");
                ry -= 14f;
                text(cs, reg, 6.4f, M + leftW + 4f, ry, limpio("Nombre: " + str(d.get("ordenador"))));
                ry -= 14f;
                text(cs, reg, 6.4f, M + leftW + 4f, ry, "Cargo: Ordenador del gasto");
                ry -= 14f;
                text(cs, reg, 6.4f, M + leftW + 4f, ry, "Despacho / Dependencia:");
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No fue posible generar el PDF oficial F-GF-001.", e);
        }
    }

    private static float spacerRow(PDPageContentStream cs, float top, float h) throws IOException {
        rect(cs, M, top - h, W, h, 0.6f);
        return top - h;
    }

    private static float grayBar(PDPageContentStream cs, PDType1Font bold, float top, String title) throws IOException {
        float h = 14f;
        cs.setNonStrokingColor(GRAY_R, GRAY_G, GRAY_B);
        cs.addRect(M, top - h, W, h);
        cs.fill();
        rect(cs, M, top - h, W, h, 0.7f);
        textCenter(cs, bold, 7.5f, M, W, top - 10f, limpio(title));
        return top - h;
    }

    private static float twoColHeader(PDPageContentStream cs, PDType1Font bold, float top, float ratio, String l, String r) throws IOException {
        float h = 14f;
        rect(cs, M, top - h, W, h, 0.6f);
        lineV(cs, M + W * ratio, top - h, top);
        textCenter(cs, bold, 6.8f, M, W * ratio, top - 10f, limpio(l));
        textCenter(cs, bold, 6.8f, M + W * ratio, W * (1 - ratio), top - 10f, limpio(r));
        return top - h;
    }

    private static float twoColVal(PDPageContentStream cs, PDType1Font reg, float top, float ratio, String l, String r) throws IOException {
        float h = 15f;
        rect(cs, M, top - h, W, h, 0.6f);
        lineV(cs, M + W * ratio, top - h, top);
        textCenter(cs, reg, 7.2f, M, W * ratio, top - 10.5f, limpio(l));
        textCenter(cs, reg, 7.2f, M + W * ratio, W * (1 - ratio), top - 10.5f, limpio(r));
        return top - h;
    }

    private static float impRow(PDPageContentStream cs, PDType1Font f, float top, float h, float[] cw, String[] vals) throws IOException {
        rect(cs, M, top - h, W, h, 0.5f);
        float x = M;
        for (int i = 0; i < cw.length; i++) {
            float w = W * cw[i];
            if (i > 0) lineV(cs, x, top - h, top);
            String raw = vals[i] == null ? "" : vals[i];
            if ((i >= 5 && i != 6) && raw.startsWith("$|")) {
                String numPart = raw.substring(2);
                float midY = top - h / 2f - 2f;
                text(cs, f, 6.1f, x + 3f, midY, "$");
                textRight(cs, f, 6.1f, x + w - 3f, midY, numPart);
            } else {
                var lines = wrap(limpio(raw), f, 6.1f, w - 5f);
                float ly = top - (h - lines.size() * 7.5f) / 2f - 5.5f;
                for (String ln : lines) {
                    if (i >= 5 && i != 6) textRight(cs, f, 6.1f, x + w - 3f, ly, ln);
                    else text(cs, f, 6.1f, x + 2.5f, ly, ln);
                    ly -= 7.5f;
                }
            }
            x += w;
        }
        return top - h;
    }

    private static float labelValRow(PDPageContentStream cs, PDType1Font reg, PDType1Font bold, float top,
            float ratio, String label, String val, float minH, boolean centerVal) throws IOException {
        var ll = wrap(limpio(label), bold, 6.5f, W * ratio - 6f);
        var vl = wrap(limpio(val), reg, 6.8f, W * (1 - ratio) - 8f);
        float h = Math.max(minH, Math.max(ll.size(), vl.size()) * 8.8f + 7f);
        rect(cs, M, top - h, W, h, 0.5f);
        lineV(cs, M + W * ratio, top - h, top);
        float ly = top - 10f;
        for (String s : ll) { text(cs, bold, 6.5f, M + 3f, ly, s); ly -= 8.5f; }
        float vy = centerVal ? (top - h / 2f - 2.2f) : (top - 10f);
        for (String s : vl) {
            if (centerVal) textCenter(cs, reg, 6.8f, M + W * ratio, W * (1 - ratio), vy, s);
            else text(cs, reg, 6.8f, M + W * ratio + 4f, vy, s);
            vy -= 8.8f;
        }
        return top - h;
    }

    private static float simpleWrappedBox(PDPageContentStream cs, PDType1Font f, float sz, float top,
            String val, float minH) throws IOException {
        var lines = wrap(limpio(val), f, sz, W - 8f);
        float h = Math.max(minH, lines.size() * (sz + 2.4f) + 8f);
        rect(cs, M, top - h, W, h, 0.5f);
        float ly = top - sz - 3f;
        for (String l : lines) { text(cs, f, sz, M + 4f, ly, l); ly -= (sz + 2.4f); }
        return top - h;
    }

    private static float firmaBand(PDPageContentStream cs, PDType1Font reg, PDType1Font bold, float top,
            float h, String titulo, String nombre, String cargo, String dep) throws IOException {
        rect(cs, M, top - h, W, h, 0.6f);
        lineH(cs, M, M + W, top - 12f);
        textCenter(cs, bold, 6.8f, M, W, top - 8.5f, limpio(titulo));
        float y = top - 23f;
        text(cs, reg, 6.5f, M + 4f, y, "Firma:");
        y -= 10f;
        text(cs, reg, 6.5f, M + 4f, y, limpio("Nombre: " + nombre));
        if (!cargo.isBlank()) { y -= 9f; text(cs, reg, 6.5f, M + 4f, y, limpio("Cargo: " + cargo)); }
        if (!dep.isBlank()) { y -= 9f; text(cs, reg, 6.5f, M + 4f, y, limpio("Despacho / Dependencia: " + dep)); }
        return top - h;
    }

    private static byte[] leerLogo() {
        try (var in = FormatoCdpPdf.class.getResourceAsStream("/cdp/F-GF-001.xlsx")) {
            if (in == null) return null;
            try (var zip = new ZipInputStream(in)) {
                ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    if (e.getName().endsWith("media/image1.jpeg") || e.getName().endsWith("media/image1.png")) {
                        return zip.readAllBytes();
                    }
                }
            }
        } catch (IOException ignored) {}
        return null;
    }

    private static List<String> wrap(String text, PDType1Font font, float size, float maxW) throws IOException {
        var out = new ArrayList<String>();
        for (String p : text.split("\n")) {
            if (p.isBlank()) continue;
            var cur = new StringBuilder();
            for (String w : p.split("\\s+")) {
                String cand = cur.isEmpty() ? w : cur + " " + w;
                if (font.getStringWidth(cand) / 1000f * size <= maxW) { cur.setLength(0); cur.append(cand); }
                else { if (!cur.isEmpty()) out.add(cur.toString()); cur.setLength(0); cur.append(w); }
            }
            if (!cur.isEmpty()) out.add(cur.toString());
        }
        return out.isEmpty() ? List.of("") : out;
    }

    private static void rect(PDPageContentStream cs, float x, float y, float w, float h, float lw) throws IOException {
        cs.setStrokingColor(0.2f, 0.2f, 0.2f); cs.setLineWidth(lw); cs.addRect(x, y, w, h); cs.stroke();
    }
    private static void lineH(PDPageContentStream cs, float x1, float x2, float y) throws IOException {
        cs.setStrokingColor(0.2f, 0.2f, 0.2f); cs.setLineWidth(0.5f); cs.moveTo(x1, y); cs.lineTo(x2, y); cs.stroke();
    }
    private static void lineV(PDPageContentStream cs, float x, float y1, float y2) throws IOException {
        cs.setStrokingColor(0.2f, 0.2f, 0.2f); cs.setLineWidth(0.5f); cs.moveTo(x, y1); cs.lineTo(x, y2); cs.stroke();
    }
    private static void text(PDPageContentStream cs, PDType1Font f, float sz, float x, float y, String t) throws IOException {
        cs.beginText(); cs.setFont(f, sz); cs.setNonStrokingColor(0.08f, 0.08f, 0.08f);
        cs.newLineAtOffset(x, y); cs.showText(t == null ? "" : t); cs.endText();
    }
    private static void textCenter(PDPageContentStream cs, PDType1Font f, float sz, float x, float w, float y, String t) throws IOException {
        float tw = f.getStringWidth(t) / 1000f * sz;
        text(cs, f, sz, x + Math.max(2f, (w - tw) / 2f), y, t);
    }
    private static void textCenterWrap(PDPageContentStream cs, PDType1Font f, float sz, float x, float w, float y, String t) throws IOException {
        var ls = wrap(limpio(t), f, sz, w - 4f);
        float ly = y;
        for (String s : ls) { textCenter(cs, f, sz, x, w, ly, s); ly -= sz + 1.5f; }
    }
    private static void textRight(PDPageContentStream cs, PDType1Font f, float sz, float rightX, float y, String t) throws IOException {
        float tw = f.getStringWidth(t) / 1000f * sz;
        text(cs, f, sz, rightX - tw, y, t);
    }
    private static String fechaLat(String iso) {
        if (iso.matches("\\d{4}-\\d{2}-\\d{2}")) {
            String[] p = iso.split("-");
            return p[2] + "/" + p[1] + "/" + p[0];
        }
        return iso;
    }
    private static String dependClean(String s) { return s == null ? "" : s.strip(); }
    private static String str(Object o) { return o == null ? "" : o.toString().strip(); }
    private static long num(Object o) {
        String s = str(o).replaceAll("[^0-9]", "");
        return s.isEmpty() ? 0 : Long.parseLong(s);
    }
    private static String cop(long v) { return "$ " + NumberFormat.getIntegerInstance(ES).format(v) + ",00"; }
    private static String money(long v) { return v == 0 ? "$|-" : "$|" + NumberFormat.getIntegerInstance(ES).format(v) + ",00"; }
    private static String limpio(String s) {
        if (s == null) return "";
        return s.replace('\u2013', '-').replace('\u2014', '-').replace('\u2018', '\'').replace('\u2019', '\'')
                .replace('\u201c', '"').replace('\u201d', '"').replace('\u2022', '*').replace('\u00a0', ' ')
                .replace('\u2026', '.').replace('\r', ' ').replace('\t', ' ')
                .replaceAll("[^\\x20-\\x7E\\xA1-\\xFF]", "");
    }
}
