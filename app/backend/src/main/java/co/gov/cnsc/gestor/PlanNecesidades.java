package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * Plan de necesidades por vigencia. Solo Planeación carga el Excel; el área consulta sus líneas,
 * les pone prioridad y puede crear a mano la que no exista.
 */
@RestController
@RequestMapping("/api/{y}/plan")
class PlanNecesidades {
    private static final Set<String> CONSULTAN = Set.of("ENLACE", "OAP", "DAC", "CONSOLIDADOR", "SG", "OAJ", "JEFEOAJ", "SUPERVISOR");
    private static final List<String> PRIORIDADES = List.of("ALTA", "MEDIA", "BAJA");

    private final JdbcTemplate db;
    private final Gestor auth;
    private final ObjectMapper json;

    PlanNecesidades(JdbcTemplate db, Gestor auth, ObjectMapper json) {
        this.db = db;
        this.auth = auth;
        this.json = json;
    }

    @GetMapping
    Map<String, Object> consultar(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        permiso(CONSULTAN.contains(u.rol()));
        String sql = """
            select l.id, l.id_necesidad, l.ocurrencia, l.area, a.nombre dependencia, l.origen, l.prioridad,
              l.datos::text datos,
              count(*) over (partition by l.id_necesidad) repetidas,
              (select v.estado from estudio_plan ep join estudio_plan_version v on v.estudio = ep.id
               where ep.linea = l.id order by v.revision desc limit 1) estudio_estado,
              (select v.estado from solicitud_cdp sc join solicitud_cdp_version v on v.solicitud = sc.id
               where sc.linea = l.id order by v.revision desc limit 1) cdp_estado,
              (select v.estado from evaluacion_plan ev join evaluacion_plan_version v on v.evaluacion = ev.id
               where ev.linea = l.id order by v.revision desc limit 1) evaluacion_estado,
              exists (select 1 from cierre_proceso cp where cp.linea = l.id) cerrado_oaj
            from linea_plan l join area a on a.codigo = l.area
            where l.vigencia = ? and l.activa
            """;
        // El recorte por área se hace aquí, después de contar repetidos en toda la entidad.
        var filas = db.queryForList(sql + " order by a.nombre, l.id_necesidad, l.ocurrencia", y);
        if (u.enlace()) filas.removeIf(f -> !Objects.equals(f.get("area"), u.area()));
        var lineas = new ArrayList<Map<String, Object>>();
        for (var f : filas) lineas.add(presentar(f));
        var r = new LinkedHashMap<String, Object>();
        r.put("lineas", lineas);
        r.put("puedeCargar", u.rol().equals("OAP"));
        r.put("puedeEditar", u.rol().equals("OAP") || u.enlace());
        r.put("cargas", db.queryForList("""
            select c.id, c.archivo, c.filas, c.instante, n.nombre autor
            from carga_plan c join cuenta n on n.usuario = c.autor
            where c.vigencia = ? order by c.id desc
            """, y));
        return r;
    }

    private Map<String, Object> presentar(Map<String, Object> f) {
        var l = leerJson((String) f.get("datos"));
        l.put("id", f.get("id"));
        l.put("idNecesidad", f.get("id_necesidad"));
        l.put("area", f.get("area"));
        l.put("dependencia", f.get("dependencia"));
        l.put("origen", f.get("origen"));
        l.put("prioridad", f.get("prioridad"));
        var alertas = new ArrayList<String>();
        if (((Number) f.get("repetidas")).intValue() > 1) alertas.add("ID de necesidad repetido");
        if (f.get("id_necesidad").toString().startsWith("SIN-ID-")) alertas.add("Sin ID de necesidad en el Excel");
        if (vacio(l.get("objeto"))) alertas.add("Sin objeto");
        if (vacio(l.get("total")) || new BigDecimal(l.get("total").toString()).signum() == 0) alertas.add("Sin valor");
        if (vacio(l.get("idPaa"))) alertas.add("Sin ID PAA");
        if (vacio(l.get("modalidad"))) alertas.add("Sin modalidad");
        if (l.containsKey("sinVigencia")) alertas.add("Vigencia en blanco o en cero en el Excel");
        if ("MANUAL".equals(f.get("origen"))) alertas.add("Creada a mano: falta en el plan cargado");
        l.put("alertas", alertas);
        l.put("prioridadSugerida", sugerirPrioridad((String) l.get("objeto"), (String) l.get("dependencia"),
                Objects.toString(l.get("categoria"), ""), Objects.toString(l.get("plazo"), "")));
        l.put("estudioEstado", f.get("estudio_estado"));
        l.put("cdpEstado", f.get("cdp_estado"));
        l.put("evaluacionEstado", f.get("evaluacion_estado"));
        l.put("cerradoOaj", Boolean.TRUE.equals(f.get("cerrado_oaj")));
        return l;
    }

