package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.sha;
import static co.gov.cnsc.gestor.Presupuesto.descarga;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.Principal;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * Soportes del contratista (P-GC-004, n.º 1 a 14). El contratista entra sin cuenta, con el código que le da el área,
 * y solo ve su propia lista. El área y Jurídica ven la carpeta completa de cada contratista y revisan cada soporte.
 */
@RestController
class PortalContratista {
    private static final String SESION = "portalLinea";
    private static final String LETRAS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final Set<String> CONDICIONALES = Set.of("03");
    private static final Set<String> EXCLUIDOS = Set.of("01", "02", "05");

    private final JdbcTemplate db;
    private final Gestor auth;
    private final Carpetas carpetas;
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    private final SecureRandom azar = new SecureRandom();
    private final Deque<Long> fallos = new ArrayDeque<>();

    PortalContratista(JdbcTemplate db, Gestor auth, Carpetas carpetas, com.fasterxml.jackson.databind.ObjectMapper json) {
        this.db = db;
        this.auth = auth;
        this.carpetas = carpetas;
        this.json = json;
    }

    private record Linea(long id, int vigencia, String area, String dependencia, String idNecesidad, String nombre,
            String objeto) {}

    private static final String LINEAS = """
        select l.id, l.vigencia, l.area, a.nombre dependencia, l.id_necesidad,
          coalesce(nullif(e.datos->>'contratista', ''), l.datos->>'contratista', '') nombre,
          coalesce(nullif(e.datos->>'objeto', ''), l.datos->>'objeto', '') objeto
        from linea_plan l join area a on a.codigo = l.area
        left join lateral (select z.datos from estudio_plan p join estudio_plan_version z on z.estudio = p.id
          where p.linea = l.id order by z.revision desc limit 1) e on true
        """;

    private List<Linea> lineas(String condicion, Object... datos) {
        return db.query(LINEAS + condicion, (r, n) -> new Linea(r.getLong("id"), r.getInt("vigencia"), r.getString("area"),
                r.getString("dependencia"), r.getString("id_necesidad"), r.getString("nombre"), r.getString("objeto")), datos);
    }

    /* ---------- Contratista ---------- */

    @PostMapping("/api/portal/ingreso")
    void ingresar(HttpServletRequest q, @RequestBody Map<String, String> d) {
        long ahora = System.currentTimeMillis();
        synchronized (fallos) {
            while (!fallos.isEmpty() && ahora - fallos.peekFirst() > 600_000) fallos.removeFirst();
            validar(fallos.size() < 30, "Demasiados intentos. Espere unos minutos.");
        }
        var filas = db.queryForList("select linea from acceso_contratista where huella = ?", Long.class,
                huella(d.get("codigo")));
        if (filas.isEmpty()) {
            synchronized (fallos) {
                fallos.add(ahora);
            }
            validar(false, "Código no válido. Pídalo de nuevo a la dependencia que lo está contratando.");
        }
        q.getSession();
        q.changeSessionId();
        q.getSession().setAttribute(SESION, filas.getFirst());
    }

    @PostMapping("/api/portal/salir")
    void salir(HttpServletRequest q) {
        var s = q.getSession(false);
        if (s != null) s.removeAttribute(SESION);
    }

    /** La línea del código con el que se entró. Si el área genera otro código, hay que volver a ingresar. */
    private Linea propia(HttpServletRequest q) {
        var s = q.getSession(false);
        permiso(s != null && s.getAttribute(SESION) != null);
        var l = lineas("where l.id = ? and exists (select 1 from acceso_contratista c where c.linea = l.id)",
                s.getAttribute(SESION));
        permiso(!l.isEmpty());
        return l.getFirst();
    }

    @GetMapping("/api/portal")
    Map<String, Object> portal(HttpServletRequest q) {
        return ficha(propia(q));
    }

