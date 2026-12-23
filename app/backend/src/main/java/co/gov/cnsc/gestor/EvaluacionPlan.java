package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Presupuesto.descarga;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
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
 * Evaluación de experiencia: el área la diligencia, el jefe la firma y se vuelve a cargar. Secretaría General
 * la coteja con la hoja de vida del SIGEP, genera el certificado de idoneidad y carga el firmado.
 * Tiene datos personales: solo la ven el área y Secretaría General.
 */
@RestController
@RequestMapping("/api/{y}/evaluacion-plan")
class EvaluacionPlan {
    private static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String ETAPA = "03_Evaluacion_experiencia";
    private static final String FUNDAMENTO = "Resolución CNSC 12315 del 7 de diciembre de 2026, artículo 3, numerales 14 y 15";
    private static final List<String> CAMPOS = List.of("nombre", "documento", "formacion", "titulo", "fechaGrado",
            "objeto", "perfil", "experienciaRequerida", "jefe", "elaboro", "reviso");
    private static final List<String> FILA = List.of("entidad", "cargo", "inicio", "fin", "tipo");
    private static final List<String> CERTIFICADO = List.of("firmante", "fecha", "planta", "formacion",
            "experienciaAcreditada", "equivalencia", "reviso", "elaboro");

    private final JdbcTemplate db;
    private final Gestor auth;
    private final ObjectMapper json;
    private final Carpetas carpetas;

    EvaluacionPlan(JdbcTemplate db, Gestor auth, ObjectMapper json, Carpetas carpetas) {
        this.db = db;
        this.auth = auth;
        this.json = json;
        this.carpetas = carpetas;
    }

    private static boolean visible(Actor u, String estado, String area) {
        if (u.enlace()) return area.equals(u.area());
        return u.rol().equals("SG") && estado != null && !estado.equals("BORRADOR");
    }

    @GetMapping
    Map<String, Object> bandeja(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        permiso(u.enlace() || u.rol().equals("SG"));
        var filas = db.queryForList("""
            select e.linea, l.id_necesidad "idNecesidad", e.area, a.nombre dependencia, v.estado,
              v.datos->>'nombre' nombre, v.datos->>'objeto' objeto, v.instante
            from evaluacion_plan e join linea_plan l on l.id = e.linea join area a on a.codigo = e.area
            join lateral (select * from evaluacion_plan_version z where z.evaluacion = e.id
              order by z.revision desc limit 1) v on true
            where e.vigencia = ? order by v.instante desc
            """, y);
        filas.removeIf(f -> !visible(u, (String) f.get("estado"), (String) f.get("area")));
        for (var f : filas) {
            String estado = (String) f.get("estado");
            f.put("leToca", u.enlace() ? estado.equals("BORRADOR") || estado.equals("DEVUELTA") : estado.equals("FIRMADA"));
        }
        return Map.of("filas", filas);
    }

    private record Ficha(Map<String, Object> linea, Map<String, Object> actual) {
        String area() { return (String) linea.get("area"); }
        String estado() { return actual == null ? null : (String) actual.get("estado"); }
        int revision() { return actual == null ? 0 : (int) actual.get("revision"); }
        long id() { return (long) actual.get("evaluacion"); }
    }

    private Ficha cargar(Actor u, int y, long linea) {
        var lineas = db.queryForList("""
            select l.id, l.id_necesidad, l.area, l.datos::text datos, a.nombre dependencia
            from linea_plan l join area a on a.codigo = l.area where l.id = ? and l.vigencia = ?
            """, linea, y);
        permiso(!lineas.isEmpty());
        var actual = db.queryForList("""
            select e.id evaluacion, v.revision, v.estado, v.datos::text datos, v.nota
            from evaluacion_plan e join lateral (select * from evaluacion_plan_version z where z.evaluacion = e.id
              order by z.revision desc limit 1) v on true
            where e.linea = ?
            """, linea);
        var f = new Ficha(lineas.getFirst(), actual.isEmpty() ? null : actual.getFirst());
        permiso(f.actual == null ? u.enlace() && f.area().equals(u.area()) : visible(u, f.estado(), f.area()));
        return f;
    }

