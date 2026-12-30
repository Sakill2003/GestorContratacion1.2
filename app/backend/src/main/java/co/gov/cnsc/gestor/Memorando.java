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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * Memorando de remisión. Los datos del contrato salen de los documentos anteriores; el área solo indica quién
 * lo remite. Tiene datos personales: solo lo ven el área y Secretaría General.
 */
@RestController
@RequestMapping("/api/{y}/memorando")
class Memorando {
    private static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final List<String> CAMPOS = List.of("de", "cargo", "elaboro", "reviso");

    private final JdbcTemplate db;
    private final Gestor auth;
    private final ObjectMapper json;
    private final Carpetas carpetas;
    private final String ordenador;

    Memorando(JdbcTemplate db, Gestor auth, ObjectMapper json, Carpetas carpetas,
            @Value("${gestor.ordenador}") String ordenador) {
        this.db = db;
        this.auth = auth;
        this.json = json;
        this.carpetas = carpetas;
        this.ordenador = ordenador;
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
            select m.linea, l.id_necesidad "idNecesidad", m.area, a.nombre dependencia, v.estado,
              v.datos->>'nombre' nombre, v.datos->>'objeto' objeto, v.instante
            from memorando m join linea_plan l on l.id = m.linea join area a on a.codigo = m.area
            join lateral (select * from memorando_version z where z.memorando = m.id
              order by z.revision desc limit 1) v on true
            where m.vigencia = ? order by v.instante desc
            """, y);
        filas.removeIf(f -> !visible(u, (String) f.get("estado"), (String) f.get("area")));
        for (var f : filas) {
            String estado = (String) f.get("estado");
            f.put("leToca", u.enlace() ? estado.equals("BORRADOR") || estado.equals("DEVUELTO") : estado.equals("REMITIDO"));
        }
        return Map.of("filas", filas);
    }

    private record Ficha(Map<String, Object> linea, Map<String, Object> actual) {
        String area() { return (String) linea.get("area"); }
        String estado() { return actual == null ? null : (String) actual.get("estado"); }
        int revision() { return actual == null ? 0 : (int) actual.get("revision"); }
        long id() { return (long) actual.get("memorando"); }
        boolean abierto() { return actual == null || "BORRADOR".equals(estado()) || "DEVUELTO".equals(estado()); }
    }

    private Ficha cargar(Actor u, int y, long linea) {
        var lineas = db.queryForList("""
            select l.id, l.id_necesidad, l.area, a.nombre dependencia
            from linea_plan l join area a on a.codigo = l.area where l.id = ? and l.vigencia = ?
            """, linea, y);
        permiso(!lineas.isEmpty());
        var actual = db.queryForList("""
            select m.id memorando, v.revision, v.estado, v.datos::text datos, v.nota
            from memorando m join lateral (select * from memorando_version z where z.memorando = m.id
              order by z.revision desc limit 1) v on true
            where m.linea = ?
            """, linea);
        var f = new Ficha(lineas.getFirst(), actual.isEmpty() ? null : actual.getFirst());
        permiso(f.actual == null ? u.enlace() && f.area().equals(u.area()) : visible(u, f.estado(), f.area()));
        return f;
    }

    /** Última versión del documento de esa línea; el nombre de la tabla es siempre una constante de esta clase. */
    private Map<String, Object> ultima(String tabla, String llave, long linea) {
        var filas = db.queryForList("select v.estado, v.datos::text datos from " + tabla + " d join " + tabla
                + "_version v on v." + llave + " = d.id where d.linea = ? order by v.revision desc limit 1", linea);
        return filas.isEmpty() ? null : filas.getFirst();
    }

    private String estado(String tabla, String llave, long linea) {
        var v = ultima(tabla, llave, linea);
        return v == null ? "" : v.get("estado").toString();
    }

    /** Lo que se trae de los documentos anteriores y lo que todavía falta de ellos. */
    private Map<String, Object> fuentes(long linea, List<String> faltan) {
        var r = new LinkedHashMap<String, Object>();
        var estudio = ultima("estudio_plan", "estudio", linea);
        var cdp = ultima("solicitud_cdp", "solicitud", linea);
        var evaluacion = ultima("evaluacion_plan", "evaluacion", linea);
        if (estudio == null) faltan.add("guardar el estudio previo");
        if (cdp == null) faltan.add("guardar la solicitud de CDP");
        if (evaluacion == null) faltan.add("guardar la evaluación de experiencia");
        var e = estudio == null ? Map.<String, Object>of() : leer((String) estudio.get("datos"));
        var x = evaluacion == null ? Map.<String, Object>of() : leer((String) evaluacion.get("datos"));
        r.put("nombre", Objects.toString(x.get("nombre"), ""));
        r.put("documento", Objects.toString(x.get("documento"), ""));
        r.put("objeto", Objects.toString(e.get("objeto"), ""));
        r.put("valor", Objects.toString(e.get("valor"), ""));
        r.put("ordenador", ordenador);
        return r;
    }

    @GetMapping("/linea/{linea}")
    Map<String, Object> ver(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        return vista(u, linea, cargar(u, y, linea));
    }

    private Map<String, Object> vista(Actor u, long linea, Ficha f) {
        var faltan = new ArrayList<String>();
        Map<String, Object> d;
        if (f.abierto()) {
            d = new LinkedHashMap<>();
            var guardado = f.actual == null ? Map.<String, Object>of() : leer((String) f.actual.get("datos"));
            for (String campo : CAMPOS) d.put(campo, Objects.toString(guardado.get(campo), ""));
            if (f.actual == null) {
                d.put("elaboro", db.queryForObject("select nombre from cuenta where usuario = ?", String.class, u.usuario()));
            }
            d.putAll(fuentes(linea, faltan));
        } else {
            d = leer((String) f.actual.get("datos"));
        }
        var r = new LinkedHashMap<String, Object>();
        r.put("linea", linea);
        r.put("idNecesidad", f.linea.get("id_necesidad"));
        r.put("dependencia", f.linea.get("dependencia"));
        r.put("estado", f.estado());
        r.put("revision", f.revision());
        r.put("nota", f.actual == null ? "" : f.actual.get("nota"));
        r.put("datos", d);
        r.put("faltan", faltan);
        r.put("puedeEditar", u.enlace() && f.abierto());
        r.put("puedeDevolver", u.rol().equals("SG") && "REMITIDO".equals(f.estado()));
        r.put("historial", f.actual == null ? List.of() : db.queryForList("""
            select v.revision, v.estado, v.nota, v.instante, c.nombre autor, v.nombre_archivo archivo
            from memorando_version v join cuenta c on c.usuario = v.autor
            where v.memorando = ? order by v.revision desc
            """, f.id()));
        return r;
    }

    private void bloquear(long linea) {
        db.query("select pg_advisory_xact_lock(?)", rs -> {}, 75_000_000_000L + linea);
    }

    @PostMapping("/linea/{linea}")
    @Transactional
    Map<String, Object> guardar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, Object> entrada) {
        var u = auth.actor(p);
        bloquear(linea);
        var f = cargar(u, y, linea);
        permiso(u.enlace() && f.area().equals(u.area()));
        conflicto(String.valueOf(f.revision()).equals(String.valueOf(entrada.get("revision"))));
        validar(f.abierto(), "El memorando ya se remitió.");
        var d = new LinkedHashMap<String, Object>();
        for (String campo : CAMPOS) {
            String v = texto(entrada, campo).replaceAll("\\s+", " ");
            validar(!v.isEmpty(), "Diligencie quién remite, su cargo, quién elaboró y quién revisó.");
            validar(v.length() <= 200, "El campo " + campo + " es demasiado largo.");
            d.put(campo, v);
        }
        d.putAll(fuentes(linea, new ArrayList<>()));
        long id = f.actual != null ? f.id() : db.queryForObject(
                "insert into memorando (linea, vigencia, area) values (?, ?, ?) returning id",
                Long.class, linea, y, f.area());
        insertar(u, id, f.revision() + 1, "BORRADOR", d, null, null, "");
        return vista(u, linea, cargar(u, y, linea));
    }

    private void insertar(Actor u, long memorando, int revision, String estado, Map<String, Object> d,
            byte[] archivo, String nombre, String nota) {
        db.update("""
            insert into memorando_version (memorando, revision, estado, datos, archivo, nombre_archivo, autor, nota)
            values (?, ?, ?, ?::jsonb, ?, ?, ?, ?)
            """, memorando, revision, estado, escribir(d), archivo, nombre, u.usuario(), nota);
        auth.registrar(u, "MEMORANDO_" + estado, memorando + "/" + revision);
    }

    private Map<String, Object> completo(long linea, Ficha f) {
        validar(f.actual != null, "Guarde primero el memorando.");
        var faltan = new ArrayList<String>();
        var d = leer((String) f.actual.get("datos"));
        d.putAll(fuentes(linea, faltan));
        validar(faltan.isEmpty(), "Falta " + String.join(", ", faltan) + ".");
        validar(!d.get("nombre").toString().isBlank() && !d.get("documento").toString().isBlank()
                && !d.get("objeto").toString().isBlank() && d.get("valor").toString().matches("[1-9]\\d*"),
                "Los documentos anteriores no tienen nombre, cédula, objeto o valor.");
        return d;
    }

    @GetMapping("/linea/{linea}/word")
    ResponseEntity<byte[]> word(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        var d = f.abierto() ? completo(linea, f) : leer((String) f.actual.get("datos"));
        return descarga("Memorando_" + Carpetas.limpio((String) f.linea.get("id_necesidad")) + ".docx", DOCX,
                FormatoMemorando.generar(d, LocalDate.now(ZoneId.of("America/Bogota"))));
    }

    /** Permite cargar directamente el memorando firmado en PDF sin generarlo desde el formulario. */
    @PostMapping("/linea/{linea}/subir-pdf")
    @Transactional
    Map<String, Object> subirPdf(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam(defaultValue = "") String nota,
            @RequestParam MultipartFile archivo) throws IOException {
        var u = auth.actor(p);
        bloquear(linea);
        var f = cargar(u, y, linea);
        permiso(u.enlace() && f.area().equals(u.area()));
        validar(f.abierto(), "El memorando ya se remitió.");
        validar(archivo != null && !archivo.isEmpty() && archivo.getSize() <= 15 * 1024 * 1024,
                "Cargue un archivo PDF de hasta 15 MB.");
        byte[] pdf = archivo.getBytes();
        ListaSoportes.validarPdf(pdf);
        var d = new LinkedHashMap<String, Object>();
        d.putAll(fuentes(linea, new ArrayList<>()));
        long id = f.actual != null ? f.id() : db.queryForObject(
                "insert into memorando (linea, vigencia, area) values (?, ?, ?) returning id",
                Long.class, linea, y, f.area());
        String nombre = "Memorando_firmado_r" + (f.revision() + 1) + ".pdf";
        insertar(u, id, f.revision() + 1, "REMITIDO", d, pdf, nombre, nota.strip());
        carpetas.guardar(y, (String) f.linea.get("dependencia"), Objects.toString(d.get("nombre"), ""),
                (String) f.linea.get("id_necesidad"), "04_Memorando", nombre, pdf);
        return vista(u, linea, cargar(u, y, linea));
    }

    /** REMITIR: el área carga el firmado. RECIBIR y DEVOLVER: Secretaría General. */
    @PostMapping("/linea/{linea}/paso")
    @Transactional
    Map<String, Object> paso(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam String revision, @RequestParam String accion,
            @RequestParam(defaultValue = "") String nota,
            @RequestParam(required = false) MultipartFile archivo) throws IOException {
        var u = auth.actor(p);
        bloquear(linea);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "Guarde primero el memorando.");
        conflicto(String.valueOf(f.revision()).equals(revision));
        validar(nota.length() <= 4000, "La observación es demasiado larga.");
        if (accion.equals("RECIBIR")) {
            permiso(u.rol().equals("SG"));
            validar("REMITIDO".equals(f.estado()), "El memorando no está pendiente de recibo.");
            validar("APROBADO".equals(estado("estudio_plan", "estudio", linea)),
                    "La Oficina Asesora Jurídica aún no ha aprobado el estudio previo.");
            insertar(u, f.id(), f.revision() + 1, "RECIBIDO", leer((String) f.actual.get("datos")), null, null, nota.strip());
        } else if (accion.equals("DEVOLVER")) {
            permiso(u.rol().equals("SG"));
            validar("REMITIDO".equals(f.estado()), "El memorando no está remitido.");
            validar(!nota.isBlank(), "Escriba el motivo de la devolución.");
            insertar(u, f.id(), f.revision() + 1, "DEVUELTO", leer((String) f.actual.get("datos")), null, null, nota.strip());
        } else {
            permiso(u.enlace() && f.area().equals(u.area()));
            validar(accion.equals("REMITIR"), "Acción no válida.");
            validar("BORRADOR".equals(f.estado()), "Guarde los cambios antes de remitir.");
            var d = completo(linea, f);
            var sinEnviar = new ArrayList<String>();
            if (!Set.of("ENVIADO", "APROBADO").contains(estado("estudio_plan", "estudio", linea))) sinEnviar.add("el estudio previo");
            if (Set.of("BORRADOR", "DEVUELTO").contains(estado("solicitud_cdp", "solicitud", linea))) sinEnviar.add("la solicitud de CDP");
            if (!Set.of("FIRMADA", "CERTIFICADA").contains(estado("evaluacion_plan", "evaluacion", linea))) {
                sinEnviar.add("la evaluación de experiencia");
            }
            validar(sinEnviar.isEmpty(), "Falta enviar " + String.join(", ", sinEnviar) + ". Use «Enviar documentos».");
            var firmado = Firmado.leer(archivo);
            String nombre = "Memorando_firmado_r" + (f.revision() + 1) + firmado.extension();
            insertar(u, f.id(), f.revision() + 1, "REMITIDO", d, firmado.bytes(), nombre, nota.strip());
            carpetas.guardar(y, (String) f.linea.get("dependencia"), d.get("nombre").toString(),
                    (String) f.linea.get("id_necesidad"), "04_Memorando", nombre, firmado.bytes());
        }
        return vista(u, linea, cargar(u, y, linea));
    }

    @GetMapping("/linea/{linea}/archivo/{revision}")
    ResponseEntity<byte[]> archivo(Principal p, @PathVariable int y, @PathVariable long linea, @PathVariable int revision) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "No hay archivos.");
        var filas = db.queryForList("""
            select archivo, nombre_archivo from memorando_version
            where memorando = ? and revision = ? and archivo is not null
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
