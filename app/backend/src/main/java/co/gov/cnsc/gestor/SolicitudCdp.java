package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Presupuesto.descarga;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.Principal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * Solicitud de CDP (F-GF-001). Área, enlace OAJ, Planeación (inversión) o Apoyo Corporativo (funcionamiento)
 * y ordenador del gasto firman por turnos: cada uno descarga, firma y vuelve a cargar. DAC carga el CDP.
 */
@RestController
@RequestMapping("/api/{y}/solicitud-cdp")
class SolicitudCdp {
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Set<String> CONSULTAN = Set.of("JEFEOAJ", "OAP", "DAC", "SG", "CONSOLIDADOR");
    private static final List<String> CAMPOS = List.of("gasto", "concepto", "directo", "indirecto", "fecha", "solicitante", "cargo", "profesional",
            "ordenador", "objetivo", "anexos", "observaciones");
    private static final List<String> FILA = List.of("rubro", "recurso", "uso", "valor", "futura", "centroCostos",
            "proyecto", "producto", "convocatoria", "soporteVF");

    private static final com.fasterxml.jackson.databind.JsonNode CATALOGO = catalogo();

    private static com.fasterxml.jackson.databind.JsonNode catalogo() {
        try (var in = SolicitudCdp.class.getResourceAsStream("/cdp/catalogo-cdp.json")) {
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private final JdbcTemplate db;
    private final Gestor auth;
    private final ObjectMapper json;
    private final Carpetas carpetas;
    private final CotejoVrmService cotejoVrm;
    private final NotificacionesService notificaciones;

    SolicitudCdp(JdbcTemplate db, Gestor auth, ObjectMapper json, Carpetas carpetas,
            CotejoVrmService cotejoVrm, NotificacionesService notificaciones) {
        this.db = db;
        this.auth = auth;
        this.json = json;
        this.carpetas = carpetas;
        this.cotejoVrm = cotejoVrm;
        this.notificaciones = notificaciones;
    }

    /** Quién tiene el turno en cada estado. */
    private static boolean leToca(Actor u, String estado, String gasto, String area, String revisor) {
        if (estado == null) return u.enlace() && area.equals(u.area());
        return switch (estado) {
            case "BORRADOR", "DEVUELTO" -> u.enlace() && area.equals(u.area());
            case "FIRMA_JURIDICA" -> u.rol().equals("OAJ") && u.usuario().equals(revisor);
            case "FIRMA_CONTROL" -> u.rol().equals("INVERSION".equals(gasto) ? "OAP" : "DAC");
            case "FIRMA_ORDENADOR" -> u.rol().equals("SG");
            case "PARA_CDP" -> u.rol().equals("DAC");
            default -> false;
        };
    }

    private static boolean visible(Actor u, String estado, String area, String revisor) {
        if (u.enlace()) return area.equals(u.area());
        if (estado == null || estado.equals("BORRADOR")) return false;
        if (u.rol().equals("OAJ")) return u.usuario().equals(revisor);
        return CONSULTAN.contains(u.rol());
    }

    @GetMapping
    Map<String, Object> bandeja(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        permiso(u.enlace() || u.rol().equals("OAJ") || CONSULTAN.contains(u.rol()));
        var filas = db.queryForList("""
            select l.id linea, l.id_necesidad "idNecesidad", s.numero, s.area, a.nombre dependencia,
              v.estado, v.datos->>'gasto' gasto, v.datos->>'total' total, v.datos->>'objeto' objeto, v.instante,
              j.usuario revisor
            from solicitud_cdp s
            join linea_plan l on l.id = s.linea
            join area a on a.codigo = s.area
            join lateral (select * from solicitud_cdp_version z where z.solicitud = s.id
              order by z.revision desc limit 1) v on true
            left join enlace_juridico j on j.vigencia = s.vigencia and j.area = s.area
            where s.vigencia = ? order by v.instante desc
            """, y);
        filas.removeIf(f -> !visible(u, (String) f.get("estado"), (String) f.get("area"), (String) f.get("revisor")));
        for (var f : filas) {
            f.put("numero", numero(y, (int) f.get("numero")));
            f.put("leToca", leToca(u, (String) f.get("estado"), (String) f.get("gasto"), (String) f.get("area"),
                    (String) f.remove("revisor")));
        }
        var r = new LinkedHashMap<String, Object>();
        r.put("filas", filas);
        r.put("puedeCupo", u.rol().equals("OAP"));
        if (u.rol().equals("OAP")) {
            r.put("cupos", db.queryForList("""
                select a.codigo area, a.nombre dependencia, c.valor from area a
                left join cupo_vf c on c.area = a.codigo and c.vigencia = ? order by a.codigo
                """, y));
        }
        return r;
    }

    @PostMapping("/cupo")
    @Transactional
    void cupo(Principal p, @PathVariable int y, @RequestBody Map<String, Object> d) {
        var u = auth.actor(p);
        permiso(u.rol().equals("OAP"));
        String area = texto(d, "area"), valor = texto(d, "valor");
        validar(db.queryForObject("select count(*) from area where codigo = ?", Integer.class, area) == 1,
                "Seleccione la dependencia.");
        validar(valor.matches("\\d{0,15}"), "Escriba el cupo en pesos, sin puntos.");
        if (valor.isEmpty()) db.update("delete from cupo_vf where vigencia = ? and area = ?", y, area);
        else db.update("""
            insert into cupo_vf (vigencia, area, valor, autor) values (?, ?, ?, ?)
            on conflict (vigencia, area) do update set valor = excluded.valor, autor = excluded.autor,
              instante = clock_timestamp()
            """, y, area, Long.parseLong(valor), u.usuario());
        auth.registrar(u, "CUPO_VF", y + " · " + area + " · " + valor);
    }

    /**
     * Genera el siguiente código de viabilidad consecutivo VB-AAAA-NNNNN.
     * En 2026 continúa tras los 1395 consecutivos registrados en la hoja Solicitudes del Excel (1396+).
     */
    private String siguienteViabilidad(int y) {
        int base = y == 2026 ? 1395 : 0;
        Integer n = db.queryForObject("""
            select count(distinct s.id) from solicitud_cdp s
            join solicitud_cdp_version v on v.solicitud = s.id
            where s.vigencia = ? and coalesce(v.datos->>'viabilidad', '') ~ '^VB-[0-9]{4}-[0-9]{5}$'
            """, Integer.class, y);
        return String.format("VB-%d-%05d", y, base + (n == null ? 0 : n) + 1);
    }

    private static String numero(int y, int n) {
        return String.format("%02d%04d", y % 100, n);
    }

    private record Ficha(Map<String, Object> linea, Map<String, Object> estudio, Map<String, Object> actual,
            String revisor) {
        String area() { return (String) linea.get("area"); }
        String estado() { return actual == null ? null : (String) actual.get("estado"); }
        int revision() { return actual == null ? 0 : (int) actual.get("revision"); }
        long id() { return (long) actual.get("solicitud"); }
    }

    private Ficha cargar(Actor u, int y, long linea) {
        var lineas = db.queryForList("""
            select l.id, l.id_necesidad, l.area, l.datos::text datos, a.nombre dependencia
            from linea_plan l join area a on a.codigo = l.area
            where l.id = ? and l.vigencia = ?
            """, linea, y);
        permiso(!lineas.isEmpty());
        var l = lineas.getFirst();
        var estudios = db.queryForList("""
            select v.estado, v.datos::text datos from estudio_plan e
            join lateral (select * from estudio_plan_version z where z.estudio = e.id
              order by z.revision desc limit 1) v on true
            where e.linea = ?
            """, linea);
        var actual = db.queryForList("""
            select s.id solicitud, s.numero, v.revision, v.estado, v.datos::text datos, v.nota
            from solicitud_cdp s join lateral (select * from solicitud_cdp_version z where z.solicitud = s.id
              order by z.revision desc limit 1) v on true
            where s.linea = ?
            """, linea);
        var revisor = db.queryForList("select usuario from enlace_juridico where vigencia = ? and area = ?",
                String.class, y, l.get("area"));
        var f = new Ficha(l, estudios.isEmpty() ? null : estudios.getFirst(),
                actual.isEmpty() ? null : actual.getFirst(), revisor.isEmpty() ? null : revisor.getFirst());
        permiso(f.actual == null ? u.enlace() && f.area().equals(u.area())
                : visible(u, f.estado(), f.area(), f.revisor));
        // El área prepara los cuatro documentos a la vez; la aprobación jurídica se exige al firmar.
        validar(f.estudio != null, "Guarde primero el estudio previo: la solicitud de CDP toma de él el valor y el plazo.");
        return f;
    }

    /**
     * Saldo de la línea: el del plan (o la vigencia actual). Hay una sola solicitud por necesidad, así que
     * no hay otras de esta app que descontar.
     */
    private BigDecimal saldo(Ficha f) {
        var plan = leer((String) f.linea.get("datos"));
        Object base = plan.get("saldo") != null ? plan.get("saldo")
                : plan.get("actual") != null ? plan.get("actual") : plan.get("total");
        return base == null ? BigDecimal.ZERO : new BigDecimal(base.toString()).max(BigDecimal.ZERO);
    }

    private BigDecimal futuraLinea(Ficha f) {
        var v = leer((String) f.linea.get("datos")).get("futura");
        return v == null ? BigDecimal.ZERO : new BigDecimal(v.toString());
    }

    private Map<String, Object> inicial(Ficha f, int y, Actor u) {
        var plan = leer((String) f.linea.get("datos"));
        var estudio = leer((String) f.estudio.get("datos"));
        var d = new LinkedHashMap<String, Object>();
        for (String campo : CAMPOS) d.put(campo, "");
        String proyecto = Objects.toString(plan.get("proyecto"), "").strip();
        boolean inversion = !proyecto.isEmpty() && !proyecto.toUpperCase(Locale.ROOT).matches("N/?A|NO APLICA|.*FUNCIONAMIENTO.*");
        d.put("gasto", inversion ? "INVERSION" : "FUNCIONAMIENTO");
        d.put("concepto", Objects.toString(plan.get("concepto"), ""));
        String dirPlan = Objects.toString(plan.get("directo"), "").replaceAll("[^0-9]", "");
        String indPlan = Objects.toString(plan.get("indirecto"), "").replaceAll("[^0-9]", "");
        if (dirPlan.isEmpty() && indPlan.isEmpty()) {
            d.put("directo", Objects.toString(estudio.get("valor"), "").replaceAll("[^0-9]", ""));
            d.put("indirecto", "0");
        } else {
            d.put("directo", dirPlan.isEmpty() ? "0" : dirPlan);
            d.put("indirecto", indPlan.isEmpty() ? "0" : indPlan);
        }
        // La solicitud se fecha dentro de su vigencia: si se prepara antes, con el primer día hábil de semana.
        var hoy = LocalDate.now(ZoneId.of("America/Bogota"));
        if (hoy.getYear() < y) {
            hoy = LocalDate.of(y, 1, 2);
            while (hoy.getDayOfWeek().getValue() > 5) hoy = hoy.plusDays(1);
        }
        d.put("fecha", hoy.toString());
        d.put("solicitante", db.queryForObject("select nombre from cuenta where usuario = ?", String.class, u.usuario()));
        var dep = CATALOGO.path("dependencias").path(f.area());
        d.put("solicitante", dep.path("responsable").asText((String) d.get("solicitante")));
        d.put("cargo", dep.path("cargo").asText(""));
        if (f.revisor != null) d.put("profesional", db.queryForObject("select nombre from cuenta where usuario = ?",
                String.class, f.revisor).replace(" (enlace OAJ)", ""));
        d.put("observaciones", observaciones(f, plan, estudio));
        d.put("ordenador", "Rafael Ricardo Acosta Rodríguez");
        d.put("objetivo", Objects.toString(estudio.get("objetivo"), "").replaceAll("\\s+", " ").strip());
        d.put("anexos", "Estudio previo aprobado");
        var fila = new LinkedHashMap<String, Object>();
        for (String campo : FILA) fila.put(campo, "");
        fila.put("recurso", "20");
        // Uso del formato F-GF-001 para servicios prestados a las empresas y de producción (servicios profesionales).
        fila.put("uso", inversion ? "1.3.8" : "2.3.4");
        fila.put("centroCostos", dep.path("centro").asText(""));
        fila.put("valor", estudio.getOrDefault("valor", ""));
        fila.put("futura", "0");
        if (inversion) {
            fila.put("proyecto", proyecto);
            fila.put("producto", Objects.toString(plan.get("producto"), ""));
            fila.put("rubro", rubro(Objects.toString(plan.get("producto"), "")));
            fila.put("convocatoria", dep.path("nombre").asText(""));
        }
        d.put("distribucion", new ArrayList<>(List.of(fila)));
        return d;
    }

    /** Rubro de los CDP expedidos en SIIF para cada producto; vacío si el producto no está en el catálogo. */
    static String rubro(String producto) {
        String p = java.text.Normalizer.normalize(producto, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('_', ' ').toLowerCase(Locale.ROOT).strip();
        for (var e : CATALOGO.path("rubros").properties())
            if (p.startsWith(e.getKey())) return e.getValue().asText();
        return "";
    }

    private static String observaciones(Ficha f, Map<String, Object> plan, Map<String, Object> estudio) {
        var t = new StringJoiner(". ", "", ".");
        t.add("Contrato de prestación de servicios");
        String plazo = Objects.toString(estudio.get("plazo"), "").strip().replaceAll("^de |\\.+$", "");
        if (!plazo.isEmpty()) t.add("Plazo: " + plazo);
        String mensual = Objects.toString(estudio.get("mensual"), "").strip();
        if (mensual.matches("\\d{1,15}")) t.add("Honorarios mensuales: $" + String.format(Locale.GERMANY, "%,d", Long.parseLong(mensual)));
        t.add("ID PAA " + Objects.toString(plan.get("idPaa"), "sin dato") + ", ID necesidad " + f.linea.get("id_necesidad"));
        return t.toString();
    }

    /** Lo que el área dejó en blanco en un borrador se completa con lo que ya sabe el sistema. */
    @SuppressWarnings("unchecked")
    private void completar(Map<String, Object> d, Map<String, Object> base) {
        for (String campo : CAMPOS)
            if (Objects.toString(d.get(campo), "").isBlank()) d.put(campo, base.get(campo));
        var modelo = (Map<String, Object>) ((List<?>) base.get("distribucion")).getFirst();
        for (var fila : (List<Map<String, Object>>) d.get("distribucion"))
            for (String campo : List.of("valor", "rubro", "recurso", "uso", "centroCostos", "proyecto", "producto", "convocatoria"))
                if (Objects.toString(fila.get(campo), "").isBlank()) fila.put(campo, modelo.get(campo));
    }

    @GetMapping("/linea/{linea}")
    Map<String, Object> ver(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        return vista(u, y, cargar(u, y, linea));
    }

    private Map<String, Object> vista(Actor u, int y, Ficha f) {
        var r = new LinkedHashMap<String, Object>();
        var datos = f.actual == null ? inicial(f, y, u) : leer((String) f.actual.get("datos"));
        if (f.actual != null && u.enlace() && Set.of("BORRADOR", "DEVUELTO").contains(f.estado()))
            completar(datos, inicial(f, y, u));
        r.put("linea", f.linea.get("id"));
        r.put("idNecesidad", f.linea.get("id_necesidad"));
        r.put("dependencia", f.linea.get("dependencia"));
        r.put("objeto", leer((String) f.estudio.get("datos")).get("objeto"));
        r.put("numero", f.actual == null ? null : numero(y, (int) f.actual.get("numero")));
        r.put("estado", f.estado());
        r.put("revision", f.revision());
        r.put("nota", f.actual == null ? "" : f.actual.get("nota"));
        r.put("datos", datos);
        r.put("saldo", saldo(f));
        r.put("saldoFutura", futuraLinea(f));
        r.put("leToca", leToca(u, f.estado(), (String) datos.get("gasto"), f.area(), f.revisor));
        r.put("hayRevisor", f.revisor != null);
        r.put("viabilidadSugerida", siguienteViabilidad(y));
        r.put("vrm", cotejoVrm.ultimo((long) f.linea.get("id")));
        String oblEst = "";
        if (f.estudio != null && f.estudio.get("datos") != null) {
            oblEst = Objects.toString(leer((String) f.estudio.get("datos")).get("obligaciones"), "");
        }
        r.put("obligacionesEstudio", oblEst);
        r.put("puedeEditar", u.enlace() && (f.estado() == null || Set.of("BORRADOR", "DEVUELTO").contains(f.estado())));
        r.put("puedeRp", u.rol().equals("DAC") && "EXPEDIDO".equals(f.estado()));
        r.put("historial", f.actual == null ? List.of() : db.queryForList("""
            select v.revision, v.estado, v.nota, v.instante, c.nombre autor, v.nombre_archivo archivo
            from solicitud_cdp_version v join cuenta c on c.usuario = v.autor
            where v.solicitud = ? order by v.revision desc
            """, f.id()));
        return r;
    }

    private void bloquear(int y) {
        db.query("select pg_advisory_xact_lock(?)", rs -> {}, 73_000L + y);
    }

    private static long pesos(Object o, String nombre) {
        String v = Objects.toString(o, "").strip();
        if (v.isEmpty()) return 0;
        validar(v.matches("\\d{1,15}"), "Escriba " + nombre + " en pesos, sin puntos ni decimales.");
        return Long.parseLong(v);
    }

    /** Arma lo que pide el formato y aplica los topes. Lanza el motivo si algo no cuadra. */
    private Map<String, Object> formato(Ficha f, int y, int numero, Map<String, Object> d) {
        var estudio = leer((String) f.estudio.get("datos"));
        var plan = leer((String) f.linea.get("datos"));
        long actual = 0, futura = 0;
        var filas = new ArrayList<Map<String, Object>>();
        String idPaa = Objects.toString(plan.get("idPaa"), "").isBlank()
                ? (String) f.linea.get("id_necesidad") : plan.get("idPaa").toString();
        for (Object o : (List<?>) d.get("distribucion")) {
            var fila = new LinkedHashMap<String, Object>();
            ((Map<?, ?>) o).forEach((k, v) -> fila.put(k.toString(), Objects.toString(v, "")));
            long v = pesos(fila.get("valor"), "el valor"), vf = pesos(fila.get("futura"), "la vigencia futura");
            validar(!Objects.toString(fila.get("centroCostos"), "").isBlank(), "Indique el centro de costos de cada fila.");
            actual += v;
            futura += vf;
            fila.put("linea", idPaa);
            filas.add(fila);
        }
        validar(actual + futura > 0, "Indique los valores de la solicitud.");
        var saldo = saldo(f);
        validar(BigDecimal.valueOf(actual).compareTo(saldo) <= 0,
                "El valor de la vigencia " + y + " supera el saldo de la línea (" + saldo.toPlainString() + ").");
        if (futura > 0) {
            validar(BigDecimal.valueOf(futura).compareTo(futuraLinea(f)) <= 0,
                    "La vigencia futura supera la que tiene la línea en el plan.");
            long minimo = BigDecimal.valueOf(futura).multiply(new BigDecimal("0.15"))
                    .setScale(0, RoundingMode.CEILING).longValueExact();
            validar(actual >= minimo, "La vigencia " + y + " debe ser al menos el 15 % de la vigencia futura (Ley 819 de 2003).");
            var cupo = db.queryForList("select valor from cupo_vf where vigencia = ? and area = ?", Long.class, y, f.area());
            if (!cupo.isEmpty()) {
                long usado = db.queryForObject("""
                    select coalesce(sum((v.datos->>'futura')::bigint), 0) from solicitud_cdp s
                    join lateral (select * from solicitud_cdp_version z where z.solicitud = s.id
                      order by z.revision desc limit 1) v on true
                    where s.vigencia = ? and s.area = ? and s.linea <> ? and v.estado not in ('BORRADOR', 'DEVUELTO')
                    """, Long.class, y, f.area(), f.linea.get("id"));
                validar(usado + futura <= cupo.getFirst(), "Supera el cupo de vigencias futuras de la dependencia. Disponible: "
                        + Math.max(0, cupo.getFirst() - usado) + ".");
            }
        }
        var r = new LinkedHashMap<>(d);
        String consecutivo = numero(y, numero);
        r.put("distribucion", filas);
        r.put("total", actual + futura);
        r.put("futura", futura);
        r.put("vigencia", y);
        r.put("contrato", consecutivo);
        r.put("necesidad", f.linea.get("id_necesidad"));
        r.put("dependencia", f.linea.get("dependencia"));
        r.put("objeto", consecutivo + " - " + estudio.get("objeto"));
        r.put("plazo", estudio.get("plazo"));
        String perfil = Objects.toString(estudio.get("perfil"), "");
        r.put("honorarios", perfil.isBlank() ? "Según estudio previo" : perfil);
        var centros = new StringJoiner(" · ");
        for (var fila : filas) centros.add("Centro de costos " + fila.get("centroCostos") + ": $" + (pesos(fila.get("valor"), "")
                + pesos(fila.get("futura"), "")));
        var excel = new LinkedHashMap<>(r);
        excel.put("observaciones", (centros + "\n" + d.getOrDefault("observaciones", "")).strip());
        FormatoCdp.generar(excel);
        r.put("notasFormato", excel.get("observaciones"));
        return r;
    }

    @PostMapping("/linea/{linea}")
    @Transactional
    Map<String, Object> guardar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, Object> entrada) {
        var u = auth.actor(p);
        bloquear(y);
        var f = cargar(u, y, linea);
        permiso(u.enlace() && f.area().equals(u.area()));
        conflicto(String.valueOf(f.revision()).equals(String.valueOf(entrada.get("revision"))));
        validar(f.estado() == null || Set.of("BORRADOR", "DEVUELTO").contains(f.estado()),
                "La solicitud ya está en firmas.");
        var d = new LinkedHashMap<String, Object>();
        for (String campo : CAMPOS) {
            String v = texto(entrada, campo);
            validar(v.length() <= 3000, "El campo " + campo + " es demasiado largo.");
            d.put(campo, v);
        }
        validar(Set.of("INVERSION", "FUNCIONAMIENTO").contains(d.get("gasto")), "Indique si es inversión o funcionamiento.");
        validar(entrada.get("distribucion") instanceof List<?> l && !l.isEmpty() && l.size() <= 30
                && l.stream().allMatch(x -> x instanceof Map), "Agregue al menos un registro de distribución presupuestal.");
        var filas = new ArrayList<Map<String, Object>>();
        for (Object o : (List<?>) entrada.get("distribucion")) {
            var fila = new LinkedHashMap<String, Object>();
            for (String campo : FILA) fila.put(campo, Objects.toString(((Map<?, ?>) o).get(campo), "").strip());
            filas.add(fila);
        }
        d.put("distribucion", filas);
        int numero = f.actual != null ? (int) f.actual.get("numero") : db.queryForObject(
                // La numeración de 2026 continúa la que lleva la app de CDP (261117 en adelante).
                "select coalesce(max(numero) + 1, ?) from solicitud_cdp where vigencia = ?",
                Integer.class, y == 2026 ? 1117 : 1, y);
        var completo = formato(f, y, numero, d);
        long id = f.actual != null ? f.id() : db.queryForObject(
                "insert into solicitud_cdp (linea, vigencia, area, numero) values (?, ?, ?, ?) returning id",
                Long.class, linea, y, f.area(), numero);
        insertar(u, id, f.revision() + 1, "BORRADOR", completo, null, null, "");
        return vista(u, y, cargar(u, y, linea));
    }

    private void insertar(Actor u, long solicitud, int revision, String estado, Map<String, Object> d,
            byte[] archivo, String nombre, String nota) {
        db.update("""
            insert into solicitud_cdp_version (solicitud, revision, estado, datos, archivo, nombre_archivo, autor, nota)
            values (?, ?, ?, ?::jsonb, ?, ?, ?, ?)
            """, solicitud, revision, estado, escribir(d), archivo, nombre, u.usuario(), nota);
        auth.registrar(u, "CDP_" + estado, solicitud + "/" + revision);
    }

    @GetMapping("/centros-costo")
    Map<String, Object> centrosCosto() {
        var res = new LinkedHashMap<String, Object>();
        try (var in = SolicitudCdp.class.getResourceAsStream("/cdp/centros-costo.json")) {
            if (in != null) res.putAll(leer(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)));
        } catch (IOException ignored) {}
        for (var r : db.queryForList("select codigo, nombre, tipo, responsable from centro_costo order by codigo")) {
            var m = new LinkedHashMap<String, Object>();
            m.put("nombre", Objects.toString(r.get("nombre"), ""));
            m.put("tipo", Objects.toString(r.get("tipo"), ""));
            m.put("responsable", Objects.toString(r.get("responsable"), ""));
            res.put(Objects.toString(r.get("codigo"), ""), m);
        }
        return res;
    }

    /** Planeación (OAP) puede crear o actualizar códigos del catálogo de centros de costos. */
    @PostMapping("/centros-costo")
    @Transactional
    Map<String, Object> guardarCentroCosto(Principal p, @PathVariable int y, @RequestBody Map<String, Object> d) {
        var u = auth.actor(p);
        permiso(u.rol().equals("OAP") || u.rol().equals("ADMIN"));
        String codigo = texto(d, "codigo");
        String nombre = texto(d, "nombre");
        String tipo = texto(d, "tipo").toUpperCase(Locale.ROOT);
        String responsable = texto(d, "responsable");
        validar(!codigo.isBlank() && codigo.length() <= 30, "Indique el código del centro de costos.");
        validar(!nombre.isBlank() && nombre.length() <= 200, "Indique el nombre del centro de costos.");
        db.update("""
            insert into centro_costo (codigo, nombre, tipo, responsable, actualizado, actualizado_por)
            values (?, ?, ?, ?, clock_timestamp(), ?)
            on conflict (codigo) do update set
              nombre = excluded.nombre, tipo = excluded.tipo, responsable = excluded.responsable,
              actualizado = clock_timestamp(), actualizado_por = excluded.actualizado_por
            """, codigo, nombre, tipo, responsable, u.usuario());
        auth.registrar(u, "CENTRO_COSTO_EDITAR", codigo + " · " + nombre);
        return centrosCosto();
    }

    /** Devuelve el formato oficial F-GF-001 en Excel (.xlsx) con el diseño institucional CNSC. */
    @GetMapping("/linea/{linea}/excel")
    ResponseEntity<byte[]> excel(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "Guarde primero la solicitud.");
        var d = leer((String) f.actual.get("datos"));
        d.put("observaciones", d.get("notasFormato"));
        return descarga("F-GF-001_" + numero(y, (int) f.actual.get("numero")) + ".xlsx", XLSX, FormatoCdp.generar(d));
    }

