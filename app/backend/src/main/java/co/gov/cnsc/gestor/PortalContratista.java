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
    private final CotejoVrmService cotejoVrm;
    private final NotificacionesService notificaciones;
    private final SecureRandom azar = new SecureRandom();
    private final Deque<Long> fallos = new ArrayDeque<>();

    PortalContratista(JdbcTemplate db, Gestor auth, Carpetas carpetas,
            com.fasterxml.jackson.databind.ObjectMapper json, CotejoVrmService cotejoVrm,
            NotificacionesService notificaciones) {
        this.db = db;
        this.auth = auth;
        this.carpetas = carpetas;
        this.json = json;
        this.cotejoVrm = cotejoVrm;
        this.notificaciones = notificaciones;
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
        String datosArl = json.writeValueAsString(d.getOrDefault("datosArl", Map.of()));
        boolean datosAceptados = Boolean.TRUE.equals(d.get("datosPersonalesAceptados"));
        String tipoVinculacion = Objects.toString(d.get("tipoVinculacion"), "").strip().toUpperCase(Locale.ROOT);
        if (!Set.of("", "NUEVO", "CONTINUIDAD", "ADICION", "PRORROGA").contains(tipoVinculacion)) tipoVinculacion = "";
        String discapacidad = Objects.toString(d.get("personaDiscapacidad"), "").strip().toUpperCase(Locale.ROOT);
        if (!Set.of("", "SI", "NO", "PREFIERE_NO_RESPONDER").contains(discapacidad)) discapacidad = "";
        String discapacidadDetalle = Objects.toString(d.get("discapacidadDetalle"), "").strip();
        String inhabilidad = Objects.toString(d.get("tieneInhabilidad"), "").strip().toUpperCase(Locale.ROOT);
        if (!Set.of("", "SI", "NO").contains(inhabilidad)) inhabilidad = "";
        String inhabilidadDetalle = Objects.toString(d.get("inhabilidadDetalle"), "").strip();
        db.update("""
            insert into contratista_detalle (linea, cedula, estudios, experiencias, examen_medico, datos_arl,
              datos_personales_aceptados, datos_personales_instante, tipo_vinculacion,
              persona_discapacidad, discapacidad_detalle, tiene_inhabilidad, inhabilidad_detalle, actualizado)
            values (?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?::jsonb,
              ?, case when ? then clock_timestamp() else null end, ?,
              ?, ?, ?, ?, clock_timestamp())
            on conflict (linea) do update set
              cedula = case when excluded.cedula <> '' then excluded.cedula else contratista_detalle.cedula end,
              estudios = excluded.estudios,
              experiencias = excluded.experiencias,
              examen_medico = excluded.examen_medico,
              datos_arl = excluded.datos_arl,
              datos_personales_aceptados = excluded.datos_personales_aceptados,
              datos_personales_instante = case
                when excluded.datos_personales_aceptados and not contratista_detalle.datos_personales_aceptados then clock_timestamp()
                when not excluded.datos_personales_aceptados then null
                else contratista_detalle.datos_personales_instante end,
              tipo_vinculacion = excluded.tipo_vinculacion,
              persona_discapacidad = excluded.persona_discapacidad,
              discapacidad_detalle = excluded.discapacidad_detalle,
              tiene_inhabilidad = excluded.tiene_inhabilidad,
              inhabilidad_detalle = excluded.inhabilidad_detalle,
              actualizado = clock_timestamp()
            """, l.id(), cedula, estudios, experiencias, examenMedico, datosArl,
                datosAceptados, datosAceptados, tipoVinculacion,
                discapacidad, discapacidadDetalle, inhabilidad, inhabilidadDetalle);
        return ficha(l);
    }

    @PostMapping("/api/portal/enviar")
    @Transactional
    Map<String, Object> enviarConJuramento(HttpServletRequest q, @RequestBody Map<String, Object> d) {
        var l = propia(q);
        boolean juramento = Boolean.TRUE.equals(d.get("juramento"));
        validar(juramento, "Debe aceptar la declaración bajo juramento antes de enviar sus documentos.");
        var det = detalle(l.id());
        validar(Boolean.TRUE.equals(det.get("datosPersonalesAceptados")),
                "Debe aceptar la autorización de tratamiento de datos personales antes de enviar sus documentos.");
        db.update("""
            insert into contratista_detalle (linea, juramento_enviado, juramento_instante, actualizado)
            values (?, true, clock_timestamp(), clock_timestamp())
            on conflict (linea) do update set
              juramento_enviado = true, juramento_instante = clock_timestamp(), actualizado = clock_timestamp()
            """, l.id());
        // Cotejo VRM pasivo: se ejecuta y guarda para el área/OAJ, pero NO se devuelve al candidato.
        cotejoVrm.ejecutarYGuardar(l.id(), l.vigencia(), "Al enviar documentos del candidato");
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

    /** Reporte Excel de personas contratadas / procesos cerrados por la OAJ hasta el momento. */
    @GetMapping("/api/{y}/carpetas/reporte-contratados")
    ResponseEntity<byte[]> reporteContratados(Principal p, @PathVariable int y) throws IOException {
        var u = auth.actor(p);
        permiso(Set.of("ENLACE", "OAJ", "JEFEOAJ", "SG", "OAP", "SUPERVISOR").contains(u.rol()));
        var filas = db.queryForList("""
            select l.id_necesidad, a.nombre dependencia,
              coalesce(nullif(d.cedula,''), l.datos->>'cedula', '') cedula,
              coalesce(nullif(e.datos->>'contratista',''), l.datos->>'contratista', '') nombre,
              coalesce(nullif(e.datos->>'objeto',''), l.datos->>'objeto', '') objeto,
              coalesce(d.tipo_vinculacion, '') tipo_vinculacion,
              coalesce(e.datos->>'valor', l.datos->>'total', '') valor,
              c.radicado, c.instante
            from linea_plan l
            join area a on a.codigo = l.area
            left join contratista_detalle d on d.linea = l.id
            left join cierre_proceso c on c.linea = l.id
            left join lateral (select z.datos from estudio_plan ep join estudio_plan_version z on z.estudio = ep.id
              where ep.linea = l.id order by z.revision desc limit 1) e on true
            where l.vigencia = ? and l.activa and (? or l.area = ?)
              and (c.linea is not null or coalesce(e.datos->>'contratista','') <> '' or coalesce(l.datos->>'contratista','') <> '')
            order by (c.linea is not null) desc, a.nombre, l.id_necesidad
            """, y, !u.enlace(), u.area());
        var out = new java.io.ByteArrayOutputStream();
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            var sh = wb.createSheet("Contratados_" + y);
            var boldStyle = wb.createCellStyle();
            var font = wb.createFont();
            font.setBold(true);
            boldStyle.setFont(font);
            String[] cols = {"ID necesidad", "Dependencia", "Cédula", "Nombre completo", "Objeto",
                "Tipo vinculación", "Valor total", "Estado", "Radicado cierre OAJ", "Fecha cierre"};
            var head = sh.createRow(0);
            for (int i = 0; i < cols.length; i++) {
                var c = head.createCell(i);
                c.setCellValue(cols[i]);
                c.setCellStyle(boldStyle);
            }
            int idx = 1;
            int cerrados = 0;
            for (var r : filas) {
                var row = sh.createRow(idx++);
                boolean cerrado = r.get("radicado") != null;
                if (cerrado) cerrados++;
                String[] vals = {
                    Objects.toString(r.get("id_necesidad"), ""),
                    Objects.toString(r.get("dependencia"), ""),
                    Objects.toString(r.get("cedula"), ""),
                    Objects.toString(r.get("nombre"), ""),
                    Objects.toString(r.get("objeto"), ""),
                    Objects.toString(r.get("tipo_vinculacion"), ""),
                    Objects.toString(r.get("valor"), ""),
                    cerrado ? "Contratado / Cerrado OAJ" : "En trámite",
                    Objects.toString(r.get("radicado"), ""),
                    r.get("instante") == null ? "" : r.get("instante").toString()
                };
                for (int i = 0; i < vals.length; i++) row.createCell(i).setCellValue(vals[i]);
            }
            var resumen = sh.createRow(idx + 1);
            resumen.createCell(0).setCellValue("Total contratados (cerrados OAJ): " + cerrados + " de " + filas.size() + " registros.");
            for (int i = 0; i < cols.length; i++) sh.autoSizeColumn(i);
            wb.write(out);
        }
        return descarga("Contratados_" + y + ".xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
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
        r.put("puedeRevisarSecop", u.rol().equals("SG"));
        r.put("puedeDarAcceso", u.enlace());
        var sec = ultimoSecop(l.id());
        r.put("secop", sec);
        var v = cotejoVrm.ultimo(l.id());
        r.put("vrm", v.isEmpty() ? cotejoVrm.ejecutarYGuardar(l.id(), y, "Apertura de carpeta") : v);
        return r;
    }

    @PostMapping("/api/{y}/carpetas/{linea}/vrm")
    Map<String, Object> vrm(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var l = ver(u, y, linea);
        return cotejoVrm.ejecutarYGuardar(l.id(), y, "Recálculo manual");
    }

    /** Ejecuta el motor VRM-CPS/1.2 (VrmSigep) sobre los datos estructurados del candidato y el perfil del estudio. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> ejecutarVrm(Linea l) {
        var det = detalle(l.id());
        // Buscar perfil requerido desde el estudio previo o desde la línea del plan.
        String categoria = "";
        var estRows = db.queryForList("""
            select v.datos->>'categoria' cat, v.datos->>'nivel' niv, v.datos->>'estudios' est,
              v.datos->>'experiencia' exp, v.datos->>'perfil' perf
            from estudio_plan e join estudio_plan_version v on v.estudio = e.id
            where e.linea = ? order by v.revision desc limit 1
            """, l.id());
        var perfil = new LinkedHashMap<String, Object>();
        if (!estRows.isEmpty()) {
            var er = estRows.getFirst();
            categoria = Objects.toString(er.get("perf"), "");
            if (categoria.isBlank()) categoria = Objects.toString(er.get("cat"), "") + " " + Objects.toString(er.get("niv"), "");
            perfil.put("formacion", Objects.toString(er.get("est"), ""));
            perfil.put("experiencia", Objects.toString(er.get("exp"), ""));
        }
        var planCat = db.queryForList("select coalesce(datos->>'categoria','') from linea_plan where id = ?", String.class, l.id());
        String rawCat = planCat.isEmpty() ? "" : planCat.getFirst().strip().toUpperCase(Locale.ROOT);
        String codigo = rawCat.matches("[1-4][A-I]") ? rawCat : "";
        if (!codigo.isEmpty()) {
            perfil.put("codigo", codigo);
            if (Objects.toString(perfil.get("formacion"), "").isBlank() || Objects.toString(perfil.get("experiencia"), "").isBlank()) {
                var tRows = db.queryForList("select formacion, experiencia from tarifa where vigencia = ? and codigo = ?", l.vigencia(), codigo);
                if (!tRows.isEmpty()) {
                    perfil.putIfAbsent("formacion", Objects.toString(tRows.getFirst().get("formacion"), ""));
                    if (Objects.toString(perfil.get("formacion"), "").isBlank())
                        perfil.put("formacion", Objects.toString(tRows.getFirst().get("formacion"), ""));
                    if (Objects.toString(perfil.get("experiencia"), "").isBlank())
                        perfil.put("experiencia", Objects.toString(tRows.getFirst().get("experiencia"), ""));
                }
            }
        }
        // Convertir estudios y experiencias estructuradas del portal al formato de VrmSigep.
        var formacionFilas = new ArrayList<String>();
        if (det.get("estudios") instanceof List<?> estList) {
            for (Object o : estList) {
                if (!(o instanceof Map<?, ?> m)) continue;
                String line = String.join(" | ",
                        Objects.toString(m.get("nivel"), ""),
                        Objects.toString(m.get("titulo"), ""),
                        Objects.toString(m.get("institucion"), ""),
                        Objects.toString(m.get("fechaFin"), "")).strip();
                if (!line.replace("|", "").isBlank()) formacionFilas.add(line);
            }
        }
        var expFilas = new ArrayList<String>();
        if (det.get("experiencias") instanceof List<?> expList) {
            for (Object o : expList) {
                if (!(o instanceof Map<?, ?> m)) continue;
                String ini = Objects.toString(m.get("inicio"), "").strip();
                String fin = Objects.toString(m.get("fin"), "").strip();
                if (ini.isBlank() && fin.isBlank()) continue;
                expFilas.add(String.join(" | ",
                        Objects.toString(m.get("entidad"), ""),
                        Objects.toString(m.get("cargo"), ""),
                        ini,
                        fin.isBlank() ? "Actual" : fin));
            }
        }
        var lectura = Map.<String, Object>of("formacion", formacionFilas, "experiencia", expFilas);
        var res = new LinkedHashMap<String, Object>(VrmSigep.evaluar(perfil, lectura, java.time.LocalDate.now()));
        int dias = ((Number) res.getOrDefault("dias", 0)).intValue();
        int anios = dias / 360;
        int meses = (dias % 360) / 30;
        int restoDias = dias % 30;
        res.put("tiempoFormateado", anios + " año(s), " + meses + " mes(es), " + restoDias + " día(s)");
        // Calcular días mínimos requeridos a partir de los requisitos de la tabla.
        int diasRequeridos = 0;
        if (res.get("requisitos") instanceof List<?> reqs) {
            for (Object ro : reqs) {
                if (ro instanceof Map<?, ?> rm && rm.get("anios") instanceof Number n) {
                    diasRequeridos += n.intValue() * 360;
                }
            }
        }
        res.put("diasRequeridos", diasRequeridos);
        res.put("cumpleDiasTotales", diasRequeridos == 0 || dias >= diasRequeridos);
        Integer soportesSubidos = db.queryForObject("""
            select count(distinct codigo) from soporte_contratista where linea = ? and accion = 'ARCHIVO'
            """, Integer.class, l.id());
        res.put("soportesSubidos", soportesSubidos == null ? 0 : soportesSubidos);
        res.put("juramentoEnviado", Boolean.TRUE.equals(det.get("juramentoEnviado")));
        res.put("codigoPerfil", codigo.isEmpty() ? categoria : codigo);
        return res;
    }

    private Map<String, Object> ultimoSecop(long linea) {
        var f = db.queryForList("""
            select s.revision, s.estado, s.numero_secop, s.numero_contrato, s.observacion,
              s.abogado_oaj, s.autor, s.instante, c.nombre autor_nombre
            from revision_secop s left join cuenta c on c.usuario = s.autor
            where s.linea = ? order by s.revision desc limit 1
            """, linea);
        return f.isEmpty() ? null : f.getFirst();
    }

    /** OAJ registra el número de proceso SECOP y dispara alarma a Secretaría General para revisión. */
    @PostMapping("/api/{y}/carpetas/{linea}/cerrar")
    @Transactional
    Map<String, Object> cerrar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, String> d) {
        var u = auth.actor(p);
        var l = ver(u, y, linea);
        permiso(Set.of("OAJ", "JEFEOAJ").contains(u.rol()));
        String numeroSecop = Objects.toString(d.get("radicado"), "").strip();
        String nota = Objects.toString(d.get("nota"), "").strip();
        validar(!numeroSecop.isBlank(), "Indique el número de proceso SECOP para enviar a revisión de Secretaría General.");
        validar(numeroSecop.length() <= 100 && nota.length() <= 2000, "Texto demasiado largo.");
        int rev = 1 + db.queryForObject("select coalesce(max(revision), 0) from revision_secop where linea = ?",
                Integer.class, l.id());
        db.update("""
            insert into revision_secop (linea, vigencia, revision, estado, numero_secop, observacion, abogado_oaj, autor)
            values (?, ?, ?, 'EN_REVISION_SECOP', ?, ?, ?, ?)
            """, l.id(), y, rev, numeroSecop, nota, u.usuario(), u.usuario());
        String nomCand = l.nombre().isBlank() ? l.idNecesidad() : l.nombre();
        notificaciones.notificar(l.id(), y, "SECOP_LISTO",
                nomCand + " — listo para revisión en SECOP (" + numeroSecop + ").",
                "SG", "", "", u.usuario());
        auth.registrar(u, "ENVIAR_REVISION_SECOP", linea + " · SECOP " + numeroSecop);
        return carpeta(p, y, linea);
    }

    /** Secretaría General aprueba la revisión SECOP (asigna número de contrato y finaliza) o la devuelve al abogado OAJ. */
    @PostMapping("/api/{y}/carpetas/{linea}/secop-decision")
    @Transactional
    Map<String, Object> secopDecision(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, String> d) {
        var u = auth.actor(p);
        var l = ver(u, y, linea);
        permiso(u.rol().equals("SG"));
        var prev = ultimoSecop(l.id());
        validar(prev != null && "EN_REVISION_SECOP".equals(prev.get("estado")),
                "No hay revisión SECOP pendiente para este proceso.");
        String accion = Objects.toString(d.get("accion"), "").strip().toUpperCase(Locale.ROOT);
        String numeroContrato = Objects.toString(d.get("numeroContrato"), "").strip();
        String obs = Objects.toString(d.get("observacion"), "").strip();
        String numeroSecop = Objects.toString(prev.get("numero_secop"), "");
        String abogado = Objects.toString(prev.get("abogado_oaj"), "");
        String nomCand = l.nombre().isBlank() ? l.idNecesidad() : l.nombre();
        int rev = 1 + ((Number) prev.get("revision")).intValue();
        if ("APROBAR".equals(accion)) {
            validar(!numeroContrato.isBlank(), "Indique el número de contrato para finalizar el ciclo.");
            db.update("""
                insert into revision_secop (linea, vigencia, revision, estado, numero_secop, numero_contrato, observacion, abogado_oaj, autor)
                values (?, ?, ?, 'APROBADO_FINAL', ?, ?, ?, ?, ?)
                """, l.id(), y, rev, numeroSecop, numeroContrato, obs, abogado, u.usuario());
            if (cierre(l.id()) == null) {
                db.update("insert into cierre_proceso (linea, vigencia, radicado, nota, autor) values (?, ?, ?, ?, ?)",
                        l.id(), y, numeroContrato + " (SECOP " + numeroSecop + ")", obs, u.usuario());
            }
            // Alarma global de finalización para SG, OAJ y área solicitante.
            String msgFin = nomCand + " ha finalizado su proceso.";
            notificaciones.notificar(l.id(), y, "FINALIZADO", msgFin, "ENLACE", l.area(), "", u.usuario());
            notificaciones.notificar(l.id(), y, "FINALIZADO", msgFin, "OAJ", "", abogado, u.usuario());
            notificaciones.notificar(l.id(), y, "FINALIZADO", msgFin, "SG", "", "", u.usuario());
            auth.registrar(u, "FINALIZAR_CONTRATO", linea + " · contrato " + numeroContrato);
        } else {
            validar("DEVOLVER".equals(accion), "Acción no válida.");
            validar(!obs.isBlank(), "Escriba la observación para devolver al abogado de la OAJ.");
            db.update("""
                insert into revision_secop (linea, vigencia, revision, estado, numero_secop, observacion, abogado_oaj, autor)
                values (?, ?, ?, 'DEVUELTO_OAJ', ?, ?, ?, ?)
                """, l.id(), y, rev, numeroSecop, obs, abogado, u.usuario());
            notificaciones.notificar(l.id(), y, "SECOP_DEVUELTO",
                    nomCand + " · revisión SECOP (" + numeroSecop + ") devuelta al abogado OAJ. Observación: " + obs,
                    "OAJ", "", abogado, u.usuario());
            auth.registrar(u, "DEVOLVER_SECOP_OAJ", linea + " · " + obs);
        }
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

    /** Descarga un archivo ZIP con toda la carpeta documental del candidato (excluye 04_Memorando). */
    @GetMapping("/api/{y}/carpetas/{linea}/zip")
    ResponseEntity<byte[]> zip(Principal p, @PathVariable int y, @PathVariable long linea) throws IOException {
        var l = ver(auth.actor(p), y, linea);
        var archivos = carpetas.listar(y, l.dependencia(), l.idNecesidad());
        var out = new java.io.ByteArrayOutputStream();
        try (var zos = new java.util.zip.ZipOutputStream(out)) {
            for (var e : archivos.entrySet()) {
                if (e.getKey().startsWith("04_Memorando/")) continue;
                zos.putNextEntry(new java.util.zip.ZipEntry(e.getKey()));
                zos.write(Files.readAllBytes(e.getValue()));
                zos.closeEntry();
            }
        }
        String base = Carpetas.limpio((l.nombre().isBlank() ? "Candidato" : l.nombre()) + "_" + l.idNecesidad());
        return descarga("Carpeta_" + base + ".zip", "application/zip", out.toByteArray());
    }

    /** Catálogos oficiales de SEXO, EPS y AFP extraídos de la plantilla de Solicitud de afiliación ARL. */
    @GetMapping({"/api/portal/arl-catalogos", "/api/{y}/carpetas/arl-catalogos"})
    Map<String, Object> arlCatalogos() {
        try (var in = PortalContratista.class.getResourceAsStream("/arl/arl-catalogos.json")) {
            if (in == null) return Map.of("sexo", List.of(), "eps", List.of(), "afp", List.of());
            return json.readValue(in, Map.class);
        } catch (IOException e) {
            return Map.of("sexo", List.of(), "eps", List.of(), "afp", List.of());
        }
    }

    /**
     * Genera y descarga las plantillas oficiales de ARL llenas:
     * - tipo=adicion (o vinculación ADICION/PRORROGA): arl-adicion-prorroga.xlsx (Hoja1, A–H).
     * - tipo=afiliacion (default / NUEVO / CONTINUIDAD): arl-solicitud-afiliacion.xlsx (DATOS, A–AD).
     */
    @GetMapping("/api/{y}/carpetas/{linea}/arl")
    ResponseEntity<byte[]> arl(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam(defaultValue = "") String tipo) throws IOException {
        var l = ver(auth.actor(p), y, linea);
        var det = detalle(l.id());
        var est = db.queryForList("""
            select v.datos::text from estudio_plan e join estudio_plan_version v on v.estudio = e.id
            where e.linea = ? order by v.revision desc limit 1
            """, String.class, l.id());
        Map<String, Object> estD = est.isEmpty() ? Map.of() : json.readValue(est.getFirst(), Map.class);
        Map<?, ?> arlD = det.get("datosArl") instanceof Map<?, ?> m ? m : Map.of();
        String tipoVinc = Objects.toString(det.get("tipoVinculacion"), "");
        boolean esAdicion = tipo.equalsIgnoreCase("adicion")
                || (tipo.isBlank() && Set.of("ADICION", "PRORROGA").contains(tipoVinc));
        String cedula = Objects.toString(det.get("cedula"), "").replaceAll("[^0-9]", "");
        String tipoDoc = Objects.toString(arlD.get("tipoDoc"), "CC").strip().toUpperCase(Locale.ROOT);
        if (tipoDoc.isBlank()) tipoDoc = "CC";
        String valor = Objects.toString(estD.get("valor"), "").replaceAll("[^0-9]", "");
        String fechaIni = Objects.toString(arlD.get("fechaInicio"), "").strip();
        String fechaFin = Objects.toString(arlD.get("fechaFin"), "").strip();
        String fechaCob = Objects.toString(arlD.get("fechaCobertura"), fechaIni).strip();
        String base = Carpetas.limpio((l.nombre().isBlank() ? "Candidato" : l.nombre()) + "_" + l.idNecesidad());
        var out = new java.io.ByteArrayOutputStream();

        if (esAdicion) {
            try (var in = PortalContratista.class.getResourceAsStream("/arl/arl-adicion-prorroga.xlsx");
                 var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)) {
                var sh = wb.getSheet("Hoja1");
                if (sh == null) sh = wb.getSheetAt(0);
                var row = sh.getRow(1);
                if (row == null) row = sh.createRow(1);
                ponerTexto(row, 0, "NI");
                ponerTexto(row, 1, "900003409");
                ponerTexto(row, 2, "");
                ponerTexto(row, 3, tipoDoc);
                ponerTexto(row, 4, cedula);
                ponerTexto(row, 5, fechaIni.replace("-", "/"));
                ponerTexto(row, 6, fechaFin.replace("-", "/"));
                ponerTexto(row, 7, valor);
                wb.write(out);
            }
            return descarga("ARL_ADICION_PRORROGA_" + base + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        } else {
            // Solicitud de afiliación ARL (DATOS, A–AD)
            String docCorto = switch (tipoDoc) {
                case "CC" -> "C";
                case "CE" -> "E";
                case "PT" -> "P";
                case "CD" -> "D";
                case "TI" -> "T";
                case "SC" -> "S";
                default -> "C";
            };
            try (var in = PortalContratista.class.getResourceAsStream("/arl/arl-solicitud-afiliacion.xlsx");
                 var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)) {
                var sh = wb.getSheet("DATOS");
                if (sh == null) sh = wb.getSheetAt(0);
                var row = sh.getRow(1);
                if (row == null) row = sh.createRow(1);
                String[] vals = {
                    docCorto,
                    cedula,
                    Objects.toString(arlD.get("primerApellido"), "").toUpperCase(Locale.ROOT),
                    Objects.toString(arlD.get("segundoApellido"), "").toUpperCase(Locale.ROOT),
                    Objects.toString(arlD.get("primerNombre"), "").toUpperCase(Locale.ROOT),
                    Objects.toString(arlD.get("segundoNombre"), "").toUpperCase(Locale.ROOT),
                    fechaDMY(Objects.toString(arlD.get("fechaNacimiento"), "")),
                    Objects.toString(arlD.get("sexo"), "").toUpperCase(Locale.ROOT),
                    Objects.toString(arlD.get("correo"), ""),
                    Objects.toString(arlD.get("deptoDane"), "11").isBlank() ? "11" : Objects.toString(arlD.get("deptoDane"), "11"),
                    Objects.toString(arlD.get("municipioDane"), "1").isBlank() ? "1" : Objects.toString(arlD.get("municipioDane"), "1"),
                    Objects.toString(arlD.get("direccion"), ""),
                    Objects.toString(arlD.get("telefono"), ""),
                    Objects.toString(arlD.get("cargo"), "1388").isBlank() ? "1388" : Objects.toString(arlD.get("cargo"), "1388"),
                    Objects.toString(arlD.get("epsNit"), ""),
                    Objects.toString(arlD.get("afpNit"), ""),
                    "AD",
                    "PB",
                    "N",
                    fechaDMY(fechaIni),
                    fechaDMY(fechaFin),
                    valor,
                    "1841201",
                    "11",
                    "1",
                    fechaDMY(fechaCob),
                    "N",
                    "900003409",
                    "1841401",
                    "NO"
                };
                for (int i = 0; i < vals.length; i++) ponerTexto(row, i, vals[i]);
                wb.write(out);
            }
            return descarga("SOLICITUD_AFILIACION_ARL_" + base + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }

    private static void ponerTexto(org.apache.poi.ss.usermodel.Row row, int col, String val) {
        var cell = row.getCell(col);
        if (cell == null) cell = row.createCell(col);
        cell.setCellValue(val == null ? "" : val);
    }

    private static String fechaDMY(String iso) {
        if (iso != null && iso.matches("\\d{4}-\\d{2}-\\d{2}")) {
            String[] p = iso.split("-");
            return p[2] + "/" + p[1] + "/" + p[0];
        }
        return iso == null ? "" : iso;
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
            select cedula, estudios::text, experiencias::text, examen_medico::text, datos_arl::text,
              juramento_enviado, juramento_instante,
              datos_personales_aceptados, datos_personales_instante, tipo_vinculacion,
              persona_discapacidad, discapacidad_detalle, tiene_inhabilidad, inhabilidad_detalle
            from contratista_detalle where linea = ?
            """, linea);
        var d = new LinkedHashMap<String, Object>();
        if (f.isEmpty()) {
            var cLine = db.queryForList("select coalesce(datos->>'cedula','') from linea_plan where id = ?", String.class, linea);
            d.put("cedula", cLine.isEmpty() ? "" : cLine.getFirst());
            d.put("estudios", List.of());
            d.put("experiencias", List.of());
            d.put("examenMedico", Map.of());
            d.put("datosArl", Map.of());
            d.put("juramentoEnviado", false);
            d.put("juramentoInstante", null);
            d.put("datosPersonalesAceptados", false);
            d.put("datosPersonalesInstante", null);
            d.put("tipoVinculacion", "");
            d.put("personaDiscapacidad", "");
            d.put("discapacidadDetalle", "");
            d.put("tieneInhabilidad", "");
            d.put("inhabilidadDetalle", "");
            return d;
        }
        var row = f.getFirst();
        d.put("cedula", Objects.toString(row.get("cedula"), ""));
        try {
            d.put("estudios", json.readValue(Objects.toString(row.get("estudios"), "[]"), List.class));
            d.put("experiencias", json.readValue(Objects.toString(row.get("experiencias"), "[]"), List.class));
            d.put("examenMedico", json.readValue(Objects.toString(row.get("examen_medico"), "{}"), Map.class));
            d.put("datosArl", json.readValue(Objects.toString(row.get("datos_arl"), "{}"), Map.class));
        } catch (IOException e) {
            d.put("estudios", List.of());
            d.put("experiencias", List.of());
            d.put("examenMedico", Map.of());
            d.put("datosArl", Map.of());
        }
        d.put("juramentoEnviado", Boolean.TRUE.equals(row.get("juramento_enviado")));
        d.put("juramentoInstante", row.get("juramento_instante"));
        d.put("datosPersonalesAceptados", Boolean.TRUE.equals(row.get("datos_personales_aceptados")));
        d.put("datosPersonalesInstante", row.get("datos_personales_instante"));
        d.put("tipoVinculacion", Objects.toString(row.get("tipo_vinculacion"), ""));
        d.put("personaDiscapacidad", Objects.toString(row.get("persona_discapacidad"), ""));
        d.put("discapacidadDetalle", Objects.toString(row.get("discapacidad_detalle"), ""));
        d.put("tieneInhabilidad", Objects.toString(row.get("tiene_inhabilidad"), ""));
        d.put("inhabilidadDetalle", Objects.toString(row.get("inhabilidad_detalle"), ""));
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
            Map.of("etapa", "Documentos candidato", "estado", Boolean.TRUE.equals(det.get("juramentoEnviado")) && listos >= obligatorios ? "LISTO" : listos > 0 ? "EN_CURSO" : "PENDIENTE"),
            Map.of("etapa", "Radicación y cierre OAJ", "estado", c != null ? "LISTO" : "PENDIENTE")
        );
        r.put("progreso", progreso);
        // El candidato NO recibe resultados ni alertas del VRM; solo ve que sus documentos fueron enviados para revisión.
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