    /**
     * Prioridad predictiva combinando reglas del usuario y patrones de FASE INCORPORACIÓN 2026
     * (Despacho 1):
     * - ALTA (Fase 1 · 13–16 ene): tutelas, atención al ciudadano/PQRSF, jurídico, contratación/gestión contractual,
     *   psicometría/ejes temáticos, PAA/Plan Anual de Acción, gestión financiera y categoría alta (4A–4I o 3G–3I >= 10 meses).
     * - MEDIA (Fase 2 · a partir del 19 ene): relacionamiento interinstitucional, gestión documental, atención al usuario,
     *   sistemas de información/tecnología, conceptos técnicos puntuales, pruebas escritas y seguimiento operativo.
     * - BAJA: resto de líneas sin indicadores de Fase 1 o Fase 2.
     */
    static String sugerirPrioridad(String objeto, String dependencia) {
        return sugerirPrioridad(objeto, dependencia, "", "");
    }

    static String sugerirPrioridad(String objeto, String dependencia, String categoria, String plazo) {
        String t = LibroNecesidades.normalizar((objeto == null ? "" : objeto) + " " + (dependencia == null ? "" : dependencia));
        String cat = categoria == null ? "" : categoria.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        boolean catEspecializada = cat.matches(".*4[A-I].*");
        boolean catAltaLarga = cat.matches(".*3[G-I].*") && plazo != null && plazo.matches(".*\\b(10|11|12)\\b.*");
        if (t.contains("TUTELA") || t.contains("ATENCION AL CIUDADANO") || t.contains("SERVICIO AL CIUDADANO")
                || t.contains("PQRS") || t.contains("CONTRATACION") || t.contains("GESTION CONTRACTUAL")
                || t.contains("FINALIZACION CONTRACTUAL") || t.contains("JURIDIC")
                || t.contains("DEFENSA JUDICIAL") || t.contains("DERECHO DE PETICION")
                || t.contains("ACCION CONSTITUCIONAL") || t.contains("PSICOMETR")
                || t.contains("EJES TEMATICOS") || t.contains("PLAN ANUAL DE ADQUISICIONES")
                || t.contains("PLAN ANUAL DE ACCION") || t.contains("PAA")
                || t.contains("GESTION FINANCIERA") || catEspecializada || catAltaLarga) {
            return "ALTA";
        }
        if (t.contains("APOYO CORPORATIVO") || t.contains("TECNOLOG") || t.contains("PLANEACION")
                || t.contains("FINANCIER") || t.contains("SISTEMA")
                || t.contains("RELACIONAMIENTO INTERINSTITUCIONAL") || t.contains("GESTION DOCUMENTAL")
                || t.contains("ATENCION AL USUARIO") || t.contains("PRUEBA ESCRITA")
                || t.contains("SEGUIMIENTO ADMINISTRATIVO") || t.contains("CONCEPTO TECNICO")
                || t.contains("ADUANER") || t.contains("CAMBIARI") || t.contains("TRIBUTARI")
                || t.contains("HACIENDA PUBLICA") || t.contains("TERRITORIAL")
                || t.contains("CORPOMOJANA") || t.contains("DIAN") || t.contains("CORPORACIONES AUTONOMAS")) {
            return "MEDIA";
        }
        return "BAJA";
    }