    @PostMapping("/api/portal/archivo/{codigo}")
    @Transactional
    Map<String, Object> cargar(HttpServletRequest q, @PathVariable String codigo, @RequestParam MultipartFile archivo,
            @RequestParam(defaultValue = "false") boolean confirmo) throws IOException {
        var l = propia(q);
        subir(l, codigo, archivo, confirmo, "contratista");
        return ficha(l);
    }

    @GetMapping("/api/portal/archivo/{codigo}")
    ResponseEntity<byte[]> mio(HttpServletRequest q, @PathVariable String codigo) {
        return ultimo(propia(q), codigo);
    }

    @PostMapping("/api/portal/datos")
    @Transactional
    Map<String, Object> guardarDatos(HttpServletRequest q, @RequestBody Map<String, Object> d) throws IOException {
        var l = propia(q);
        String cedula = Objects.toString(d.get("cedula"), "").replaceAll("[^0-9]", "");
        String estudios = json.writeValueAsString(d.getOrDefault("estudios", List.of()));
        String experiencias = json.writeValueAsString(d.getOrDefault("experiencias", List.of()));
        String examenMedico = json.writeValueAsString(d.getOrDefault("examenMedico", Map.of()));
        db.update("""
            insert into contratista_detalle (linea, cedula, estudios, experiencias, examen_medico, actualizado)
            values (?, ?, ?::jsonb, ?::jsonb, ?::jsonb, clock_timestamp())
            on conflict (linea) do update set
              cedula = case when excluded.cedula <> '' then excluded.cedula else contratista_detalle.cedula end,
              estudios = excluded.estudios,
              experiencias = excluded.experiencias,
              examen_medico = excluded.examen_medico,
              actualizado = clock_timestamp()
            """, l.id(), cedula, estudios, experiencias, examenMedico);
        return ficha(l);
    }

    @PostMapping("/api/portal/enviar")
    @Transactional
    Map<String, Object> enviarConJuramento(HttpServletRequest q, @RequestBody Map<String, Object> d) {
        var l = propia(q);
        boolean juramento = Boolean.TRUE.equals(d.get("juramento"));
        validar(juramento, "Debe aceptar la declaración bajo juramento antes de enviar sus documentos.");
        db.update("""
            insert into contratista_detalle (linea, juramento_enviado, juramento_instante, actualizado)
            values (?, true, clock_timestamp(), clock_timestamp())
            on conflict (linea) do update set
              juramento_enviado = true, juramento_instante = clock_timestamp(), actualizado = clock_timestamp()
            """, l.id());
        return ficha(l);
    }

    /* ---------- Área, Jurídica y Secretaría General ---------- */

    private boolean puede(Gestor.Actor u, Linea l) {
        return switch (u.rol()) {
            case "ENLACE" -> l.area().equals(u.area());
            case "SG", "JEFEOAJ" -> true;
            case "OAJ" -> !db.queryForList("select 1 from enlace_juridico where vigencia = ? and area = ? and usuario = ?",
                    l.vigencia(), l.area(), u.usuario()).isEmpty();
            default -> false;
        };
    }

    private Linea ver(Gestor.Actor u, int y, long linea) {
        var l = lineas("where l.id = ? and l.vigencia = ?", linea, y);
        permiso(!l.isEmpty() && puede(u, l.getFirst()));
        return l.getFirst();
    }

