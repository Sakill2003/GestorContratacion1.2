package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/**
 * Lo que está en trámite: a quién le toca cada documento, indicadores por dependencia y sugerencias por
 * necesidad. Se calcula en cada consulta, así que lo resuelto sale solo. No incluye datos personales.
 */
@RestController
@RequestMapping("/api/{y}/tablero")
class Tablero {
    private static final Set<String> CONSULTAN = Set.of(
            "ENLACE", "OAJ", "JEFEOAJ", "OAP", "DAC", "SG", "CONSOLIDADOR", "SUPERVISOR");
    /** Perfiles que ven las sugerencias de todas las necesidades. */
    private static final Set<String> SUPERVISAN = Set.of("SUPERVISOR", "OAP");
    static final int DIAS_NUEVA = 3, DIAS_ATASCADA = 5;

    private final JdbcTemplate db;
    private final Gestor auth;
    private final ObjectMapper json;

    Tablero(JdbcTemplate db, Gestor auth, ObjectMapper json) {
        this.db = db;
        this.auth = auth;
        this.json = json;
    }

    /** Última versión de cada documento de la vigencia. */
    private static String ultimas(String documento, String tabla, String llave) {
        return "select '" + documento + "' documento, d.linea, v.estado, v.instante, v.datos->>'gasto' gasto from "
                + tabla + " d join lateral (select * from " + tabla + "_version z where z." + llave
                + " = d.id order by z.revision desc limit 1) v on true where d.vigencia = ?";
    }

    /** Quién debe actuar; null cuando el documento ya está resuelto. */
    static String turno(String documento, String estado, String gasto) {
        return switch (documento + ":" + estado) {
            case "ESTUDIO:BORRADOR", "ESTUDIO:DEVUELTO", "CDP:BORRADOR", "CDP:DEVUELTO",
                    "EVALUACION:BORRADOR", "EVALUACION:DEVUELTA", "MEMORANDO:BORRADOR", "MEMORANDO:DEVUELTO" -> "ENLACE";
            case "ESTUDIO:ENVIADO", "CDP:FIRMA_JURIDICA" -> "OAJ";
            case "CDP:FIRMA_CONTROL" -> "INVERSION".equals(gasto) ? "OAP" : "DAC";
            case "CDP:FIRMA_ORDENADOR", "EVALUACION:FIRMADA", "MEMORANDO:REMITIDO" -> "SG";
            case "CDP:PARA_CDP" -> "DAC";
            default -> null;
        };
    }

    private static final Map<String, String> NOMBRES = Map.of("ESTUDIO", "Estudio previo", "CDP", "Solicitud de CDP",
            "EVALUACION", "Evaluación de experiencia", "MEMORANDO", "Memorando");
    private static final Map<String, String> PAGINAS = Map.of("ESTUDIO", "Estudios previos", "CDP", "CDP",
            "EVALUACION", "Evaluación de experiencia", "MEMORANDO", "Memorando");
    private static final Map<String, String> TURNOS = Map.of("ENLACE", "el área", "OAJ", "el enlace de Jurídica",
            "OAP", "Planeación", "DAC", "Apoyo Corporativo", "SG", "Secretaría General");