    @PostMapping("/carga")
    @Transactional
    Map<String, Object> cargar(Principal p, @PathVariable int y, @RequestParam MultipartFile archivo,
            @RequestParam(defaultValue = "false") boolean confirmar) throws IOException {
        var u = auth.actor(p);
        permiso(u.rol().equals("OAP"));
        validar(y >= 2026 && y <= 2100, "Vigencia no válida.");
        byte[] bytes = archivo.getBytes();
        validar(bytes.length > 0 && bytes.length <= 20 * 1024 * 1024, "Seleccione un Excel de hasta 20 MB.");
        var lineas = LibroNecesidades.leer(bytes, y);

        var sinArea = new TreeSet<String>();
        var veces = new HashMap<String, Integer>();
        BigDecimal total = BigDecimal.ZERO;
        for (var l : lineas) {
            if (l.area().isEmpty()) sinArea.add(l.dependencia().isBlank() ? "(fila " + l.fila() + " sin dependencia)" : l.dependencia());
            veces.merge(l.idNecesidad(), 1, Integer::sum);
            if (l.datos().get("total") instanceof BigDecimal v) total = total.add(v);
        }
        var repetidos = new TreeSet<String>();
        veces.forEach((id, n) -> {
            if (n > 1) repetidos.add(id + " (" + n + " veces)");
        });
        var r = new LinkedHashMap<String, Object>();
        r.put("filas", lineas.size());
        r.put("total", total);
        r.put("repetidos", repetidos);
        r.put("sinDependencia", sinArea);
        r.put("sinValor", lineas.stream().filter(l -> vacio(l.datos().get("total"))).count());
        r.put("aplicada", false);
        if (!confirmar) return r;

        validar(sinArea.isEmpty(), "Hay dependencias que no se reconocen: " + String.join(", ", sinArea));
        // Serializa las cargas de una misma vigencia.
        db.query("select pg_advisory_xact_lock(?)", rs -> {}, 71_000L + y);
        long carga = db.queryForObject("""
            insert into carga_plan (vigencia, archivo, huella, contenido, filas, autor)
            values (?, ?, ?, ?, ?, ?) returning id
            """, Long.class, y, Objects.toString(archivo.getOriginalFilename(), "plan.xlsx"), huella(bytes),
                bytes, lineas.size(), u.usuario());
        db.update("update linea_plan set activa = false where vigencia = ? and origen = 'CARGA'", y);
        var ocurrencias = new HashMap<String, Integer>();
        for (var l : lineas) {
            int n = ocurrencias.merge(l.idNecesidad(), 1, Integer::sum);
            // La prioridad asignada se conserva entre cargas.
            db.update("""
                insert into linea_plan (vigencia, id_necesidad, ocurrencia, area, datos, origen, carga)
                values (?, ?, ?, ?, ?::jsonb, 'CARGA', ?)
                on conflict (vigencia, id_necesidad, ocurrencia) do update set area = excluded.area,
                  datos = excluded.datos, origen = 'CARGA', carga = excluded.carga, activa = true,
                  actualizado = clock_timestamp()
                """, y, l.idNecesidad(), n, l.area(), escribirJson(l.datos()), carga);
        }
        auth.registrar(u, "CARGA_PLAN", y + " · carga " + carga + " · " + lineas.size() + " líneas");
        r.put("aplicada", true);
        return r;
    }

    /** Línea que no existe en el plan. Sin ID propio se asigna uno con prefijo M. */
    @PostMapping("/linea")
    @Transactional
    Map<String, Object> crear(Principal p, @PathVariable int y, @RequestBody Map<String, Object> d) {
        var u = auth.actor(p);
        permiso(u.enlace() || u.rol().equals("OAP"));
        validar(y >= 2026 && y <= 2100, "Vigencia no válida.");
        String area = u.enlace() ? u.area() : texto(d, "area");
        validar(db.queryForObject("select count(*) from area where codigo = ?", Integer.class, area) == 1,
                "Indique la dependencia.");
        String objeto = texto(d, "objeto");
        validar(objeto.length() >= 15 && objeto.length() <= 3000, "Escriba el objeto (entre 15 y 3000 caracteres).");
        BigDecimal mensual = dinero(d, "mensual"), duracion = decimal(d, "duracion"), total = dinero(d, "total");
        if (total == null && mensual != null && duracion != null) {
            total = mensual.multiply(duracion).setScale(0, java.math.RoundingMode.HALF_UP);
        }
        validar(total != null && total.signum() > 0, "Indique el valor total, o el valor mensual y la duración.");
        var datos = new LinkedHashMap<String, Object>();
        datos.put("objeto", objeto);
        datos.put("total", total);
        datos.put("actual", total);
        if (mensual != null) datos.put("mensual", mensual);
        if (duracion != null) datos.put("duracion", duracion.toPlainString());
        for (String campo : List.of("idPaa", "modalidad", "categoria", "concepto", "proyecto", "producto",
                "actividad", "contratista", "cedula")) {
            String v = texto(d, campo);
            validar(v.length() <= 500, "El campo " + campo + " es demasiado largo.");
            if (!v.isEmpty()) datos.put(campo, v);
        }
        db.query("select pg_advisory_xact_lock(?)", rs -> {}, 71_000L + y);
        String id = texto(d, "idNecesidad");
        if (id.isEmpty()) {
            id = "M" + (db.queryForObject("select count(*) from linea_plan where vigencia = ? and origen = 'MANUAL'",
                    Integer.class, y) + 1);
        }
        validar(id.matches("[A-Za-z0-9-]{1,40}"), "El ID de necesidad solo admite letras, números y guion.");
        validar(db.queryForObject("select count(*) from linea_plan where vigencia = ? and id_necesidad = ? and activa",
                Integer.class, y, id) == 0, "Ese ID de necesidad ya existe en " + y + ". Selecciónelo en la lista.");
        int ocurrencia = db.queryForObject("""
            select coalesce(max(ocurrencia), 0) + 1 from linea_plan where vigencia = ? and id_necesidad = ?
            """, Integer.class, y, id);
        db.update("""
            insert into linea_plan (vigencia, id_necesidad, ocurrencia, area, datos, origen)
            values (?, ?, ?, ?, ?::jsonb, 'MANUAL')
            """, y, id, ocurrencia, area, escribirJson(datos));
        auth.registrar(u, "LINEA_MANUAL", y + " · " + id);
        return Map.of("idNecesidad", id);
    }

