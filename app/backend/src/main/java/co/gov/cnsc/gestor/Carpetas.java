package co.gov.cnsc.gestor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Copia en disco: documentos/vigencia/área/NOMBRE - ID/etapa. La base de datos sigue siendo la fuente. */
@Component
class Carpetas {
    static final String SIN_NOMBRE = "SIN ASIGNAR";
    private final Path raiz;

    Carpetas(@Value("${gestor.documentos:${GESTOR_DOCUMENTOS:documentos}}") String raiz) {
        this.raiz = Path.of(raiz).toAbsolutePath().normalize();
    }

    static String limpio(String s) {
        String v = s == null ? "" : s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").strip();
        if (v.length() > 60) v = v.substring(0, 60).strip();
        v = v.replaceAll("[. ]+$", "");
        return v.isEmpty() ? SIN_NOMBRE : v;
    }

    static final List<String> ETAPAS = List.of("01_Estudio_previo", "02_Solicitud_CDP", "03_Evaluacion_experiencia",
            "04_Memorando", "05_CDP_y_RP", "06_Soportes_Contratista");

    /** Crea la carpeta completa del contratista, con todas sus etapas, aunque aún no haya archivos. */
    void preparar(int vigencia, String area, String nombre, String idNecesidad) {
        try {
            for (String etapa : ETAPAS) {
                Path destino = carpeta(vigencia, area, nombre, idNecesidad).resolve(etapa).normalize();
                if (!destino.startsWith(raiz)) throw new IllegalArgumentException("Nombre de carpeta no válido.");
                Files.createDirectories(destino);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo crear la carpeta del contratista.", e);
        }
    }

    /** Archivos de la necesidad, como «etapa/archivo», juntando las carpetas que haya tenido con otros nombres. */
    Map<String, Path> listar(int vigencia, String area, String idNecesidad) {
        var r = new TreeMap<String, Path>();
        Path base = raiz.resolve(String.valueOf(vigencia)).resolve(limpio(area));
        if (!Files.isDirectory(base)) return r;
        try (var carpetas = Files.list(base)) {
            for (Path c : carpetas.filter(x -> x.getFileName().toString().endsWith(" - " + limpio(idNecesidad))).toList()) {
                try (var archivos = Files.walk(c)) {
                    archivos.filter(Files::isRegularFile)
                            .forEach(a -> r.put(c.relativize(a).toString().replace('\\', '/'), a));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer la carpeta de documentos.", e);
        }
        return r;
    }

    private Path carpeta(int vigencia, String area, String nombre, String idNecesidad) throws IOException {
        Path base = raiz.resolve(String.valueOf(vigencia)).resolve(limpio(area));
        String id = limpio(idNecesidad);
        Path carpeta = base.resolve(limpio(nombre).toUpperCase(java.util.Locale.ROOT) + " - " + id);
        Path provisional = base.resolve(SIN_NOMBRE + " - " + id);
        // Cuando ya se conoce el nombre, la carpeta provisional se renombra.
        if (!carpeta.equals(provisional) && Files.isDirectory(provisional) && !Files.exists(carpeta)) {
            Files.move(provisional, carpeta);
        }
        return carpeta;
    }

    Path guardar(int vigencia, String area, String nombre, String idNecesidad, String etapa, String archivo, byte[] contenido) {
        try {
            Path carpeta = carpeta(vigencia, area, nombre, idNecesidad);
            Path destino = carpeta.resolve(etapa).resolve(archivo).normalize();
            if (!destino.startsWith(raiz)) throw new IllegalArgumentException("Nombre de carpeta no válido.");
            Files.createDirectories(destino.getParent());
            Files.write(destino, contenido);
            return destino;
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo guardar en la carpeta de documentos.", e);
        }
    }
}
