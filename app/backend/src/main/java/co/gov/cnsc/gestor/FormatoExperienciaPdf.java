package co.gov.cnsc.gestor;

import java.io.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * Replica en PDF el formato oficial F-GC-007 V6 (Evaluación de Experiencia e Idoneidad)
 * con logo real de la CNSC, encabezado oficial, datos del candidato, formación, tabla de
 * experiencias con bordes, totales calculados y firmas (Elaboró / Revisó / Responsable de área).
 */
final class FormatoExperienciaPdf {
    private static final float M = 28f;
    private static final float W = PDRectangle.LETTER.getWidth() - 2 * M;
    private static final float H = PDRectangle.LETTER.getHeight();
    private static final float GRAY_R = 0.87f, GRAY_G = 0.88f, GRAY_B = 0.90f;
    private static final Map<String, String> TIPOS = Map.of(
            "P", "Profesional",
            "PR", "Profesional rel.",
            "R", "Relacionada",
            "L", "Laboral"
    );

    private FormatoExperienciaPdf() {}

    static byte[] generar(Map<String, Object> d, String idNec, int y) {
        try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            var page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);

            try (var cs = new PDPageContentStream(doc, page)) {
                float cur = H - 24f;

                // Encabezado oficial
                float hh = 54f;
                rect(cs, M, cur - hh, W, hh, 1.0f);
                lineV(cs, M + 108f, cur - hh, cur);
                lineV(cs, M + W - 110f, cur - hh, cur);
                lineH(cs, M + 108f, M + W - 110f, cur - 22f);
                for (int i = 1; i <= 3; i++) lineH(cs, M + W - 110f, M + W, cur - hh * i / 4f);

                byte[] logo = leerLogo();
                if (logo != null) {
                    var img = PDImageXObject.createFromByteArray(doc, logo, "cnsc-logo");
                    cs.drawImage(img, M + 6f, cur - hh + 8f, 96f, 38f);
                } else {
                    text(cs, bold, 12f, M + 32f, cur - 31f, "CNSC");
                }
                textCenter(cs, bold, 8.5f, M + 108f, W - 218f, cur - 14f, "FORMATO");
                textCenter(cs, bold, 9.8f, M + 108f, W - 218f, cur - 36f, "EVALUACIÓN DE EXPERIENCIA");
                textCenter(cs, bold, 8.5f, M + 108f, W - 218f, cur - 48f, "E IDONEIDAD");

                text(cs, bold, 7f, M + W - 104f, cur - 10f, "Código: F-GC-007");
                text(cs, reg, 7f, M + W - 104f, cur - 23.5f, "Versión: 6");
                text(cs, reg, 7f, M + W - 104f, cur - 37f, "Vigencia: " + y);
                text(cs, reg, 7f, M + W - 104f, cur - 50.5f, "Página 1 de 1");
                cur -= hh;

                cur = spacer(cs, cur, 6f);

                // 1. Datos generales y requisito
                cur = grayBar(cs, bold, cur, "1. Datos del candidato y requisito del contrato");
                cur = twoCol(cs, reg, bold, cur, 0.62f, "Dependencia solicitante", str(d.get("dependencia")),
                        "ID necesidad", idNec, 24f);
                cur = twoCol(cs, reg, bold, cur, 0.62f, "Nombre completo del candidato", str(d.get("nombre")),
                        "Cédula de ciudadanía", str(d.get("documento")), 24f);
                cur = twoCol(cs, reg, bold, cur, 0.55f, "Nivel de educación o formación", str(d.get("formacion")),
                        "Perfil requerido", str(d.get("perfil")), 24f);
                cur = twoCol(cs, reg, bold, cur, 0.68f, "Título obtenido", str(d.get("titulo")),
                        "Fecha de grado", str(d.get("fechaGrado")), 24f);
                cur = box(cs, reg, bold, cur, "Objeto del contrato", str(d.get("objeto")), 30f);
                cur = box(cs, reg, bold, cur, "Experiencia requerida según tabla de honorarios / estudio previo",
                        str(d.get("experienciaRequerida")), 24f);

                cur = spacer(cs, cur, 6f);

                // 2. Tabla de experiencias acreditadas
                cur = grayBar(cs, bold, cur, "2. Relación de experiencia laboral / profesional acreditada");
                float[] cw = {0.22f, 0.32f, 0.13f, 0.10f, 0.10f, 0.13f};
                String[] ch = {"Entidad o empresa", "Objeto, cargo o funciones", "Tipo", "Inicio", "Fin", "Tiempo"};
                float hH = 18f;
                rect(cs, M, cur - hH, W, hH, 0.6f);
                float x = M;
                for (int i = 0; i < cw.length; i++) {
                    float w = W * cw[i];
                    if (i > 0) lineV(cs, x, cur - hH, cur);
                    textCenter(cs, bold, 6.5f, x, w, cur - 11.5f, ch[i]);
                    x += w;
                }
                cur -= hH;

                if (d.get("experiencias") instanceof List<?> exps && !exps.isEmpty()) {
                    for (Object o : exps) {
                        if (!(o instanceof Map<?, ?> row)) continue;
                        if (cur < 170f) break;
                        String tipo = TIPOS.getOrDefault(str(row.get("tipo")), str(row.get("tipo")));
                        String[] vals = {
                            str(row.get("entidad")),
                            str(row.get("cargo")),
                            tipo,
                            fechaLat(str(row.get("inicio"))),
                            fechaLat(str(row.get("fin"))),
                            str(row.get("tiempo"))
                        };
                        int maxLines = 1;
                        for (int i = 0; i < cw.length; i++) {
                            maxLines = Math.max(maxLines, wrap(limpio(vals[i]), reg, 6.3f, W * cw[i] - 5f).size());
                        }
                        float rh = Math.max(20f, maxLines * 8.2f + 6f);
                        rect(cs, M, cur - rh, W, rh, 0.5f);
                        x = M;
                        for (int i = 0; i < cw.length; i++) {
                            float w = W * cw[i];
                            if (i > 0) lineV(cs, x, cur - rh, cur);
                            var ls = wrap(limpio(vals[i]), reg, 6.3f, w - 5f);
                            float ly = cur - 9.5f;
                            for (String s : ls) {
                                if (i >= 2) textCenter(cs, reg, 6.3f, x, w, ly, s);
                                else text(cs, reg, 6.3f, x + 2.5f, ly, s);
                                ly -= 8.2f;
                            }
                            x += w;
                        }
                        cur -= rh;
                    }
                } else {
                    cur = box(cs, reg, bold, cur, "", "Sin experiencias registradas.", 20f);
                }

                cur = spacer(cs, cur, 6f);

                // 3. Resumen de tiempos calculados
                cur = grayBar(cs, bold, cur, "3. Resumen del tiempo de experiencia (sin duplicar períodos simultáneos)");
                cur = threeCol(cs, reg, bold, cur, "EXPERIENCIA TOTAL", str(d.get("total")),
                        "RELACIONADA / PROF. RELACIONADA", str(d.get("relacionada")),
                        "LABORAL / PROFESIONAL", str(d.get("general")), 26f);

                if (d.get("avisos") instanceof List<?> avs && !avs.isEmpty()) {
                    var sb = new StringBuilder();
                    for (Object a : avs) sb.append("• ").append(str(a)).append('\n');
                    cur = box(cs, reg, bold, cur, "Observaciones del cálculo", sb.toString().strip(), 22f);
                }

                cur = spacer(cs, cur, 8f);

                // 4. Firmas
                cur = grayBar(cs, bold, cur, "4. Elaboración, revisión y aprobación");
                float fw = W / 3f;
                float fh = 72f;
                rect(cs, M, cur - fh, W, fh, 0.7f);
                lineV(cs, M + fw, cur - fh, cur);
                lineV(cs, M + 2 * fw, cur - fh, cur);
                String[] roles = {"Elaboró", "Revisó", "Responsable de área que firma"};
                String[] nombres = {str(d.get("elaboro")), str(d.get("reviso")), str(d.get("jefe"))};
                for (int i = 0; i < 3; i++) {
                    float bx = M + i * fw;
                    lineH(cs, bx + 10f, bx + fw - 10f, cur - 42f);
                    textCenter(cs, bold, 6.8f, bx, fw, cur - 52f, roles[i]);
                    textCenter(cs, reg, 6.5f, bx, fw, cur - 63f, limpio(nombres[i]));
                }
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No fue posible generar el PDF oficial F-GC-007.", e);
        }
    }

    private static float spacer(PDPageContentStream cs, float top, float h) throws IOException {
        rect(cs, M, top - h, W, h, 0.5f);
        return top - h;
    }

    private static float grayBar(PDPageContentStream cs, PDType1Font bold, float top, String title) throws IOException {
        float h = 14f;
        cs.setNonStrokingColor(GRAY_R, GRAY_G, GRAY_B);
        cs.addRect(M, top - h, W, h);
        cs.fill();
        rect(cs, M, top - h, W, h, 0.7f);
        textCenter(cs, bold, 7.2f, M, W, top - 10f, limpio(title));
        return top - h;
    }

    private static float twoCol(PDPageContentStream cs, PDType1Font reg, PDType1Font bold, float top, float r,
            String l1, String v1, String l2, String v2, float h) throws IOException {
        rect(cs, M, top - h, W, h, 0.5f);
        lineV(cs, M + W * r, top - h, top);
        text(cs, bold, 6.0f, M + 3f, top - 8.5f, limpio(l1));
        text(cs, reg, 7.2f, M + 3f, top - 18.5f, limpio(v1));
        text(cs, bold, 6.0f, M + W * r + 3f, top - 8.5f, limpio(l2));
        text(cs, reg, 7.2f, M + W * r + 3f, top - 18.5f, limpio(v2));
        return top - h;
    }

    private static float threeCol(PDPageContentStream cs, PDType1Font reg, PDType1Font bold, float top,
            String l1, String v1, String l2, String v2, String l3, String v3, float h) throws IOException {
        float cw = W / 3f;
        rect(cs, M, top - h, W, h, 0.6f);
        lineV(cs, M + cw, top - h, top);
        lineV(cs, M + 2 * cw, top - h, top);
        String[] ls = {l1, l2, l3};
        String[] vs = {v1, v2, v3};
        for (int i = 0; i < 3; i++) {
            float bx = M + i * cw;
            textCenter(cs, bold, 5.8f, bx, cw, top - 8.5f, limpio(ls[i]));
            textCenter(cs, bold, 7.2f, bx, cw, top - 19f, limpio(vs[i]));
        }
        return top - h;
    }

    private static float box(PDPageContentStream cs, PDType1Font reg, PDType1Font bold, float top,
            String label, String val, float minH) throws IOException {
        var ls = wrap(limpio(val), reg, 6.8f, W - 8f);
        float h = Math.max(minH, (label.isBlank() ? 6f : 14f) + ls.size() * 8.8f + 4f);
        rect(cs, M, top - h, W, h, 0.5f);
        float ly = top - 9f;
        if (!label.isBlank()) {
            text(cs, bold, 6.0f, M + 3f, ly, limpio(label));
            ly -= 10f;
        }
        for (String s : ls) { text(cs, reg, 6.8f, M + 4f, ly, s); ly -= 8.8f; }
        return top - h;
    }

    private static byte[] leerLogo() {
        try (var in = FormatoExperienciaPdf.class.getResourceAsStream("/cdp/F-GF-001.xlsx")) {
            if (in == null) return null;
            try (var zip = new ZipInputStream(in)) {
                ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    if (e.getName().endsWith("media/image1.jpeg") || e.getName().endsWith("media/image1.png"))
                        return zip.readAllBytes();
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
    private static String fechaLat(String iso) {
        if (iso.matches("\\d{4}-\\d{2}-\\d{2}")) {
            String[] p = iso.split("-");
            return p[2] + "/" + p[1] + "/" + p[0];
        }
        return iso;
    }
    private static String str(Object o) { return o == null ? "" : o.toString().strip(); }
    private static String limpio(String s) {
        if (s == null) return "";
        return s.replace('\u2013', '-').replace('\u2014', '-').replace('\u2018', '\'').replace('\u2019', '\'')
                .replace('\u201c', '"').replace('\u201d', '"').replace('\u2022', '*').replace('\u00a0', ' ')
                .replace('\u2026', '.').replace('\r', ' ').replace('\t', ' ')
                .replaceAll("[^\\x20-\\x7E\\xA1-\\xFF]", "");
    }
}