    /** Planeación (OAP) puede editar los datos de una necesidad ya cargada en el plan. */
    @PostMapping("/editar")
    @Transactional
    Map<String, Object> editar(Principal p, @PathVariable int y, @RequestBody Map<String, Object> d) {
        var u = auth.actor(p);
        permiso(u.rol().equals("OAP") || u.rol().equals("ADMIN"));
        String idStr = texto(d, "id");
        validar(idStr.matches("\\d{1,18}"), "Seleccione una necesidad.");
        long id = Long.parseLong(idStr);
        var rows = db.queryForList("select datos::text from linea_plan where id = ? and vigencia = ? and activa",
                String.class, id, y);
        validar(!rows.isEmpty(), "No se encontró la necesidad.");
        var datos = leerJson(rows.getFirst());
        for (String k : List.of("idPaa", "objeto", "modalidad", "categoria", "proyecto", "producto", "actividad", "concepto")) {
            if (d.containsKey(k)) datos.put(k, texto(d, k));
        }
        if (d.containsKey("mensual")) datos.put("mensual", texto(d, "mensual").replaceAll("[^0-9]", ""));
        if (d.containsKey("duracion")) datos.put("duracion", texto(d, "duracion"));
        if (d.containsKey("total")) {
            String t = texto(d, "total").replaceAll("[^0-9]", "");
            if (!t.isEmpty()) {
                datos.put("total", new BigDecimal(t));
                datos.put("actual", new BigDecimal(t));
            }
        }
        db.update("update linea_plan set datos = ?::jsonb, actualizado = clock_timestamp() where id = ?",
                escribirJson(datos), id);
        auth.registrar(u, "EDITAR_LINEA_PLAN", y + " · línea " + id);
        return Map.of("ok", true);
    }

    @PostMapping("/prioridad")
    @Transactional
    void priorizar(Principal p, @PathVariable int y, @RequestBody Map<String, Object> d) {
        var u = auth.actor(p);
        permiso(u.enlace() || u.rol().equals("OAP"));
        String prioridad = texto(d, "prioridad");
        validar(prioridad.isEmpty() || PRIORIDADES.contains(prioridad), "Prioridad no válida.");
        String id = texto(d, "id");
        validar(id.matches("\\d{1,18}"), "Seleccione una necesidad.");
        int n = db.update("""
            update linea_plan set prioridad = ?, actualizado = clock_timestamp()
            where id = ? and vigencia = ? and activa and (area = ? or ?)
            """, prioridad.isEmpty() ? null : prioridad, Long.parseLong(id), y, u.area(), !u.enlace());
        validar(n == 1, "No se encontró la necesidad en su dependencia.");
        auth.registrar(u, "PRIORIDAD", y + " · línea " + id + " · " + (prioridad.isEmpty() ? "sin" : prioridad));
    }

    /** Aplica la prioridad predictiva a las líneas sin prioridad asignada (priorizando jurídico, contratación, atención al ciudadano y tutelas). */
    @PostMapping("/priorizar-predictiva")
    @Transactional
    Map<String, Object> priorizarPredictiva(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        permiso(u.enlace() || u.rol().equals("OAP"));
        var filas = db.queryForList("""
            select l.id, l.area, a.nombre dependencia, l.datos->>'objeto' objeto,
              l.datos->>'categoria' categoria, l.datos->>'plazo' plazo
            from linea_plan l join area a on a.codigo = l.area
            where l.vigencia = ? and l.activa and (l.prioridad is null or l.prioridad = '')
              and (l.area = ? or ?)
            """, y, u.area(), !u.enlace());
        int actualizadas = 0;
        for (var f : filas) {
            String pri = sugerirPrioridad((String) f.get("objeto"), (String) f.get("dependencia"),
                    Objects.toString(f.get("categoria"), ""), Objects.toString(f.get("plazo"), ""));
            actualizadas += db.update("update linea_plan set prioridad = ?, actualizado = clock_timestamp() where id = ?",
                    pri, ((Number) f.get("id")).longValue());
        }
        auth.registrar(u, "PRIORIDAD_PREDICTIVA", y + " · " + actualizadas + " líneas");
        return Map.of("actualizadas", actualizadas);
    }