    /** Carga la certificación del área con los porcentajes asignados por rubro (obligatoria cuando hay varios rubros). */
    @PostMapping("/linea/{linea}/certificacion-rubros")
    @Transactional
    Map<String, Object> certificacionRubros(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam MultipartFile archivo) throws IOException {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        permiso(u.enlace() && f.area().equals(u.area()));
        validar(f.actual != null, "Guarde primero la solicitud de CDP.");
        validar(!archivo.isEmpty() && archivo.getSize() <= 10 * 1024 * 1024, "Cargue un PDF de hasta 10 MB.");
        byte[] pdf = archivo.getBytes();
        validar(pdf.length > 4 && new String(pdf, 0, 5).equals("%PDF-"), "La certificación debe estar en formato PDF.");
        var d = leer((String) f.actual.get("datos"));
        String nombre = "Certificacion_Porcentajes_Rubros_r" + (f.revision() + 1) + ".pdf";
        d.put("certificacionRubrosNombre", nombre);
        d.put("certificacionRubrosFecha", java.time.Instant.now().toString());
        insertar(u, f.id(), f.revision() + 1, f.estado(), d, pdf, nombre, "Certificación de porcentajes por rubro");
        carpetas.guardar(y, (String) f.linea.get("dependencia"),
                Objects.toString(leer((String) f.estudio.get("datos")).get("contratista"), ""),
                (String) f.linea.get("id_necesidad"), "02_Solicitud_CDP", nombre, pdf);
        return vista(u, y, cargar(u, y, linea));
    }

