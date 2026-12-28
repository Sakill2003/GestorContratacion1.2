package co.gov.cnsc.gestor;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Servicio central del cotejo VRM-CPS/1.2 automático y pasivo:
 * - Se dispara cuando OAJ aprueba el estudio previo (estado = APROBADO).
 * - Se dispara cuando el candidato envía sus documentos bajo juramento (si el estudio ya está aprobado).
 * - Nunca expone sus resultados al candidato; solo al área (antes del CDP), OAJ y Secretaría General.
 */
@Service
class CotejoVrmService {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    CotejoVrmService(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    /** Ejecuta el cotejo contra el estudio previo aprobado (si existe) y persiste el resultado en cotejo_vrm_auto. */
    Map<String, Object> ejecutarYGuardar(long linea, int vigencia, String disparador) {
        var estRows = db.queryForList("""
            select v.revision, v.estado, v.datos::text datos
            from estudio_plan e join estudio_plan_version v on v.estudio = e.id
            where e.linea = ? and v.estado = 'APROBADO'
            order by v.revision desc limit 1
            """, linea);
        var detRows = db.queryForList("""
            select cedula, estudios::text, experiencias::text, juramento_enviado
            from contratista_detalle where linea = ?
            """, linea);

        boolean hayEstudioAprobado = !estRows.isEmpty();
        Integer revEstudio = hayEstudioAprobado ? ((Number) estRows.getFirst().get("revision")).intValue() : null;

        // Leer datos del candidato (o buscar por cédula si está en la línea del plan).
        List<?> estudiosList = List.of();
        List<?> expList = List.of();
        boolean juramento = false;
        if (detRows.isEmpty()) {
            var cLine = db.queryForList("select coalesce(datos->>'cedula','') from linea_plan where id = ?", String.class, linea);
            String ced = cLine.isEmpty() ? "" : cLine.getFirst().strip();
            if (!ced.isEmpty()) {
                detRows = db.queryForList("""
                    select cedula, estudios::text, experiencias::text, juramento_enviado
                    from contratista_detalle where cedula = ? order by actualizado desc limit 1
                    """, ced);
            }
        }
        if (!detRows.isEmpty()) {
            var det = detRows.getFirst();
            estudiosList = leerLista(det.get("estudios"));
            expList = leerLista(det.get("experiencias"));
            juramento = Boolean.TRUE.equals(det.get("juramento_enviado"));
        }

        // Construir filas para VrmSigep
        var formacionFilas = new ArrayList<String>();
        for (Object o : estudiosList) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String line = String.join(" | ",
                    str(m.get("nivel")), str(m.get("titulo")), str(m.get("institucion")), str(m.get("fechaFin"))).strip();
            if (!line.replace("|", "").isBlank()) formacionFilas.add(line);
        }
        var expFilas = new ArrayList<String>();
        for (Object o : expList) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String ini = str(m.get("inicio")), fin = str(m.get("fin"));
            if (ini.isBlank() && fin.isBlank()) continue;
            expFilas.add(String.join(" | ", str(m.get("entidad")), str(m.get("cargo")), ini, fin.isBlank() ? "Actual" : fin));
        }

        String estado;
        String resumen;
        int dias = 0, diasRequeridos = 0, periodos = 0;
        String tiempoFmt = "0 año(s), 0 mes(es), 0 día(s)";
        String formacionRes = "";
        String expRes = "";
        var alertas = new ArrayList<String>();
        var coincidencias = new ArrayList<Map<String, Object>>();

        if (!hayEstudioAprobado) {
            estado = "PENDIENTE_ESTUDIO";
            resumen = "Esperando que el estudio previo sea aprobado por la Oficina Asesora Jurídica para ejecutar el cotejo automático.";
        } else if (formacionFilas.isEmpty() && expFilas.isEmpty()) {
            estado = "PENDIENTE_CANDIDATO";
            resumen = "Estudio previo aprobado (v" + revEstudio + "). Esperando que el candidato cargue sus estudios y experiencias.";
        } else {
            var estDatos = leerMapa(estRows.getFirst().get("datos"));
            var perfil = new LinkedHashMap<String, Object>();
            String planCat = db.queryForList("select coalesce(datos->>'categoria','') from linea_plan where id = ?", String.class, linea)
                    .stream().findFirst().orElse("").strip().toUpperCase(Locale.ROOT);
            String codigo = planCat.matches("[1-4][A-I]") ? planCat : "";
            if (!codigo.isEmpty()) perfil.put("codigo", codigo);
            perfil.put("formacion", str(estDatos.get("estudios")));
            perfil.put("experiencia", str(estDatos.get("experiencia")));
            if (!codigo.isEmpty() && (str(perfil.get("formacion")).isBlank() || str(perfil.get("experiencia")).isBlank())) {
                var tRows = db.queryForList("select formacion, experiencia from tarifa where vigencia = ? and codigo = ?", vigencia, codigo);
                if (!tRows.isEmpty()) {
                    if (str(perfil.get("formacion")).isBlank()) perfil.put("formacion", str(tRows.getFirst().get("formacion")));
                    if (str(perfil.get("experiencia")).isBlank()) perfil.put("experiencia", str(tRows.getFirst().get("experiencia")));
                }
            }

            var lectura = Map.<String, Object>of("formacion", formacionFilas, "experiencia", expFilas);
            var eval = VrmSigep.evaluar(perfil, lectura, LocalDate.now());
            resumen = str(eval.get("resumen"));
            dias = ((Number) eval.getOrDefault("dias", 0)).intValue();
            periodos = ((Number) eval.getOrDefault("periodos", 0)).intValue();
            tiempoFmt = (dias / 360) + " año(s), " + ((dias % 360) / 30) + " mes(es), " + (dias % 30) + " día(s)";
            formacionRes = str(eval.get("formacion"));
            expRes = str(eval.get("experienciaAcreditada"));
            if (eval.get("requisitos") instanceof List<?> reqs) {
                for (Object ro : reqs) {
                    if (ro instanceof Map<?, ?> rm && rm.get("anios") instanceof Number n) {
                        diasRequeridos += n.intValue() * 360;
                    }
                }
            }
            if (eval.get("alertas") instanceof List<?> rawAlertas) {
                for (Object a : rawAlertas) {
                    String s = str(a);
                    if (!s.isBlank()) alertas.add(s);
                }
            }
            // Contraste léxico (Jaccard) entre cargos/funciones del candidato y obligaciones del estudio aprobado.
            String oblTexto = str(estDatos.get("obligaciones"));
            coincidencias.addAll(contrastarObligaciones(expList, oblTexto));

            // Determinar si el resultado preliminar cumple o tiene alertas bloqueantes/revisables.
            boolean cumpleDias = diasRequeridos == 0 || dias >= diasRequeridos;
            boolean alertaCritica = alertas.stream().anyMatch(a -> {
                String n = norm(a);
                return n.contains("no se reconocio") || n.contains("insuficiente") || n.contains("faltan")
                        || n.contains("no cumple") || n.contains("sin validar") || n.contains("sin grado");
            });
            estado = (cumpleDias && !alertaCritica) ? "CUMPLE" : "CON_ALERTAS";
        }