    @GetMapping("/api/{y}/carpetas")
    List<Map<String, Object>> lista(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        permiso(Set.of("ENLACE", "OAJ", "JEFEOAJ", "SG").contains(u.rol()));
        String con = u.enlace() ? "" : """
             and (e.datos is not null or exists (select 1 from acceso_contratista c where c.linea = l.id)
               or exists (select 1 from soporte_contratista s where s.linea = l.id))""";
        var r = new ArrayList<Map<String, Object>>();
        for (var l : lineas("where l.vigencia = ?" + " " + con + " order by a.codigo, l.id_necesidad", y)) {
            if (!puede(u, l)) continue;
            var items = items(l);
            var f = new LinkedHashMap<String, Object>();
            f.put("linea", l.id());
            f.put("idNecesidad", l.idNecesidad());
            f.put("dependencia", l.dependencia());
            f.put("nombre", l.nombre());
            f.put("listos", items.stream().filter(PortalContratista::listo).count());
            f.put("total", items.stream().filter(i -> !(boolean) i.get("opcional")).count());
            f.put("porRevisar", items.stream().filter(i -> i.get("estado").equals("CARGADO")).count());
            var c = cierre(l.id());
            f.put("cerrado", c != null);
            f.put("radicado", c == null ? "" : c.get("radicado"));
            r.add(f);
        }
        return r;
    }

    @GetMapping("/api/{y}/carpetas/{linea}")
    Map<String, Object> carpeta(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var l = ver(u, y, linea);
        carpetas.preparar(y, l.dependencia(), l.nombre(), l.idNecesidad());
        var r = ficha(l);
        r.put("archivos", carpetas.listar(y, l.dependencia(), l.idNecesidad()).keySet());
        r.put("etapas", Carpetas.ETAPAS);
        r.put("puedeRevisar", u.enlace() || u.rol().equals("OAJ"));
        r.put("puedeCerrar", Set.of("OAJ", "JEFEOAJ").contains(u.rol()));
        r.put("puedeDarAcceso", u.enlace());
        return r;
    }

