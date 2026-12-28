package co.gov.cnsc.gestor;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.bind.annotation.*;

/**
 * Consulta rápida del catálogo SNIES (snies/programas.tsv.gz) por código, programa, institución o NBC.
 * Usado por Estudios previos y el portal del contratista para autocompletar formación y NBC.
 */
@RestController
@RequestMapping("/api/snies")
class SniesApi {
    private record Programa(String codigo, String nombre, String institucion, String nivel, String nbc, String busca) {}

    private final List<Programa> catalogo;

    SniesApi() {
        var lista = new ArrayList<Programa>(20000);
        try (var in = new GZIPInputStream(new ClassPathResource("snies/programas.tsv.gz").getInputStream());
             var br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\t", 5);
                if (p.length < 5) continue;
                String busca = norm(p[0] + " " + p[1] + " " + p[2] + " " + p[3] + " " + p[4]);
                lista.add(new Programa(p[0].strip(), p[1].strip(), p[2].strip(), p[3].strip(), p[4].strip(), busca));
            }
        } catch (IOException e) {
            // Si falta el catálogo, se devuelve lista vacía sin bloquear el arranque.
        }
        this.catalogo = lista;
    }

    @GetMapping
    List<Map<String, String>> buscar(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "") String nivel,
            @RequestParam(defaultValue = "50") int limit) {
        String n = norm(q);
        if (n.length() < 2) return List.of();
        String[] tokens = n.split("\\s+");
        String niv = norm(nivel);
        int max = Math.max(1, Math.min(limit, 500));
        var out = new ArrayList<Map<String, String>>();
        for (var p : catalogo) {
            if (!coincideNivel(p.nivel(), niv)) continue;
            boolean ok = true;
            for (String t : tokens) {
                if (!p.busca().contains(t)) { ok = false; break; }
            }
            if (ok) {
                out.add(Map.of(
                    "codigo", p.codigo(),
                    "nombre", p.nombre(),
                    "institucion", p.institucion(),
                    "nivel", p.nivel(),
                    "nbc", p.nbc()
                ));
                if (out.size() >= max) break;
            }
        }
        return out;
    }

    private static boolean coincideNivel(String nivelPrograma, String filtro) {
        if (filtro.isBlank() || filtro.equals("otro") || filtro.equals("todos")) return true;
        String np = norm(nivelPrograma);
        boolean esPosgrado = np.contains("especializacion") || np.contains("maestria") || np.contains("doctorado");
        return switch (filtro) {
            case "pregrado" -> !esPosgrado;
            case "posgrado" -> esPosgrado;
            case "especializacion" -> np.contains("especializacion");
            case "maestria" -> np.contains("maestria");
            case "doctorado" -> np.contains("doctorado");
            case "tecnico / tecnologo", "tecnico", "tecnologo" -> np.contains("tecnico") || np.contains("tecnologico");
            default -> np.contains(filtro);
        };
    }

    private static String norm(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip();
    }
}