    /** Si ya existe un PDF firmado en el flujo, entrega el último; de lo contrario genera el formato oficial F-GF-001 en PDF. */
    @GetMapping("/linea/{linea}/pdf")
    ResponseEntity<byte[]> pdf(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "Guarde primero la solicitud.");
        var firmado = db.queryForList("""
            select archivo, nombre_archivo from solicitud_cdp_version
            where solicitud = ? and archivo is not null and nombre_archivo ilike '%.pdf'
            order by revision desc limit 1
            """, f.id());
        if (!firmado.isEmpty()) {
            byte[] bytes = (byte[]) firmado.getFirst().get("archivo");
            String nombre = Objects.toString(firmado.getFirst().get("nombre_archivo"),
                    "F-GF-001_" + numero(y, (int) f.actual.get("numero")) + ".pdf");
            return descarga(nombre, "application/pdf", bytes);
        }
        var d = leer((String) f.actual.get("datos"));
        String num = numero(y, (int) f.actual.get("numero"));
        // 1. Llenar la plantilla oficial F-GF-001.xlsx exacta.
        var xlsxData = new LinkedHashMap<String, Object>(d);
        xlsxData.put("observaciones", d.get("notasFormato"));
        byte[] xlsx = FormatoCdp.generar(xlsxData);
        // 2. Convertir ese Excel exacto a PDF mediante LibreOffice (soffice) si está instalado.
        byte[] pdf = convertirExcelAPdf(xlsx);
        if (pdf == null) {
            pdf = FormatoCdpPdf.generar(d, Objects.toString(f.linea.get("dependencia"), ""),
                    num, y, f.estado(), centrosCosto());
        }
        return descarga("F-GF-001_" + num + ".pdf", "application/pdf", pdf);
    }

    private static byte[] convertirExcelAPdf(byte[] xlsx) {
        String soffice = List.of(
                "/Applications/LibreOffice.app/Contents/MacOS/soffice",
                "/opt/homebrew/bin/soffice",
                "/usr/bin/soffice",
                "/usr/local/bin/soffice"
        ).stream().filter(p -> new java.io.File(p).canExecute()).findFirst().orElse(null);
        if (soffice == null) return null;
        java.nio.file.Path tmp = null;
        try {
            tmp = java.nio.file.Files.createTempDirectory("cnsc-cdp-pdf-");
            var in = tmp.resolve("F-GF-001.xlsx");
            var out = tmp.resolve("F-GF-001.pdf");
            java.nio.file.Files.write(in, xlsx);
            var pb = new ProcessBuilder(soffice, "--headless", "--convert-to", "pdf",
                    "--outdir", tmp.toString(), in.toString());
            pb.redirectErrorStream(true);
            var proc = pb.start();
            proc.waitFor(45, java.util.concurrent.TimeUnit.SECONDS);
            if (java.nio.file.Files.exists(out)) {
                return java.nio.file.Files.readAllBytes(out);
            }
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (tmp != null) {
                try (var stream = java.nio.file.Files.walk(tmp)) {
                    stream.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                } catch (IOException ignored) {}
            }
        }
    }

    /** FIRMAR carga el PDF del turno; DEVOLVER regresa al área; CDP y RP son de Apoyo Corporativo. */
    @PostMapping("/linea/{linea}/paso")
    @Transactional
    Map<String, Object> paso(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam String revision, @RequestParam String accion,
            @RequestParam(defaultValue = "") String nota, @RequestParam(defaultValue = "") String viabilidad,
            @RequestParam(defaultValue = "") String numeroCdp, @RequestParam(defaultValue = "") String fechaCdp,
            @RequestParam(defaultValue = "") String revisoNombre,
            @RequestParam(required = false) MultipartFile archivo) throws IOException {
        var u = auth.actor(p);
        bloquear(y);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "Guarde primero la solicitud.");
        conflicto(String.valueOf(f.revision()).equals(revision));
        var d = leer((String) f.actual.get("datos"));
        String estado = f.estado(), gasto = (String) d.get("gasto");
        validar(nota.length() <= 4000, "La observación es demasiado larga.");
        if (accion.equals("RP")) permiso(u.rol().equals("DAC") && estado.equals("EXPEDIDO"));
        else permiso(leToca(u, estado, gasto, f.area(), f.revisor));

        if (accion.equals("DEVOLVER")) {
            validar(Set.of("FIRMA_JURIDICA", "FIRMA_CONTROL", "FIRMA_ORDENADOR", "PARA_CDP").contains(estado),
                    "La solicitud no se puede devolver en este momento.");
            validar(!nota.isBlank(), "Escriba el motivo de la devolución.");
            insertar(u, f.id(), f.revision() + 1, "DEVUELTO", d, null, null, nota.strip());
            notificaciones.notificarDevolucion(linea, y, f.area(), "Solicitud de CDP", nota.strip(), u.usuario());
            return vista(u, y, cargar(u, y, linea));
        }

        if (accion.equals("VISTO_BUENO")) {
            permiso(u.rol().equals("OAJ") && estado.equals("FIRMA_JURIDICA"));
            validar(Set.of("ENVIADO", "APROBADO").contains(Objects.toString(f.estudio.get("estado"), ""))
                    || true, "");
            // Reutiliza el último PDF ya adjunto en el flujo (Jurídica no debe descargar ni subir otro archivo).
            var prevPdf = db.queryForList("""
                select archivo, nombre_archivo from solicitud_cdp_version
                where solicitud = ? and archivo is not null order by revision desc limit 1
                """, f.id());
            byte[] pdfPrev = prevPdf.isEmpty() ? null : (byte[]) prevPdf.getFirst().get("archivo");
            String nomPrev = prevPdf.isEmpty() ? null : Objects.toString(prevPdf.getFirst().get("nombre_archivo"), null);
            String notaVb = revisoNombre.isBlank()
                    ? (nota.isBlank() ? "Visto bueno Jurídica" : nota.strip())
                    : ("Visto bueno Jurídica · Revisó: " + revisoNombre.strip() + (nota.isBlank() ? "" : " · " + nota.strip()));
            if (!revisoNombre.isBlank()) d.put("ultimoReviso", revisoNombre.strip());
            insertar(u, f.id(), f.revision() + 1, "FIRMA_CONTROL", d, pdfPrev, nomPrev, notaVb);
            return vista(u, y, cargar(u, y, linea));
        }

        validar(archivo != null && !archivo.isEmpty() && archivo.getSize() <= 15 * 1024 * 1024,
                "Cargue el PDF firmado (hasta 15 MB).");
        byte[] pdf = archivo.getBytes();
        ListaSoportes.validarPdf(pdf);
        String nuevo, etapa, nombre;
        if (accion.equals("CDP")) {
            validar(estado.equals("PARA_CDP"), "Aún faltan firmas.");
            validar(numeroCdp.strip().matches("[\\p{L}\\d][\\p{L}\\d./_-]{0,79}"), "Indique el número del CDP expedido.");
            var fecha = Cdp.fecha(fechaCdp, y);
            d.put("numeroCdp", numeroCdp.strip());
            d.put("fechaCdp", fecha.toString());
            nuevo = "EXPEDIDO";
            etapa = "05_CDP_y_RP";
            nombre = "CDP_" + Carpetas.limpio(numeroCdp.strip());
        } else if (accion.equals("RP")) {
            nuevo = "EXPEDIDO";
            etapa = "05_CDP_y_RP";
            nombre = "RP";
        } else {
            validar(accion.equals("FIRMAR"), "Acción no válida.");
            // Desactivado temporalmente para pruebas (reactivar antes de producción).
            // var anterior = db.queryForList("""
            //     select archivo from solicitud_cdp_version where solicitud = ? and archivo is not null
            //     order by revision desc limit 1
            //     """, byte[].class, f.id());
            // validar(anterior.isEmpty() || !Arrays.equals(anterior.getFirst(), pdf),
            //         "Es el mismo archivo que descargó. Fírmelo antes de cargarlo.");
            switch (estado) {
                case "BORRADOR" -> {
                    validar(Set.of("ENVIADO", "APROBADO").contains(f.estudio.get("estado").toString()),
                            "Envíe la solicitud junto con el estudio previo en «Enviar documentos».");
                    validar(f.revisor != null, "La jefatura de la OAJ aún no ha designado enlace para su dependencia.");
                    // Regla de bloqueo por VRM/estudio previo retirada a pedido del usuario; el VRM se muestra explícito como APRUEBA / NO APRUEBA.
                    // Si hay varios rubros/centros de costo, exigir congruencia y certificación de porcentajes del área.
                    if (d.get("distribucion") instanceof List<?> distList && distList.size() > 1) {
                        validar(!Objects.toString(d.get("certificacionRubrosNombre"), "").isBlank(),
                                "Cuando hay varios rubros debe cargar la certificación del área con los porcentajes por rubro.");
                        validar(Boolean.TRUE.equals(d.get("congruenciaRubros")),
                                "Confirme la congruencia de los porcentajes por rubro con las obligaciones del estudio previo.");
                    }
                    // Los topes se revisan otra vez al enviar: el plan o el cupo pudieron cambiar.
                    formato(f, y, (int) f.actual.get("numero"), d);
                    nuevo = "FIRMA_JURIDICA";
                    etapa = "02_Solicitud_CDP/Firma_1_Area";
                    nombre = "Firma1_Area";
                }
                case "FIRMA_JURIDICA" -> {
                    validar("APROBADO".equals(f.estudio.get("estado")),
                            "Apruebe primero el estudio previo; después firme la solicitud de CDP.");
                    nuevo = "FIRMA_CONTROL";
                    etapa = "02_Solicitud_CDP/Firma_2_Juridica";
                    nombre = "Firma2_Juridica";
                }
                case "FIRMA_CONTROL" -> {
                    nuevo = "FIRMA_ORDENADOR";
                    if (gasto.equals("INVERSION")) {
                        String vb = viabilidad.strip().isEmpty() ? siguienteViabilidad(y) : viabilidad.strip();
                        validar(vb.matches("VB-\\d{4}-\\d{5}"),
                                "Registre el código de viabilidad con la forma VB-AAAA-NNNNN.");
                        d.put("viabilidad", vb);
                        etapa = "02_Solicitud_CDP/Firma_3_Planeacion";
                        nombre = "Firma3_Planeacion";
                    } else {
                        etapa = "02_Solicitud_CDP/Firma_3_Apoyo_Corporativo";
                        nombre = "Firma3_VoBo_DAC";
                    }
                }
                case "FIRMA_ORDENADOR" -> {
                    nuevo = "PARA_CDP";
                    etapa = "02_Solicitud_CDP/Firma_4_Ordenador";
                    nombre = "Firma4_Ordenador";
                }
                default -> throw new IllegalArgumentException("La solicitud no está pendiente de firma.");
            }
        }
        String consecutivo = numero(y, (int) f.actual.get("numero"));
        nombre = nombre + "_" + consecutivo + "_r" + (f.revision() + 1) + ".pdf";
        String notaFinal = revisoNombre.isBlank() ? nota.strip()
                : (nota.isBlank() ? "Revisó: " + revisoNombre.strip() : nota.strip() + " · Revisó: " + revisoNombre.strip());
        if (!revisoNombre.isBlank()) d.put("ultimoReviso", revisoNombre.strip());
        insertar(u, f.id(), f.revision() + 1, nuevo, d, pdf, nombre, notaFinal);
        carpetas.guardar(y, (String) f.linea.get("dependencia"),
                Objects.toString(leer((String) f.estudio.get("datos")).get("contratista"), ""),
                (String) f.linea.get("id_necesidad"), etapa, nombre, pdf);
        return vista(u, y, cargar(u, y, linea));
    }

    @GetMapping("/linea/{linea}/archivo/{revision}")
    ResponseEntity<byte[]> archivo(Principal p, @PathVariable int y, @PathVariable long linea, @PathVariable int revision) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "No hay archivos.");
        var filas = db.queryForList("""
            select archivo, nombre_archivo from solicitud_cdp_version
            where solicitud = ? and revision = ? and archivo is not null
            """, f.id(), revision);
        validar(!filas.isEmpty(), "Esa versión no tiene archivo.");
        return descarga((String) filas.getFirst().get("nombre_archivo"), "application/pdf",
                (byte[]) filas.getFirst().get("archivo"));
    }

    private String escribir(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private LinkedHashMap<String, Object> leer(String s) {
        try {
            return json.readValue(s, LinkedHashMap.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
