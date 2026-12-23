package co.gov.cnsc.gestor;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Alertas de subordinación y redacción de las obligaciones específicas. La pantalla usa las mismas reglas. */
final class ReglasObligaciones {
    static final List<Map<String, String>> REGLAS = cargar();

    private ReglasObligaciones() {}

    @SuppressWarnings("unchecked")
    private static List<Map<String, String>> cargar() {
        try (var in = ReglasObligaciones.class.getResourceAsStream("/estudios/reglas-obligaciones.json")) {
            return new ObjectMapper().readValue(in, List.class);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<Map<String, String>> analizar(String obligacion) {
        String texto = Normalizer.normalize(obligacion, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
        if (texto.isEmpty()) return List.of();
        return REGLAS.stream().filter(r -> Pattern.compile(r.get("patron")).matcher(texto).find()).toList();
    }

    /** Números (desde 1) de las obligaciones que impiden enviar el estudio. */
    static List<Integer> bloqueadas(Object obligaciones) {
        var lineas = Objects.toString(obligaciones, "").lines().filter(l -> !l.isBlank()).toList();
        var r = new ArrayList<Integer>();
        for (int i = 0; i < lineas.size(); i++)
            if (analizar(lineas.get(i)).stream().anyMatch(x -> "BLOQUEA".equals(x.get("nivel")))) r.add(i + 1);
        return r;
    }
}
