package co.gov.cnsc.gestor;

import java.io.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.*;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

/** Diligencia la plantilla Memorando.docx sin firmarlo ni radicarlo. */
final class FormatoMemorando {
    private FormatoMemorando() {}

    private static byte[] plantilla() throws IOException {
        try (var z = new ZipInputStream(Objects.requireNonNull(
                FormatoMemorando.class.getResourceAsStream("/estudios/formatos.zip")))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null;) {
                if (e.getName().equals("precontractual/Memorando.docx")) return z.readAllBytes();
            }
        }
        throw new IOException("No se encontró la plantilla del memorando.");
    }

    private static void poner(XWPFDocument doc, int parrafo, int run, String texto) {
        doc.getParagraphs().get(parrafo).getRuns().get(run).setText(texto, 0);
    }

    static byte[] generar(Map<String, Object> d, LocalDate hoy) {
        try (var doc = new XWPFDocument(new ByteArrayInputStream(plantilla()));
                var salida = new ByteArrayOutputStream()) {
            var p = doc.getParagraphs();
            if (p.size() < 17 || p.get(8).getRuns().size() != 17 || p.get(5).getRuns().size() != 6
                    || p.get(4).getRuns().size() != 4) {
                throw new IllegalStateException("Verifique la versión de la plantilla del memorando.");
            }
            String ordenador = d.get("ordenador").toString().strip();
            String nombrePila = ordenador.split("\\s+")[0].toLowerCase(Locale.ROOT);
            nombrePila = Character.toUpperCase(nombrePila.charAt(0)) + nombrePila.substring(1);
            long valor = Long.parseLong(d.get("valor").toString());

            poner(doc, 0, 1, String.valueOf(hoy.getDayOfMonth()));
            poner(doc, 0, 3, hoy.format(DateTimeFormatter.ofPattern("MMMM", Locale.forLanguageTag("es-CO"))));
            poner(doc, 0, 4, " de " + hoy.getYear());
            poner(doc, 3, 0, "[PENDIENTE DE RADICAR – " + hoy.getYear() + "RI0XXXXX]");
            poner(doc, 4, 3, "Doctor " + ordenador.toUpperCase(Locale.ROOT) + ", SECRETARIO GENERAL");
            poner(doc, 5, 3, d.get("de").toString());
            poner(doc, 5, 5, d.get("cargo").toString());
            poner(doc, 7, 2, nombrePila);
            poner(doc, 8, 1, d.get("nombre").toString());
            poner(doc, 8, 4, "o(a)");
            poner(doc, 8, 6, d.get("documento").toString());
            poner(doc, 8, 10, d.get("objeto").toString().replaceFirst("\\.$", ""));
            poner(doc, 8, 13, FormatoCdp.letras(valor).toUpperCase(Locale.ROOT).replaceFirst("\\s*PESOS MONEDA CORRIENTE.*$", ""));
            poner(doc, 8, 15, String.format(Locale.forLanguageTag("es-CO"), "%,d", valor));
            poner(doc, 12, 0, d.get("de").toString().toUpperCase(Locale.ROOT));
            poner(doc, 13, 0, d.get("cargo").toString());
            poner(doc, 15, 1, d.get("elaboro").toString());
            poner(doc, 16, 1, d.get("reviso").toString());
            doc.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo diligenciar el memorando.", e);
        }
    }
}