        // Guardar foto inmutable en cotejo_vrm_auto
        db.update("""
            insert into cotejo_vrm_auto
              (linea, vigencia, revision_estudio, estado, disparador, resumen, dias, dias_requeridos,
               periodos, tiempo_formateado, formacion, experiencia, alertas, coincidencias)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb)
            """, linea, vigencia, revEstudio, estado, disparador, resumen, dias, diasRequeridos,
                periodos, tiempoFmt, formacionRes, expRes, escribir(alertas), escribir(coincidencias));

        var out = ultimo(linea);
        out.put("juramentoEnviado", juramento);
        return out;
    }

    /** Devuelve el último cotejo guardado para la línea (sin volver a correr si no hace falta). */
    Map<String, Object> ultimo(long linea) {
        var rows = db.queryForList("""
            select id, revision_estudio "revisionEstudio", estado, disparador, resumen,
              dias, dias_requeridos "diasRequeridos", periodos, tiempo_formateado "tiempoFormateado",
              formacion, experiencia, alertas::text, coincidencias::text, instante
            from cotejo_vrm_auto where linea = ? order by id desc limit 1
            """, linea);
        if (rows.isEmpty()) return new LinkedHashMap<>();
        var r = new LinkedHashMap<String, Object>(rows.getFirst());
        r.put("alertas", leerLista(r.get("alertas")));
        r.put("coincidencias", leerLista(r.get("coincidencias")));
        Integer soportes = db.queryForObject("""
            select count(distinct codigo) from soporte_contratista where linea = ? and accion = 'ARCHIVO'
            """, Integer.class, linea);
        r.put("soportesSubidos", soportes == null ? 0 : soportes);
        var jur = db.queryForList("select juramento_enviado from contratista_detalle where linea = ?", Boolean.class, linea);
        r.put("juramentoEnviado", !jur.isEmpty() && Boolean.TRUE.equals(jur.getFirst()));
        return r;
    }

    private List<Map<String, Object>> contrastarObligaciones(List<?> experiencias, String oblTexto) {
        var out = new ArrayList<Map<String, Object>>();
        if (experiencias.isEmpty() || oblTexto.isBlank()) return out;
        String[] obls = oblTexto.split("\n");
        for (int i = 0; i < experiencias.size(); i++) {
            if (!(experiencias.get(i) instanceof Map<?, ?> em)) continue;
            var tExp = tokens(str(em.get("entidad")) + " " + str(em.get("cargo")));
            if (tExp.isEmpty()) continue;
            for (int j = 0; j < obls.length; j++) {
                var tObl = tokens(obls[j]);
                if (tObl.isEmpty()) continue;
                var inter = new HashSet<>(tExp);
                inter.retainAll(tObl);
                if (inter.isEmpty()) continue;
                var union = new HashSet<>(tExp);
                union.addAll(tObl);
                double score = (double) inter.size() / union.size();
                if (score >= 0.08) {
                    out.add(Map.of(
                        "experiencia", (i + 1) + ". " + str(em.get("entidad")) + " - " + str(em.get("cargo")),
                        "obligacion", "Obligación " + (j + 1),
                        "puntaje", Math.round(score * 100) + "%"
                    ));
                    if (out.size() >= 5) return out;
                }
            }
        }
        return out;
    }

    private static Set<String> tokens(String s) {
        var set = new HashSet<String>();
        for (String w : norm(s).split("[^a-z0-9]+")) {
            if (w.length() >= 4 && !Set.of("para", "como", "esta", "este", "sobre", "entre", "desde", "hasta", "cargo", "apoyo", "apoyar").contains(w)) {
                set.add(w);
            }
        }
        return set;
    }

    private static String norm(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip();
    }
    private static String str(Object o) { return o == null ? "" : o.toString().strip(); }
    private List<?> leerLista(Object o) {
        try { return o == null ? List.of() : json.readValue(o.toString(), List.class); }
        catch (IOException e) { return List.of(); }
    }
    @SuppressWarnings("unchecked")
    private Map<String, Object> leerMapa(Object o) {
        try { return o == null ? Map.of() : json.readValue(o.toString(), Map.class); }
        catch (IOException e) { return Map.of(); }
    }
    private String escribir(Object o) {
        try { return json.writeValueAsString(o); }
        catch (IOException e) { return "[]"; }
    }
}