    @PostMapping("/api/{y}/carpetas/{linea}/cerrar")
    @Transactional
    Map<String, Object> cerrar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, String> d) {
        var u = auth.actor(p);
        var l = ver(u, y, linea);
        permiso(Set.of("OAJ", "JEFEOAJ").contains(u.rol()));
        validar(cierre(l.id()) == null, "Este proceso ya fue radicado y cerrado.");
        String radicado = Objects.toString(d.get("radicado"), "").strip();
        String nota = Objects.toString(d.get("nota"), "").strip();
        validar(!radicado.isBlank(), "Indique el número de radicado jurídico para cerrar el proceso.");
        validar(radicado.length() <= 100 && nota.length() <= 2000, "Texto demasiado largo.");
        db.update("""
            insert into cierre_proceso (linea, vigencia, radicado, nota, autor)
            values (?, ?, ?, ?, ?)
            """, l.id(), y, radicado, nota, u.usuario());
        auth.registrar(u, "CERRAR_PROCESO_OAJ", linea + " · radicado " + radicado);
        return carpeta(p, y, linea);
    }

    @PostMapping("/api/{y}/carpetas/{linea}/codigo")
    @Transactional
    Map<String, String> codigo(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var l = ver(u, y, linea);
        permiso(u.enlace());
        var c = new StringBuilder();
        for (int i = 0; i < 10; i++) c.append(LETRAS.charAt(azar.nextInt(LETRAS.length())));
        String codigo = c.substring(0, 5) + "-" + c.substring(5);
        db.update("""
            insert into acceso_contratista (linea, huella, creado_por) values (?, ?, ?)
            on conflict (linea) do update set huella = excluded.huella, creado_por = excluded.creado_por,
              instante = clock_timestamp()
            """, linea, huella(codigo), u.usuario());
        carpetas.preparar(y, l.dependencia(), l.nombre(), l.idNecesidad());
        auth.registrar(u, "ACCESO_CONTRATISTA", String.valueOf(linea));
        return Map.of("codigo", codigo);
    }

    @PostMapping("/api/{y}/carpetas/{linea}/revisar")
    @Transactional
    Map<String, Object> revisar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, String> d) {
        var u = auth.actor(p);
        var l = ver(u, y, linea);
        permiso(u.enlace() || u.rol().equals("OAJ"));
        String codigo = Objects.toString(d.get("codigo"), ""), accion = Objects.toString(d.get("accion"), "");
        String nota = Objects.toString(d.get("nota"), "").strip();
        var item = item(l, codigo);
        if (accion.equals("NO_APLICA")) {
            validar(CONDICIONALES.contains(codigo) && !nota.isBlank(), "Indique por qué este soporte no aplica.");
        } else {
            validar(Set.of("VALIDADO", "DEVUELTO").contains(accion) && item.get("estado").equals("CARGADO"),
                    "Solo se revisa un documento recién cargado.");
            validar(!accion.equals("DEVUELTO") || !nota.isBlank(), "Escriba qué debe corregir.");
        }
        validar(nota.length() <= 2000, "La observación es demasiado larga.");
        db.update("insert into soporte_contratista (linea, codigo, accion, nota, autor) values (?, ?, ?, ?, ?)",
                linea, codigo, accion, nota, u.usuario());
        auth.registrar(u, "SOPORTE_" + accion, linea + "/" + codigo);
        return carpeta(p, y, linea);
    }

    @GetMapping("/api/{y}/carpetas/{linea}/archivo")
    ResponseEntity<byte[]> archivo(Principal p, @PathVariable int y, @PathVariable long linea, @RequestParam String ruta)
            throws IOException {
        var l = ver(auth.actor(p), y, linea);
        // Solo se entregan rutas que salen del propio listado de la carpeta.
        var a = carpetas.listar(y, l.dependencia(), l.idNecesidad()).get(ruta);
        validar(a != null, "No existe ese archivo en la carpeta.");
        String nombre = a.getFileName().toString();
        String tipo = nombre.endsWith(".pdf") ? "application/pdf" : "application/octet-stream";
        return descarga(nombre, tipo, Files.readAllBytes(a));
    }

    /* ---------- Lista ---------- */

    private static boolean listo(Map<String, Object> i) {
        return !(boolean) i.get("opcional")
                && Set.of("CARGADO", "VALIDADO", "NO_APLICA", "EN_SISTEMA").contains((String) i.get("estado"));
    }

    private Map<String, Object> cierre(long linea) {
        var f = db.queryForList("""
            select c.radicado, c.nota, c.autor, c.instante, n.nombre autor_nombre
            from cierre_proceso c left join cuenta n on n.usuario = c.autor
            where c.linea = ?
            """, linea);
        return f.isEmpty() ? null : f.getFirst();
    }

    private Map<String, Object> detalle(long linea) {
        var f = db.queryForList("""
            select cedula, estudios::text, experiencias::text, examen_medico::text,
              juramento_enviado, juramento_instante
            from contratista_detalle where linea = ?
            """, linea);
        var d = new LinkedHashMap<String, Object>();
        if (f.isEmpty()) {
            var cLine = db.queryForList("select coalesce(datos->>'cedula','') from linea_plan where id = ?", String.class, linea);
            d.put("cedula", cLine.isEmpty() ? "" : cLine.getFirst());
            d.put("estudios", List.of());
            d.put("experiencias", List.of());
            d.put("examenMedico", Map.of());
            d.put("juramentoEnviado", false);
            d.put("juramentoInstante", null);
            return d;
        }
        var row = f.getFirst();
        d.put("cedula", Objects.toString(row.get("cedula"), ""));
        try {
            d.put("estudios", json.readValue(Objects.toString(row.get("estudios"), "[]"), List.class));
            d.put("experiencias", json.readValue(Objects.toString(row.get("experiencias"), "[]"), List.class));
            d.put("examenMedico", json.readValue(Objects.toString(row.get("examen_medico"), "{}"), Map.class));
        } catch (IOException e) {
            d.put("estudios", List.of());
            d.put("experiencias", List.of());
            d.put("examenMedico", Map.of());
        }
        d.put("juramentoEnviado", Boolean.TRUE.equals(row.get("juramento_enviado")));
        d.put("juramentoInstante", row.get("juramento_instante"));
        return d;
    }

    private Map<String, Object> ficha(Linea l) {
        var r = new LinkedHashMap<String, Object>();
        r.put("idNecesidad", l.idNecesidad());
        r.put("dependencia", l.dependencia());
        r.put("nombre", l.nombre());
        r.put("objeto", l.objeto());
        r.put("vigencia", l.vigencia());
        var items = items(l);
        r.put("items", items);
        var det = detalle(l.id());
        r.put("detalle", det);
        var c = cierre(l.id());
        r.put("cierre", c);
        r.put("cerrado", c != null);
        // Barra de progreso del proceso completo (desde estudio hasta cierre OAJ).
        String est = estado("estudio_plan d join estudio_plan_version v on v.estudio = d.id", l.id());
        String cdp = estado("solicitud_cdp d join solicitud_cdp_version v on v.solicitud = d.id", l.id());
        String eva = estado("evaluacion_plan d join evaluacion_plan_version v on v.evaluacion = d.id", l.id());
        long obligatorios = items.stream().filter(i -> !(boolean) i.get("opcional")).count();
        long listos = items.stream().filter(PortalContratista::listo).count();
        var progreso = List.of(
            Map.of("etapa", "Estudio previo", "estado", est.equals("APROBADO") ? "LISTO" : est.equals("ENVIADO") ? "EN_CURSO" : "PENDIENTE"),
            Map.of("etapa", "Solicitud de CDP", "estado", cdp.equals("EXPEDIDO") ? "LISTO" : !cdp.isEmpty() && !cdp.equals("BORRADOR") ? "EN_CURSO" : "PENDIENTE"),
            Map.of("etapa", "Evaluación de experiencia", "estado", eva.equals("CERTIFICADA") ? "LISTO" : eva.equals("FIRMADA") ? "EN_CURSO" : "PENDIENTE"),
            Map.of("etapa", "Documentos contratista", "estado", Boolean.TRUE.equals(det.get("juramentoEnviado")) && listos >= obligatorios ? "LISTO" : listos > 0 ? "EN_CURSO" : "PENDIENTE"),
            Map.of("etapa", "Radicación y cierre OAJ", "estado", c != null ? "LISTO" : "PENDIENTE")
        );
        r.put("progreso", progreso);
        return r;
    }

    private Map<String, Object> item(Linea l, String codigo) {
        var i = items(l).stream().filter(x -> x.get("codigo").equals(codigo)).findFirst();
        validar(i.isPresent(), "Ese documento no está en la lista.");
        return i.get();
    }

    /** Los documentos que la entidad ya produjo dentro del sistema no hay que volver a cargarlos. */
    private Set<String> enSistema(long linea) {
        var r = new HashSet<String>();
        String estudio = estado("estudio_plan d join estudio_plan_version v on v.estudio = d.id", linea);
        String cdp = estado("solicitud_cdp d join solicitud_cdp_version v on v.solicitud = d.id", linea);
        String evaluacion = estado("evaluacion_plan d join evaluacion_plan_version v on v.evaluacion = d.id", linea);
        if (Set.of("ENVIADO", "APROBADO").contains(estudio)) r.add("04");
        if (Set.of("FIRMA_JURIDICA", "FIRMA_CONTROL", "FIRMA_ORDENADOR", "PARA_CDP", "EXPEDIDO").contains(cdp)) r.add("06");
        if (cdp.equals("EXPEDIDO")) r.add("07");
        if (Set.of("FIRMADA", "CERTIFICADA").contains(evaluacion)) r.add("08");
        if (evaluacion.equals("CERTIFICADA")) r.add("09");
        return r;
    }

    private String estado(String tablas, long linea) {
        var f = db.queryForList("select v.estado from " + tablas + " where d.linea = ? order by v.revision desc limit 1",
                String.class, linea);
        return f.isEmpty() ? "" : f.getFirst();
    }

    private List<Map<String, Object>> items(Linea l) {
        var eventos = new HashMap<String, Map<String, Object>>();
        var archivos = new HashMap<String, String>();
        for (var e : db.queryForList("""
                select codigo, accion, nombre_archivo, nota, instante from soporte_contratista where linea = ? order by id
                """, l.id())) {
            eventos.put((String) e.get("codigo"), e);
            if (e.get("nombre_archivo") != null) archivos.put((String) e.get("codigo"), (String) e.get("nombre_archivo"));
        }
        var sistema = enSistema(l.id());
        var r = new ArrayList<Map<String, Object>>();
        for (var def : ListaSoportes.catalogo()) {
            String codigo = (String) def.get("codigo");
            if (!codigo.matches("\\d\\d|COMP_.*") || EXCLUIDOS.contains(codigo)) continue;
            var e = eventos.get(codigo);
            String estado = e == null ? sistema.contains(codigo) ? "EN_SISTEMA" : "PENDIENTE"
                    : e.get("accion").equals("ARCHIVO") ? "CARGADO" : (String) e.get("accion");
            var i = new LinkedHashMap<String, Object>();
            i.put("codigo", codigo);
            i.put("titulo", def.get("titulo"));
            i.put("opcional", def.get("opcional"));
            i.put("siAplica", CONDICIONALES.contains(codigo));
            i.put("estado", estado);
            i.put("nota", e == null ? "" : e.get("nota"));
            i.put("instante", e == null ? null : e.get("instante"));
            i.put("archivo", archivos.get(codigo));
            r.add(i);
        }
        return r;
    }

    private void subir(Linea l, String codigo, MultipartFile archivo, boolean confirmo, String autor) throws IOException {
        db.query("select pg_advisory_xact_lock(?)", rs -> {}, 76_000_000_000L + l.id());
        var i = item(l, codigo);
        validar(confirmo, "Confirme que es el documento correcto, completo y legible.");
        validar(!Set.of("VALIDADO", "EN_SISTEMA").contains((String) i.get("estado")),
                "Este documento ya está aprobado o ya lo tiene la entidad.");
        validar(!archivo.isEmpty() && archivo.getSize() <= 15 * 1024 * 1024, "Cargue un PDF de hasta 15 MB.");
        byte[] pdf = archivo.getBytes();
        ListaSoportes.validarPdf(pdf);
        String titulo = Carpetas.limpio(((String) i.get("titulo")).replaceAll(" · .*", "")).replace(' ', '_');
        int version = 1 + db.queryForObject("""
            select count(*) from soporte_contratista where linea = ? and codigo = ? and accion = 'ARCHIVO'
            """, Integer.class, l.id(), codigo);
        String nombre = codigo + "_" + (titulo.length() > 40 ? titulo.substring(0, 40) : titulo) + "_v" + version + ".pdf";
        db.update("""
            insert into soporte_contratista (linea, codigo, accion, nombre_archivo, archivo, autor)
            values (?, ?, 'ARCHIVO', ?, ?, ?)
            """, l.id(), codigo, nombre, pdf, autor);
        carpetas.guardar(l.vigencia(), l.dependencia(), l.nombre(), l.idNecesidad(), "06_Soportes_Contratista", nombre, pdf);
    }

    private ResponseEntity<byte[]> ultimo(Linea l, String codigo) {
        var f = db.queryForList("""
            select nombre_archivo, archivo from soporte_contratista
            where linea = ? and codigo = ? and accion = 'ARCHIVO' order by id desc limit 1
            """, l.id(), codigo);
        validar(!f.isEmpty(), "No ha cargado ese documento.");
        return descarga((String) f.getFirst().get("nombre_archivo"), "application/pdf", (byte[]) f.getFirst().get("archivo"));
    }

    private static String huella(String codigo) {
        String limpio = Objects.toString(codigo, "").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return sha(limpio.getBytes(StandardCharsets.UTF_8));
    }
}