    /** Objeto, perfil y nombre salen del estudio previo si ya existe; si no, del plan. */
    private Map<String, Object> inicial(Ficha f, int y, Actor u) {
        var plan = leer((String) f.linea.get("datos"));
        var d = new LinkedHashMap<String, Object>();
        for (String campo : CAMPOS) d.put(campo, "");
        var estudio = db.queryForList("""
            select v.datos::text from estudio_plan e join lateral (select * from estudio_plan_version z
              where z.estudio = e.id order by z.revision desc limit 1) v on true where e.linea = ?
            """, String.class, f.linea.get("id"));
        var origen = estudio.isEmpty() ? plan : leer(estudio.getFirst());
        d.put("objeto", Objects.toString(origen.get("objeto"), ""));
        d.put("nombre", Objects.toString(origen.get("contratista"), ""));
        String perfil = Objects.toString(origen.get("perfil"), "");
        if (perfil.isBlank()) perfil = Objects.toString(plan.get("categoria"), "").replaceFirst("(?i)^prof ", "Profesional ");
        d.put("perfil", perfil.equalsIgnoreCase("N/A") ? "" : perfil);
        var tarifa = db.queryForList("""
            select formacion, experiencia from tarifa where vigencia = ? and lower(perfil) like '%' || lower(?) and ? <> ''
            """, y, perfil, perfil);
        if (tarifa.size() == 1) {
            d.put("formacion", Objects.toString(tarifa.getFirst().get("formacion"), ""));
            d.put("experienciaRequerida", Objects.toString(tarifa.getFirst().get("experiencia"), ""));
        }
        d.put("elaboro", db.queryForObject("select nombre from cuenta where usuario = ?", String.class, u.usuario()));
        var fila = new LinkedHashMap<String, Object>();
        for (String campo : FILA) fila.put(campo, "");
        d.put("experiencias", new ArrayList<>(List.of(fila)));
        return d;
    }

    @GetMapping("/linea/{linea}")
    Map<String, Object> ver(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        return vista(u, y, cargar(u, y, linea));
    }

    private Map<String, Object> vista(Actor u, int y, Ficha f) {
        var r = new LinkedHashMap<String, Object>();
        r.put("linea", f.linea.get("id"));
        r.put("idNecesidad", f.linea.get("id_necesidad"));
        r.put("dependencia", f.linea.get("dependencia"));
        r.put("estado", f.estado());
        r.put("revision", f.revision());
        r.put("nota", f.actual == null ? "" : f.actual.get("nota"));
        r.put("datos", f.actual == null ? inicial(f, y, u) : leer((String) f.actual.get("datos")));
        r.put("puedeEditar", u.enlace() && (f.estado() == null || f.estado().equals("BORRADOR") || f.estado().equals("DEVUELTA")));
        r.put("puedeCertificar", u.rol().equals("SG") && "FIRMADA".equals(f.estado()));
        r.put("historial", f.actual == null ? List.of() : db.queryForList("""
            select v.revision, v.estado, v.nota, v.instante, c.nombre autor, v.nombre_archivo archivo
            from evaluacion_plan_version v join cuenta c on c.usuario = v.autor
            where v.evaluacion = ? order by v.revision desc
            """, f.id()));
        return r;
    }

    private void bloquear(long linea) {
        db.query("select pg_advisory_xact_lock(?)", rs -> {}, 74_000_000_000L + linea);
    }

