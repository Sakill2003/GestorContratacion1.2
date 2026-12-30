package co.gov.cnsc.gestor;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Convierte documentos oficiales (.docx / .xlsx) a PDF 100% idéntico usando LibreOffice (soffice --headless).
 * Busca el binario en PATH y en las rutas estándar de macOS / Linux / Windows.
 */
final class ConvertidorPdf {
    private ConvertidorPdf() {}

    private static String buscarSoffice() {
        List<String> candidatos = List.of(
            "soffice",
            "libreoffice",
            "/Applications/LibreOffice.app/Contents/MacOS/soffice",
            "/opt/homebrew/bin/soffice",
            "/usr/bin/soffice",
            "/usr/bin/libreoffice",
            "C:\\Program Files\\LibreOffice\\program\\soffice.exe"
        );
        for (String c : candidatos) {
            if (c.contains("/") || c.contains("\\")) {
                if (Files.isExecutable(Path.of(c))) return c;
            } else {
                try {
                    var p = new ProcessBuilder("which", c).start();
                    if (p.waitFor(3, TimeUnit.SECONDS) && p.exitValue() == 0) return c;
                } catch (Exception ignored) {}
            }
        }
        return null;
    }

    /** Devuelve los bytes del PDF convertido, o null si LibreOffice no está disponible o falla. */
    static byte[] aPdf(byte[] contenido, String extension) {
        String soffice = buscarSoffice();
        if (soffice == null || contenido == null || contenido.length == 0) return null;
        Path tmp = null;
        try {
            tmp = Files.createTempDirectory("cnsc-pdf-");
            Path in = tmp.resolve("documento" + extension);
            Path out = tmp.resolve("documento.pdf");
            Files.write(in, contenido);
            var pb = new ProcessBuilder(
                soffice, "--headless", "--convert-to", "pdf", "--outdir", tmp.toString(), in.toString()
            );
            pb.redirectErrorStream(true);
            var proc = pb.start();
            proc.waitFor(90, TimeUnit.SECONDS);
            if (Files.exists(out)) return Files.readAllBytes(out);
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (tmp != null) {
                try (var stream = Files.walk(tmp)) {
                    stream.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                } catch (IOException ignored) {}
            }
        }
    }
}
