package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.security.Principal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * El área prepara los cuatro documentos de una necesidad y los envía de una sola vez: estudio previo y solicitud
 * de CDP al enlace OAJ; evaluación de experiencia y memorando a Secretaría General. Todo o nada.
 */
@RestController
@RequestMapping("/api/{y}/envio")
class EnvioDocumentos {
    private static final List<String> DOCUMENTOS = List.of("estudio", "cdp", "evaluacion", "memorando");
    private static final Map<String, String> NOMBRES = Map.of("estudio", "el estudio previo",
            "cdp", "la solicitud de CDP", "evaluacion", "la evaluación de experiencia", "memorando", "el memorando");

    private final JdbcTemplate db;
    private final Gestor auth;
    private final ObjectMapper json;
    private final EstudioPlan estudios;
    private final SolicitudCdp solicitudes;
    private final EvaluacionPlan evaluaciones;
    private final Memorando memorandos;

    EnvioDocumentos(JdbcTemplate db, Gestor auth, ObjectMapper json, EstudioPlan estudios, SolicitudCdp solicitudes,
            EvaluacionPlan evaluaciones, Memorando memorandos) {
        this.db = db;
        this.auth = auth;
        this.json = json;
        this.estudios = estudios;
        this.solicitudes = solicitudes;
        this.evaluaciones = evaluaciones;
        this.memorandos = memorandos;
    }

    @GetMapping
    List<Map<String, Object>> bandeja(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        permiso(u.enlace());
        var filas = db.queryForList("""
            select l.id linea, l.id_necesidad "idNecesidad", l.datos->>'contratista' contratista,
              l.datos->>'objeto' objeto
            from linea_plan l where l.vigencia = ? and l.area = ?
              and exists (select 1 from estudio_plan e where e.linea = l.id)
            order by l.id_necesidad
            """, y, u.area());
        for (var f : filas) {
            long linea = (long) f.get("linea");
            var documentos = new LinkedHashMap<String, Object>();
            for (String doc : DOCUMENTOS) documentos.put(doc, ultima(doc, linea));
            f.put("documentos", documentos);
        }
        return filas;
    }

    @PostMapping("/linea/{linea}")
    @Transactional(rollbackFor = Exception.class)
    List<Map<String, Object>> enviar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam Map<String, String> revisiones,
            @RequestParam(required = false) MultipartFile estudio,
            @RequestParam(required = false) MultipartFile cdp,
            @RequestParam(required = false) MultipartFile evaluacion,
            @RequestParam(required = false) MultipartFile memorando) throws IOException {
        var u = auth.actor(p);
        permiso(u.enlace() && !db.queryForList("select 1 from linea_plan where id = ? and vigencia = ? and area = ?",
                linea, y, u.area()).isEmpty());
        var archivos = new HashMap<String, MultipartFile>();
        archivos.put("estudio", estudio);
        archivos.put("cdp", cdp);
        archivos.put("evaluacion", evaluacion);
        archivos.put("memorando", memorando);
        var porEnviar = new LinkedHashSet<String>();
        var faltan = new ArrayList<String>();
        for (String doc : DOCUMENTOS) {
            var v = ultima(doc, linea);
            String estado = v == null ? "" : (String) v.get("estado");
            if (estado.isEmpty() || estado.startsWith("DEVUELT")) faltan.add("guardar " + NOMBRES.get(doc));
            else if (estado.equals("BORRADOR")) {
                porEnviar.add(doc);
                if (archivos.get(doc) == null || archivos.get(doc).isEmpty()) faltan.add("firmar y cargar " + NOMBRES.get(doc));
            }
        }
        validar(faltan.isEmpty(), "Para enviar falta: " + String.join(", ", faltan) + ".");
        validar(!porEnviar.isEmpty(), "Los documentos de esta necesidad ya se enviaron.");
        if (porEnviar.contains("cdp")) cuadrar(linea);
        if (porEnviar.contains("estudio")) {
            estudios.enviarFirmado(p, y, linea, revisiones.get("estudioRevision"), estudio);
        }
        if (porEnviar.contains("evaluacion")) {
            evaluaciones.paso(p, y, linea, revisiones.get("evaluacionRevision"), "ENVIAR", "", evaluacion);
        }
        if (porEnviar.contains("cdp")) {
            solicitudes.paso(p, y, linea, revisiones.get("cdpRevision"), "FIRMAR", "", "", "", "", "", cdp);
        }
        if (porEnviar.contains("memorando")) {
            memorandos.paso(p, y, linea, revisiones.get("memorandoRevision"), "REMITIR", "", memorando);
        }
        return bandeja(p, y);
    }

    /** La solicitud de CDP se pudo preparar antes de cerrar el estudio: los dos valores deben coincidir. */
    private void cuadrar(long linea) throws IOException {
        var estudio = json.readTree(datos("estudio", linea));
        var solicitud = json.readTree(datos("cdp", linea));
        validar(estudio.path("valor").asText().equals(solicitud.path("total").asText()),
                "El valor de la solicitud de CDP (" + solicitud.path("total").asText() + ") no coincide con el del estudio previo ("
                + estudio.path("valor").asText() + "). Ajuste y guarde la solicitud.");
    }

    private static String tablas(String doc) {
        return switch (doc) {
            case "estudio" -> "estudio_plan d join estudio_plan_version v on v.estudio = d.id";
            case "cdp" -> "solicitud_cdp d join solicitud_cdp_version v on v.solicitud = d.id";
            case "evaluacion" -> "evaluacion_plan d join evaluacion_plan_version v on v.evaluacion = d.id";
            default -> "memorando d join memorando_version v on v.memorando = d.id";
        };
    }

    private Map<String, Object> ultima(String doc, long linea) {
        var filas = db.queryForList("select v.estado, v.revision from " + tablas(doc)
                + " where d.linea = ? order by v.revision desc limit 1", linea);
        return filas.isEmpty() ? null : filas.getFirst();
    }

    private String datos(String doc, long linea) {
        return db.queryForObject("select v.datos::text from " + tablas(doc)
                + " where d.linea = ? order by v.revision desc limit 1", String.class, linea);
    }
}