    @GetMapping
    Map<String, Object> consultar(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        permiso(CONSULTAN.contains(u.rol()));
        var hoy = LocalDate.now(ZoneId.of("America/Bogota"));
        var lineas = db.queryForList("""
            select l.id, l.id_necesidad, l.area, a.nombre dependencia, l.prioridad, l.datos::text datos,
              count(*) over (partition by l.id_necesidad) repetidas
            from linea_plan l join area a on a.codigo = l.area
            where l.vigencia = ? and l.activa order by a.nombre, l.id_necesidad
            """, y);
        var enlaces = new HashMap<String, String>();
        db.query("select area, usuario from enlace_juridico where vigencia = ?",
                rs -> { enlaces.put(rs.getString(1), rs.getString(2)); }, y);
        var cupos = new HashSet<>(db.queryForList("select area from cupo_vf where vigencia = ?", String.class, y));
        var documentos = new HashMap<Long, List<Map<String, Object>>>();
        String sql = String.join(" union all ", ultimas("ESTUDIO", "estudio_plan", "estudio"),
                ultimas("CDP", "solicitud_cdp", "solicitud"), ultimas("EVALUACION", "evaluacion_plan", "evaluacion"),
                ultimas("MEMORANDO", "memorando", "memorando"));
        for (var d : db.queryForList(sql, y, y, y, y)) {
            documentos.computeIfAbsent(((Number) d.get("linea")).longValue(), k -> new ArrayList<>()).add(d);
        }

        // El área ve lo suyo y el enlace jurídico las dependencias que tiene asignadas.
        lineas.removeIf(l -> u.enlace() && !l.get("area").equals(u.area())
                || u.rol().equals("OAJ") && !u.usuario().equals(enlaces.get((String) l.get("area"))));

        var pendientes = new ArrayList<Map<String, Object>>();
        var sugerencias = new ArrayList<Map<String, Object>>();
        var areas = new LinkedHashMap<String, Map<String, Object>>();
        for (var l : lineas) {
            var plan = leer((String) l.get("datos"));
            String area = (String) l.get("area");
            var suyos = documentos.getOrDefault(((Number) l.get("id")).longValue(), List.of());
            var indicador = areas.computeIfAbsent(area, a -> {
                var m = new LinkedHashMap<String, Object>();
                m.put("area", a);
                m.put("dependencia", l.get("dependencia"));
                for (String k : List.of("necesidades", "sinTramite", "pendientes", "nuevas", "devueltas", "dias")) m.put(k, 0);
                return m;
            });
            sumar(indicador, "necesidades");
            var consejos = new ArrayList<String>();
            boolean conCdp = false;
            for (var d : suyos) {
                String documento = (String) d.get("documento"), estado = (String) d.get("estado");
                conCdp |= documento.equals("CDP");
                String turno = turno(documento, estado, (String) d.get("gasto"));
                if (turno == null) continue;
                var desde = ((java.sql.Timestamp) d.get("instante")).toInstant();
                long dias = Math.max(0, Duration.between(desde, Instant.now()).toDays());
                boolean devuelta = estado.startsWith("DEVUELT");
                boolean suya = switch (turno) {
                    case "ENLACE" -> u.enlace();
                    case "OAJ" -> u.rol().equals("OAJ");
                    default -> u.rol().equals(turno);
                };
                var fila = new LinkedHashMap<String, Object>();
                fila.put("linea", l.get("id"));
                fila.put("idNecesidad", l.get("id_necesidad"));
                fila.put("dependencia", l.get("dependencia"));
                fila.put("objeto", plan.get("objeto"));
                fila.put("documento", NOMBRES.get(documento));
                fila.put("pagina", PAGINAS.get(documento));
                fila.put("turno", TURNOS.get(turno));
                fila.put("devuelta", devuelta);
                fila.put("nueva", dias < DIAS_NUEVA);
                fila.put("dias", dias);
                fila.put("suya", suya);
                pendientes.add(fila);
                sumar(indicador, "pendientes");
                if (dias < DIAS_NUEVA) sumar(indicador, "nuevas");
                if (devuelta) {
                    sumar(indicador, "devueltas");
                    consejos.add("Corregir y reenviar: " + NOMBRES.get(documento) + " devuelto");
                }
                indicador.put("dias", (int) Math.max(((Number) indicador.get("dias")).longValue(), dias));
                if (dias >= DIAS_ATASCADA) {
                    consejos.add(NOMBRES.get(documento) + " lleva " + dias + " días en " + TURNOS.get(turno));
                }
            }

            BigDecimal saldo = numero(plan.get("saldo")), solicitado = numero(plan.get("solicitado"));
            // Con saldo cero y valor solicitado, el plan ya registra el trámite hecho por fuera de la aplicación.
            boolean yaSolicitada = plan.containsKey("saldo") && saldo.signum() == 0 && solicitado.signum() > 0;
            if (suyos.isEmpty() && !yaSolicitada) {
                sumar(indicador, "sinTramite");
                int mes = numero(plan.get("mes")).intValue();
                if (mes >= 1 && mes <= 12 && (y < hoy.getYear() || y == hoy.getYear() && mes < hoy.getMonthValue())) {
                    consejos.add("Atrasada: debía iniciar en "
                            + java.time.Month.of(mes).getDisplayName(TextStyle.FULL, Locale.forLanguageTag("es-CO")));
                } else {
                    consejos.add("Sin trámite: iniciar el estudio previo");
                }
            }
            if (!yaSolicitada) {
                if (numero(plan.get("mensual")).signum() > 0
                        && Objects.toString(plan.get("contratista"), "").matches("(?i)\\s*(n/?a)?\\s*")) {
                    consejos.add("Sin contratista definido");
                }
                if (!conCdp && plan.containsKey("saldo") && solicitado.signum() == 0
                        && saldo.compareTo(numero(plan.get("actual"))) < 0) {
                    consejos.add("El saldo del plan es menor que el valor de la vigencia");
                }
                if (numero(plan.get("futura")).signum() > 0 && !cupos.contains(area)) {
                    consejos.add("Tiene vigencia futura y la dependencia no tiene cupo registrado");
                }
            }
            if (((Number) l.get("repetidas")).intValue() > 1) consejos.add("ID de necesidad repetido en el plan");
            if (!consejos.isEmpty()) {
                var s = new LinkedHashMap<String, Object>();
                s.put("linea", l.get("id"));
                s.put("idNecesidad", l.get("id_necesidad"));
                s.put("area", area);
                s.put("dependencia", l.get("dependencia"));
                s.put("objeto", plan.get("objeto"));
                s.put("prioridad", l.get("prioridad"));
                s.put("consejos", consejos);
                sugerencias.add(s);
            }
        }
        pendientes.sort(Comparator.comparing((Map<String, Object> f) -> !(boolean) f.get("devuelta"))
                .thenComparing(f -> -(long) f.get("dias")));
        var r = new LinkedHashMap<String, Object>();
        r.put("mias", pendientes.stream().filter(f -> (boolean) f.get("suya")).toList());
        r.put("otras", pendientes.stream().filter(f -> !(boolean) f.get("suya")).toList());
        r.put("areas", areas.values());
        r.put("sugerencias", SUPERVISAN.contains(u.rol()) || u.enlace() ? sugerencias : List.of());
        return r;
    }

    private static void sumar(Map<String, Object> m, String k) {
        m.put(k, ((Number) m.get(k)).intValue() + 1);
    }

    private static BigDecimal numero(Object o) {
        try {
            return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString().strip());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> leer(String s) {
        try {
            return json.readValue(s, LinkedHashMap.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