    @PostMapping("/linea/{linea}")
    @Transactional
    @SuppressWarnings("unchecked")
    Map<String, Object> guardar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, Object> entrada) {
        var u = auth.actor(p);
        bloquear(linea);
        var f = cargar(u, y, linea);
        permiso(u.enlace() && f.area().equals(u.area()));
        conflicto(String.valueOf(f.revision()).equals(String.valueOf(entrada.get("revision"))));
        validar(f.estado() == null || Set.of("BORRADOR", "DEVUELTA").contains(f.estado()), "La evaluación ya se envió.");
        var d = new LinkedHashMap<String, Object>();
        for (String campo : CAMPOS) {
            String v = texto(entrada, campo);
            validar(v.length() <= 3000, "El campo " + campo + " es demasiado largo.");
            d.put(campo, v);
        }
        validar(d.get("documento").toString().matches("[0-9.]{0,20}"), "Revise el número de documento.");
        validar(entrada.get("experiencias") instanceof List<?> l && !l.isEmpty() && l.size() <= 60
                && l.stream().allMatch(x -> x instanceof Map), "Agregue al menos una experiencia.");
        var filas = new ArrayList<Map<String, Object>>();
        for (Object o : (List<?>) entrada.get("experiencias")) {
            var fila = new LinkedHashMap<String, Object>();
            for (String campo : FILA) fila.put(campo, Objects.toString(((Map<?, ?>) o).get(campo), "").strip());
            validar(!fila.get("entidad").toString().isEmpty(), "Indique la entidad de cada experiencia.");
            filas.add(fila);
        }
        d.putAll(Experiencia.calcular(filas, d.get("fechaGrado").toString(), LocalDate.now(ZoneId.of("America/Bogota"))));
        d.put("experiencias", filas);
        long id = f.actual != null ? f.id() : db.queryForObject(
                "insert into evaluacion_plan (linea, vigencia, area) values (?, ?, ?) returning id",
                Long.class, linea, y, f.area());
        insertar(u, id, f.revision() + 1, "BORRADOR", d, null, null, "");
        return vista(u, y, cargar(u, y, linea));
    }

    private void insertar(Actor u, long evaluacion, int revision, String estado, Map<String, Object> d,
            byte[] archivo, String nombre, String nota) {
        db.update("""
            insert into evaluacion_plan_version (evaluacion, revision, estado, datos, archivo, nombre_archivo, autor, nota)
            values (?, ?, ?, ?::jsonb, ?, ?, ?, ?)
            """, evaluacion, revision, estado, escribir(d), archivo, nombre, u.usuario(), nota);
        auth.registrar(u, "EVALUACION_" + estado, evaluacion + "/" + revision);
    }

    @GetMapping({"/linea/{linea}/word", "/linea/{linea}/pdf"})
    ResponseEntity<byte[]> word(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "Guarde primero la evaluación.");
        // Si ya existe un PDF firmado en el flujo, devuelve el último cargado con sus firmas.
        var firmado = db.queryForList("""
            select archivo, nombre_archivo from evaluacion_plan_version
            where evaluacion = ? and archivo is not null and nombre_archivo ilike '%.pdf'
            order by revision desc limit 1
            """, f.id());
        if (!firmado.isEmpty()) {
            byte[] bytes = (byte[]) firmado.getFirst().get("archivo");
            String nombre = Objects.toString(firmado.getFirst().get("nombre_archivo"),
                    "F-GC-007_" + Carpetas.limpio((String) f.linea.get("id_necesidad")) + ".pdf");
            return descarga(nombre, "application/pdf", bytes);
        }
        var d = leer((String) f.actual.get("datos"));
        exigirCompleta(d);
        d.put("dependencia", f.linea.get("dependencia"));
        if (!d.get("fechaGrado").toString().isEmpty()) {
            var g = LocalDate.parse(d.get("fechaGrado").toString());
            d.put("fechaGrado", String.format("%02d/%02d/%d", g.getDayOfMonth(), g.getMonthValue(), g.getYear()));
        }
        String idNec = Carpetas.limpio((String) f.linea.get("id_necesidad"));
        var secciones = new ArrayList<String[]>();
        secciones.add(new String[]{"Dependencia", Objects.toString(d.get("dependencia"), "")});
        secciones.add(new String[]{"Nombre / Documento",
                Objects.toString(d.get("nombre"), "") + " · CC " + Objects.toString(d.get("documento"), "")});
        secciones.add(new String[]{"Objeto", Objects.toString(d.get("objeto"), "")});
        secciones.add(new String[]{"Formación / Título / Fecha de grado",
                Objects.toString(d.get("formacion"), "") + " · " + Objects.toString(d.get("titulo"), "") + " · " + Objects.toString(d.get("fechaGrado"), "")});
        secciones.add(new String[]{"Experiencia requerida", Objects.toString(d.get("experienciaRequerida"), "")});
        secciones.add(new String[]{"Responsable de área", Objects.toString(d.get("jefe"), "")});
        secciones.add(new String[]{"Elaboró / Revisó",
                Objects.toString(d.get("elaboro"), "") + " / " + Objects.toString(d.get("reviso"), "")});
        byte[] pdf = PdfFormato.generar("F-GC-007 V6", "Evaluación de Experiencia e Idoneidad",
                "Vigencia " + y + " · Necesidad " + idNec, secciones);
        return descarga("F-GC-007_" + idNec + ".pdf", "application/pdf", pdf);
    }

    private static void exigirCompleta(Map<String, Object> d) {
        var falta = new ArrayList<String>();
        for (String campo : List.of("nombre", "documento", "formacion", "titulo", "experienciaRequerida", "jefe", "reviso", "elaboro")) {
            if (Objects.toString(d.get(campo), "").isBlank()) falta.add(campo);
        }
        validar(falta.isEmpty(), "Falta diligenciar: " + String.join(", ", falta) + ".");
    }

    /** ENVIAR: el área carga la firmada. DEVOLVER y CERTIFICAR: Secretaría General. */
    @PostMapping("/linea/{linea}/paso")
    @Transactional
    Map<String, Object> paso(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam String revision, @RequestParam String accion,
            @RequestParam(defaultValue = "") String nota,
            @RequestParam(required = false) MultipartFile archivo) throws IOException {
        var u = auth.actor(p);
        bloquear(linea);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "Guarde primero la evaluación.");
        conflicto(String.valueOf(f.revision()).equals(revision));
        validar(nota.length() <= 4000, "La observación es demasiado larga.");
        var d = leer((String) f.actual.get("datos"));
        String nuevo, nombre;
        if (accion.equals("ENVIAR")) {
            permiso(u.enlace() && f.area().equals(u.area()));
            validar("BORRADOR".equals(f.estado()), "Guarde los cambios antes de enviar.");
            exigirCompleta(d);
            nuevo = "FIRMADA";
            nombre = "Evaluacion_firmada";
        } else {
            permiso(u.rol().equals("SG"));
            validar("FIRMADA".equals(f.estado()), "La evaluación no está pendiente de Secretaría General.");
            if (accion.equals("DEVOLVER")) {
                validar(!nota.isBlank(), "Escriba el motivo de la devolución.");
                insertar(u, f.id(), f.revision() + 1, "DEVUELTA", d, null, null, nota.strip());
                return vista(u, y, cargar(u, y, linea));
            }
            validar(accion.equals("CERTIFICAR"), "Acción no válida.");
            validar(d.containsKey("certificado"), "Genere primero el certificado.");
            nuevo = "CERTIFICADA";
            nombre = "Certificado_idoneidad_firmado";
        }
        var firmado = Firmado.leer(archivo);
        byte[] bytes = firmado.bytes();
        nombre += "_r" + (f.revision() + 1) + firmado.extension();
        insertar(u, f.id(), f.revision() + 1, nuevo, d, bytes, nombre, nota.strip());
        carpetas.guardar(y, (String) f.linea.get("dependencia"), Objects.toString(d.get("nombre"), ""),
                (String) f.linea.get("id_necesidad"), ETAPA, nombre, bytes);
        return vista(u, y, cargar(u, y, linea));
    }

    /** Genera el F-GC-009 y deja guardado lo que Secretaría General verificó. */
    @PostMapping("/linea/{linea}/certificado")
    @Transactional
    ResponseEntity<byte[]> certificado(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, Object> entrada) {
        var u = auth.actor(p);
        bloquear(linea);
        var f = cargar(u, y, linea);
        permiso(u.rol().equals("SG") && "FIRMADA".equals(f.estado()));
        conflicto(String.valueOf(f.revision()).equals(String.valueOf(entrada.get("revision"))));
        validar(Boolean.TRUE.equals(entrada.get("cotejado")),
                "Confirme que cotejó la evaluación con la hoja de vida y los soportes del SIGEP.");
        var d = leer((String) f.actual.get("datos"));
        var certificado = new LinkedHashMap<String, Object>();
        for (String campo : CERTIFICADO) certificado.put(campo, texto(entrada, campo));
        var datos = new LinkedHashMap<String, Object>(certificado);
        datos.put("fundamento", FUNDAMENTO);
        for (String campo : List.of("nombre", "documento", "objeto", "perfil", "experienciaRequerida", "jefe")) {
            datos.put(campo, d.get(campo));
        }
        datos.put("dependencia", f.linea.get("dependencia"));
        datos.put("contrato", f.linea.get("id_necesidad"));
        datos.put("vigencia", String.valueOf(y));
        byte[] doc = Certificado.generar(datos);
        d.put("certificado", certificado);
        insertar(u, f.id(), f.revision() + 1, "FIRMADA", d, null, null, "Certificado generado");
        return descarga("F-GC-009_" + Carpetas.limpio((String) f.linea.get("id_necesidad")) + ".docx", DOCX, doc);
    }

    @GetMapping("/linea/{linea}/archivo/{revision}")
    ResponseEntity<byte[]> archivo(Principal p, @PathVariable int y, @PathVariable long linea, @PathVariable int revision) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "No hay archivos.");
        var filas = db.queryForList("""
            select archivo, nombre_archivo from evaluacion_plan_version
            where evaluacion = ? and revision = ? and archivo is not null
            """, f.id(), revision);
        validar(!filas.isEmpty(), "Esa versión no tiene archivo.");
        String nombre = (String) filas.getFirst().get("nombre_archivo");
        return descarga(nombre, nombre.endsWith(".pdf") ? "application/pdf" : DOCX,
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