    /** Asigna o actualiza la cédula y el nombre del contratista en una necesidad desde el inicio del trámite. */
    @PostMapping("/contratista")
    @Transactional
    Map<String, Object> asignarContratista(Principal p, @PathVariable int y, @RequestBody Map<String, Object> d) {
        var u = auth.actor(p);
        permiso(u.enlace() || u.rol().equals("OAP"));
        String id = texto(d, "id");
        validar(id.matches("\\d{1,18}"), "Seleccione una necesidad.");
        String cedula = texto(d, "cedula").replaceAll("[^0-9]", "");
        String contratista = texto(d, "contratista");
        validar(cedula.length() <= 20, "Cédula no válida.");
        validar(contratista.length() <= 200, "Nombre del contratista demasiado largo.");
        long linea = Long.parseLong(id);
        int n = db.update("""
            update linea_plan set datos = datos
                || jsonb_build_object('cedula', ?::text)
                || case when ? <> '' then jsonb_build_object('contratista', ?::text) else '{}'::jsonb end,
              actualizado = clock_timestamp()
            where id = ? and vigencia = ? and activa and (area = ? or ?)
            """, cedula, contratista, contratista, linea, y, u.area(), !u.enlace());
        validar(n == 1, "No se encontró la necesidad en su dependencia.");
        if (!cedula.isEmpty()) {
            db.update("""
                insert into contratista_detalle (linea, cedula, actualizado) values (?, ?, clock_timestamp())
                on conflict (linea) do update set cedula = excluded.cedula, actualizado = clock_timestamp()
                """, linea, cedula);
        }
        auth.registrar(u, "ASIGNAR_CONTRATISTA", y + " · línea " + id + " · " + cedula);
        return Map.of("ok", true, "cedula", cedula, "contratista", contratista);
    }

    /** Busca por cédula los datos ya guardados de un contratista para traerlos automáticamente. */
    @GetMapping("/contratista/{cedula}")
    Map<String, Object> buscarPorCedula(Principal p, @PathVariable int y, @PathVariable String cedula) {
        var u = auth.actor(p);
        permiso(CONSULTAN.contains(u.rol()));
        String c = cedula.replaceAll("[^0-9]", "");
        validar(!c.isEmpty(), "Indique la cédula.");
        var r = new LinkedHashMap<String, Object>();
        r.put("cedula", c);
        var prev = db.queryForList("""
            select l.datos->>'contratista' nombre, d.estudios::text, d.experiencias::text, d.examen_medico::text
            from contratista_detalle d join linea_plan l on l.id = d.linea
            where d.cedula = ? order by d.actualizado desc limit 1
            """, c);
        if (!prev.isEmpty()) {
            r.put("encontrado", true);
            r.put("nombre", Objects.toString(prev.getFirst().get("nombre"), ""));
            r.put("estudios", prev.getFirst().get("estudios"));
            r.put("experiencias", prev.getFirst().get("experiencias"));
            r.put("examenMedico", prev.getFirst().get("examen_medico"));
        } else {
            var porLinea = db.queryForList("""
                select datos->>'contratista' nombre from linea_plan
                where datos->>'cedula' = ? and coalesce(datos->>'contratista', '') <> ''
                order by actualizado desc limit 1
                """, c);
            r.put("encontrado", !porLinea.isEmpty());
            r.put("nombre", porLinea.isEmpty() ? "" : Objects.toString(porLinea.getFirst().get("nombre"), ""));
        }
        return r;
    }

    private static boolean vacio(Object o) {
        return o == null || o.toString().isBlank();
    }

    private static BigDecimal decimal(Map<String, Object> d, String campo) {
        String v = texto(d, campo);
        if (v.isEmpty()) return null;
        validar(v.matches("\\d{1,15}(\\.\\d{1,4})?"), "Revise el número del campo " + campo + ".");
        return new BigDecimal(v);
    }

    private static BigDecimal dinero(Map<String, Object> d, String campo) {
        var v = decimal(d, campo);
        return v == null ? null : v.setScale(0, java.math.RoundingMode.HALF_UP);
    }

    private static String huella(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String escribirJson(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private LinkedHashMap<String, Object> leerJson(String s) {
        try {
            return json.readValue(s, LinkedHashMap.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
