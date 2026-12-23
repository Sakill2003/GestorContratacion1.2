package co.gov.cnsc.gestor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Genera PDFs institucionales limpios usando Apache PDFBox 3 (sin depender de LibreOffice/Word).
 * Si en el flujo ya se cargó un PDF firmado, los controladores devuelven ese último PDF en lugar de regenerar.
 */
final class PdfFormato {
    private PdfFormato() {}

    static byte[] generar(String codigo, String titulo, String subtitulo, List<String[]> secciones) {
        try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            float margin = 48f;
            float width = PDRectangle.LETTER.getWidth() - 2 * margin;
            float pageHeight = PDRectangle.LETTER.getHeight();
            float minY = 54f;

            var page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);
            var cs = new PDPageContentStream(doc, page);
            float y = header(cs, bold, font, codigo, titulo, subtitulo, margin, width, pageHeight - 40f);

            for (String[] sec : secciones) {
                String label = limpio(sec.length > 0 ? sec[0] : "");
                String valor = limpio(sec.length > 1 ? sec[1] : "");
                if (valor.isBlank() && label.isBlank()) continue;

                if (!label.isBlank()) {
                    if (y < minY + 24f) {
                        cs.close();
                        page = new PDPage(PDRectangle.LETTER);
                        doc.addPage(page);
                        cs = new PDPageContentStream(doc, page);
                        y = pageHeight - 48f;
                    }
                    cs.beginText();
                    cs.setFont(bold, 9.5f);
                    cs.setNonStrokingColor(0.08f, 0.22f, 0.36f);
                    cs.newLineAtOffset(margin, y);
                    cs.showText(label);
                    cs.endText();
                    y -= 13f;
                }

                cs.setNonStrokingColor(0.1f, 0.1f, 0.1f);
                for (String parrafo : valor.split("\n")) {
                    for (String line : wrap(parrafo, font, 9f, width)) {
                        if (y < minY) {
                            cs.close();
                            page = new PDPage(PDRectangle.LETTER);
                            doc.addPage(page);
                            cs = new PDPageContentStream(doc, page);
                            y = pageHeight - 48f;
                        }
                        cs.beginText();
                        cs.setFont(font, 9f);
                        cs.setNonStrokingColor(0.1f, 0.1f, 0.1f);
                        cs.newLineAtOffset(margin, y);
                        cs.showText(line);
                        cs.endText();
                        y -= 12f;
                    }
                }
                y -= 6f;
            }
            cs.close();

            int total = doc.getNumberOfPages();
            for (int i = 0; i < total; i++) {
                try (var fcs = new PDPageContentStream(doc, doc.getPage(i), PDPageContentStream.AppendMode.APPEND, true, true)) {
                    fcs.beginText();
                    fcs.setFont(font, 8f);
                    fcs.setNonStrokingColor(0.4f, 0.4f, 0.4f);
                    fcs.newLineAtOffset(margin, 28f);
                    fcs.showText(limpio("CNSC · " + codigo + " · Página " + (i + 1) + " de " + total));
                    fcs.endText();
                }
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No fue posible generar el PDF.", e);
        }
    }

    private static float header(PDPageContentStream cs, PDType1Font bold, PDType1Font font,
            String codigo, String titulo, String subtitulo, float margin, float width, float top) throws IOException {
        cs.setNonStrokingColor(0.08f, 0.22f, 0.36f);
        cs.addRect(margin, top - 42f, width, 42f);
        cs.fill();

        cs.beginText();
        cs.setFont(bold, 11f);
        cs.setNonStrokingColor(1f, 1f, 1f);
        cs.newLineAtOffset(margin + 10f, top - 18f);
        cs.showText(limpio("CNSC  |  " + titulo));
        cs.endText();

        cs.beginText();
        cs.setFont(font, 8.5f);
        cs.newLineAtOffset(margin + 10f, top - 32f);
        cs.showText(limpio(codigo + (subtitulo == null || subtitulo.isBlank() ? "" : "  ·  " + subtitulo)));
        cs.endText();

        return top - 58f;
    }

    private static List<String> wrap(String text, PDType1Font font, float size, float maxWidth) throws IOException {
        var out = new ArrayList<String>();
        if (text == null || text.isEmpty()) { out.add(""); return out; }
        StringBuilder cur = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String candidate = cur.isEmpty() ? word : cur + " " + word;
            if (font.getStringWidth(candidate) / 1000f * size <= maxWidth) {
                cur.setLength(0);
                cur.append(candidate);
            } else {
                if (!cur.isEmpty()) out.add(cur.toString());
                cur.setLength(0);
                cur.append(word);
            }
        }
        if (!cur.isEmpty()) out.add(cur.toString());
        return out;
    }

    /** Normaliza caracteres fuera de WinAnsiEncoding para evitar errores en Helvetica estándar. */
    private static String limpio(String s) {
        if (s == null) return "";
        return s.replace('\u2013', '-').replace('\u2014', '-')
                .replace('\u2018', '\'').replace('\u2019', '\'')
                .replace('\u201c', '"').replace('\u201d', '"')
                .replace('\u2022', '*').replace('\u00a0', ' ')
                .replace('\u2026', '.').replace('\r', ' ').replace('\t', ' ')
                .replaceAll("[^\\x20-\\x7E\\xA1-\\xFF]", "");
    }
}
