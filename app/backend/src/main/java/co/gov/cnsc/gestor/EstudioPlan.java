package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import static co.gov.cnsc.gestor.Presupuesto.descarga;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * Estudio previo a partir de una necesidad del plan. El área lo diligencia y lo envía; el enlace de la
 * OAJ designado para el área lo devuelve o carga la versión firmada.
 */
@RestController
@RequestMapping("/api/{y}/estudio-plan")
class EstudioPlan {
    private static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String ETAPA = "01_Estudio_previo";
    private static final Set<String> CONSULTAN = Set.of("JEFEOAJ", "OAP", "DAC", "SG", "CONSOLIDADOR");
    private static final List<String> CAMPOS = List.of("contratista", "perfil", "objeto", "plazo", "valor",
            "necesidadTexto", "nbc", "formaPago", "poliza", "obligaciones", "objetivo", "estrategia", "meta",
            "supervision", "requiere", "proposito", "planEstrategico", "idPaa", "paaSesion", "paaActa", "paaMemorando",
            "planta", "salaActa", "tablaMemorando", "tablaSesion", "tablaActa", "categoria", "nivel", "estudios",
            "experiencia", "mensual", "meses", "dias", "inicio", "fecha", "firmante", "firmanteCargo", "proyecto",
            "aprobo", "porcentajesCentros", "matrizRiesgos");
    private static final Map<String, String> OBLIGATORIOS = Map.of("objeto", "objeto", "plazo", "plazo",
            "valor", "valor", "necesidadTexto", "descripción de la necesidad", "nbc", "núcleo básico del conocimiento",
            "formaPago", "forma de pago", "poliza", "póliza", "obligaciones", "obligaciones");

    private final JdbcTemplate db;
    private final Gestor auth;
    private final ObjectMapper json;
    private final Carpetas carpetas;
    private final CotejoVrmService cotejoVrm;

    EstudioPlan(JdbcTemplate db, Gestor auth, ObjectMapper json, Carpetas carpetas, CotejoVrmService cotejoVrm) {
        this.db = db;
        this.auth = auth;
        this.json = json;
        this.carpetas = carpetas;
        this.cotejoVrm = cotejoVrm;
    }

    private static final String ACTUAL = """
        select e.id estudio, e.linea, v.revision, v.estado, v.datos::text datos, v.nota, v.instante
        from estudio_plan e join lateral (select * from estudio_plan_version z where z.estudio = e.id
          order by z.revision desc limit 1) v on true
        """;

    @GetMapping
    Map<String, Object> bandeja(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        permiso(u.enlace() || u.rol().equals("OAJ") || CONSULTAN.contains(u.rol()));
        var filas = db.queryForList("""
            select l.id linea, l.id_necesidad "idNecesidad", l.area, a.nombre dependencia, l.prioridad,
              v.estado, v.revision, v.instante, v.datos->>'objeto' objeto, v.datos->>'contratista' contratista,
              j.usuario revisor, j.nombre "nombreRevisor"
            from estudio_plan e
            join linea_plan l on l.id = e.linea
            join area a on a.codigo = e.area
            join lateral (select * from estudio_plan_version z where z.estudio = e.id
              order by z.revision desc limit 1) v on true
            left join enlace_juridico j on j.vigencia = e.vigencia and j.area = e.area
            where e.vigencia = ? order by v.instante desc
            """, y);
        filas.removeIf(f -> !visible(u, (String) f.get("area"), (String) f.get("estado"), (String) f.get("revisor")));
        var r = new LinkedHashMap<String, Object>();
        r.put("filas", filas);
        r.put("jefe", u.rol().equals("JEFEOAJ"));
        if (u.rol().equals("JEFEOAJ")) {
            r.put("asignaciones", db.queryForList("""
                select a.codigo area, a.nombre dependencia, coalesce(j.usuario, '') usuario
                from area a left join enlace_juridico j on j.area = a.codigo and j.vigencia = ? order by a.codigo
                """, y));
            r.put("juridicos", db.queryForList("select usuario, nombre from cuenta where activa and rol = 'OAJ' order by nombre"));
        }
        return r;
    }

    private static boolean visible(Actor u, String area, String estado, String revisor) {
        if (u.enlace()) return area.equals(u.area());
        if (u.rol().equals("OAJ")) return u.usuario().equals(revisor) && Set.of("ENVIADO", "APROBADO").contains(estado);
        if (u.rol().equals("JEFEOAJ")) return estado != null && !"BORRADOR".equals(estado);
        // Si el estudio fue devuelto o no ha sido aprobado, ninguna otra área debe verlo hasta que pase a APROBADO.
        return CONSULTAN.contains(u.rol()) && "APROBADO".equals(estado);
    }

    private record Ficha(Map<String, Object> linea, Map<String, Object> actual, String revisor) {
        String area() { return (String) linea.get("area"); }
        String estado() { return actual == null ? null : (String) actual.get("estado"); }
        int revision() { return actual == null ? 0 : (int) actual.get("revision"); }
    }

    private Ficha cargar(Actor u, int y, long linea) {
        var lineas = db.queryForList("""
            select l.id, l.id_necesidad, l.area, l.origen, l.activa, l.datos::text datos, a.nombre dependencia
            from linea_plan l join area a on a.codigo = l.area where l.id = ? and l.vigencia = ?
            """, linea, y);
        permiso(!lineas.isEmpty());
        var l = lineas.getFirst();
        var actual = db.queryForList(ACTUAL + " where e.linea = ?", linea);
        var revisor = db.queryForList("select usuario from enlace_juridico where vigencia = ? and area = ?",
                String.class, y, l.get("area"));
        var f = new Ficha(l, actual.isEmpty() ? null : actual.getFirst(), revisor.isEmpty() ? null : revisor.getFirst());
        // Sin estudio aún, solo la propia área puede abrirlo.
        permiso(f.actual == null ? u.enlace() && f.area().equals(u.area()) : visible(u, f.area(), f.estado(), f.revisor));
        return f;
    }

    /** Campos que suelen repetirse entre estudios de una misma dependencia. */
    private static final List<String> REPETIDOS = List.of("necesidadTexto", "requiere", "proposito", "planEstrategico",
            "objetivo", "estrategia", "meta", "paaSesion", "paaActa", "paaMemorando", "planta", "salaActa",
            "tablaMemorando", "tablaSesion", "tablaActa", "nbc", "obligaciones", "poliza", "supervision", "firmante",
            "firmanteCargo", "proyecto", "aprobo");

    /** Textos de muestra: el estudio de referencia y, encima, el último estudio de la dependencia. */
    private Map<String, Object> ejemplos(String area, long linea, int y, Map<String, Object> plan) {
        var e = referencia(y);
        e.computeIfPresent("necesidadTexto", (k, v) -> {
            String proyecto = frase(plan.get("proyecto")), actividad = frase(plan.get("actividad"));
            return v.toString().lines()
                    .filter(l -> !l.contains("{proyecto}") || !proyecto.isEmpty() && !actividad.isEmpty())
                    .map(l -> l.replace("{proyecto}", proyecto).replace("{actividad}",
                            actividad.isEmpty() ? "" : Character.toLowerCase(actividad.charAt(0)) + actividad.substring(1)))
                    .collect(java.util.stream.Collectors.joining("\n"));
        });
        var previo = db.queryForList("""
            select v.datos::text from estudio_plan p join lateral (select * from estudio_plan_version z
              where z.estudio = p.id order by z.revision desc limit 1) v on true
            where p.area = ? and p.linea <> ? and p.vigencia = ? order by v.instante desc limit 1
            """, String.class, area, linea, y);
        if (!previo.isEmpty()) {
            var d = leer(previo.getFirst());
            for (String campo : REPETIDOS)
                if (!Objects.toString(d.get(campo), "").isBlank()) e.put(campo, d.get(campo));
        }
        return e;
    }

    private Map<String, Object> referencia(int y) {
        try (var in = EstudioPlan.class.getResourceAsStream("/estudios/ejemplo-estudio.json")) {
            var e = leer(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            // Los actos del plan estratégico y del PAA son de 2026; la tabla 2027 tiene los suyos.
            if (y != 2026) List.of("planEstrategico", "paaSesion", "paaActa", "paaMemorando", "tablaMemorando",
                    "tablaSesion", "tablaActa").forEach(e::remove);
            if (y == 2027) {
                e.put("tablaMemorando", "2026RI004695 del 17 de diciembre de 2026");
                e.put("tablaSesion", "17 de diciembre de 2026");
                e.put("tablaActa", "102");
            }
            return e;
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** «DESARROLLO_INTEGRAL_DE_…» del plan como texto corriente. */
    private static String frase(Object valor) {
        String s = Objects.toString(valor, "").replace('_', ' ').strip();
        if (s.equals(s.toUpperCase(Locale.ROOT)) && !s.isEmpty())
            s = s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT);
        return s;
    }

    /** «Prof H», «Exp B», «Tecn A», «Asist A» o código directo «3F» al código de la tabla de honorarios. */
    private static String codigoTarifa(Object categoria) {
        String raw = Objects.toString(categoria, "").strip().toUpperCase(Locale.ROOT);
        if (raw.matches("[1-4][A-I]")) return raw;
        var m = java.util.regex.Pattern.compile("(?i)^\\s*(asis|tec|t\u00e9c|prof|exp)\\p{L}*\\.?\\s*([A-I])\\s*$")
                .matcher(raw);
        if (!m.matches()) return "";
        String tipo = m.group(1).toLowerCase(Locale.ROOT);
        String numero = tipo.equals("asis") ? "1" : tipo.startsWith("t") ? "2" : tipo.equals("prof") ? "3" : "4";
        return numero + m.group(2).toUpperCase(Locale.ROOT);
    }

    private Map<String, Object> tarifa(int y, Object categoria) {
        var filas = db.queryForList("""
            select perfil, codigo, mensual, formacion, experiencia from tarifa where vigencia = ? and codigo = ?
            """, y, codigoTarifa(categoria));
        if (filas.size() != 1) return Map.of();
        var t = filas.getFirst();
        String perfil = t.get("perfil").toString();
        return Map.of("categoria", perfil.replaceFirst("\\s+[A-I]$", ""), "nivel", t.get("codigo").toString().substring(1),
                "estudios", t.get("formacion"), "experiencia", t.get("experiencia"), "perfil", perfil.replaceFirst("^\\d\\s+", ""),
                "mensual", t.get("mensual").toString().replaceFirst("\\.\\d+$", ""));
    }

    /** Todo lo que el plan de necesidades y el PAA ya dicen de la línea; el resto, con ejemplo para ajustar. */
    private Map<String, Object> delPlan(Ficha f, int y) {
        var plan = leer((String) f.linea.get("datos"));
        var d = new LinkedHashMap<String, Object>();
        for (String campo : CAMPOS) d.put(campo, "");
        d.putAll(ejemplos(f.area(), (long) f.linea.get("id"), y, plan));
        for (String campo : List.of("objeto", "contratista", "idPaa"))
            d.put(campo, Objects.toString(plan.get(campo), ""));
        d.put("valor", Objects.toString(plan.get("total"), "").replaceFirst("\\.\\d+$", ""));
        tarifa(y, plan.get("categoria")).forEach((k, v) -> d.put(k, Objects.toString(v, "")));
        String mensual = Objects.toString(plan.get("mensual"), "").replaceFirst("\\.\\d+$", "");
        // El honorario por defecto es el de la tabla: otro valor exige autorización de la Sala Plena.
        if (!mensual.isEmpty() && Objects.toString(d.get("mensual"), "").isEmpty()) d.put("mensual", mensual);
        if (plan.get("duracion") != null) {
            var duracion = new BigDecimal(plan.get("duracion").toString());
            int meses = duracion.intValue();
            int dias = duracion.subtract(BigDecimal.valueOf(meses)).multiply(BigDecimal.valueOf(30))
                    .setScale(0, java.math.RoundingMode.HALF_UP).intValue();
            if (dias == 30) { meses++; dias = 0; }
            d.put("meses", Integer.toString(meses));
            d.put("dias", Integer.toString(dias));
            d.put("plazo", duracion.stripTrailingZeros().toPlainString().replace('.', ',') + " meses");
        }
        String mes = Objects.toString(plan.get("mes"), "");
        if (mes.matches("[1-9]|1[0-2]")) d.put("inicio", y + "-" + (mes.length() == 1 ? "0" : "") + mes);
        return d;
    }

    @GetMapping("/linea/{linea}")
    Map<String, Object> ver(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        return vista(u, y, cargar(u, y, linea));
    }

    /** Lo guardado, completando las casillas que el estudio todavía no tenía. */
    private Map<String, Object> datos(Ficha f, int y) {
        if (f.actual == null) return delPlan(f, y);
        var guardado = leer((String) f.actual.get("datos"));
        if ("ENVIADO".equals(f.estado()) || "APROBADO".equals(f.estado())) return guardado;
        var d = delPlan(f, y);
        // Un borrador anterior al cálculo conserva la forma de pago que ya tenía escrita.
        if (!guardado.containsKey("mensual") && !Objects.toString(guardado.get("formaPago"), "").isBlank())
            d.put("mensual", "");
        for (var campo : List.of("salaActa", "tablaMemorando", "tablaSesion", "tablaActa", "paaSesion", "paaActa",
                "paaMemorando")) {
            if (marcador(guardado.get(campo))) guardado.remove(campo);
        }
        if (Objects.toString(guardado.get("formaPago"), "").contains("El valor del contrato es hasta")) {
            guardado.remove("formaPago");
            guardado.remove("mensual");
        }
        // El honorario precargado desde el plan cede ante el de la tabla vigente.
        String delPlanMensual = Objects.toString(leer((String) f.linea.get("datos")).get("mensual"), "")
                .replaceFirst("\\.\\d+$", "");
        if (delPlanMensual.equals(guardado.get("mensual"))) guardado.remove("mensual");
        d.putAll(guardado);
        d.put("necesidadTexto", necesidadPropia(d.get("necesidadTexto")));
        d.put("obligaciones", sinNumeros(unir(d.get("obligaciones"))));
        return d;
    }

    private Map<String, Object> vista(Actor u, int y, Ficha f) {
        var r = new LinkedHashMap<String, Object>();
        r.put("linea", f.linea.get("id"));
        r.put("idNecesidad", f.linea.get("id_necesidad"));
        r.put("dependencia", f.linea.get("dependencia"));
        r.put("plan", leer((String) f.linea.get("datos")));
        r.put("estado", f.estado());
        r.put("revision", f.revision());
        r.put("nota", f.actual == null ? "" : f.actual.get("nota"));
        r.put("datos", datos(f, y));
        r.put("ejemplos", ejemplos(f.area(), (long) f.linea.get("id"), y, leer((String) f.linea.get("datos"))));
        r.put("honorarioTabla", tarifa(y, leer((String) f.linea.get("datos")).get("categoria")).get("mensual"));
        r.put("reglas", ReglasObligaciones.REGLAS);
        r.put("hayRevisor", f.revisor != null);
        r.put("puedeEditar", u.enlace() && !"ENVIADO".equals(f.estado()) && !"APROBADO".equals(f.estado()));
        r.put("puedeRevisar", u.rol().equals("OAJ") && "ENVIADO".equals(f.estado()));
        r.put("vrm", cotejoVrm.ultimo((long) f.linea.get("id")));
        r.put("historial", f.actual == null ? List.of() : db.queryForList("""
            select v.revision, v.estado, v.nota, v.instante, c.nombre autor, v.nombre_archivo archivo
            from estudio_plan_version v join cuenta c on c.usuario = v.autor
            where v.estudio = ? order by v.revision desc
            """, f.actual.get("estudio")));
        return r;
    }

    private void bloquear(long linea) {
        db.query("select pg_advisory_xact_lock(?)", rs -> {}, 72_000_000_000L + linea);
    }

    private Ficha paraEditar(Actor u, int y, long linea, Object revision) {
        bloquear(linea);
        var f = cargar(u, y, linea);
        permiso(u.enlace() && f.area().equals(u.area()));
        conflicto(String.valueOf(f.revision()).equals(String.valueOf(revision)));
        validar(!"ENVIADO".equals(f.estado()) && !"APROBADO".equals(f.estado()),
                "El estudio ya se envió a la Oficina Asesora Jurídica.");
        return f;
    }

    @PostMapping("/linea/{linea}")
    @Transactional
    Map<String, Object> guardar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, Object> entrada) {
        var u = auth.actor(p);
        var f = paraEditar(u, y, linea, entrada.get("revision"));
        var d = new LinkedHashMap<String, Object>();
        for (String campo : CAMPOS) {
            String v = texto(entrada, campo);
            validar(v.length() <= 24000 && v.chars().noneMatch(c -> c < 32 && c != 9 && c != 10 && c != 13),
                    "Revise el contenido de " + campo + ".");
            d.put(campo, v);
        }
        d.put("obligaciones", sinNumeros(Objects.toString(d.get("obligaciones"), "")));
        PlazoEstudio.calcular(d);
        validar(d.get("fecha").toString().matches("|\\d{4}-\\d{2}-\\d{2}"), "Revise la fecha del estudio.");
        validar(Set.of("", "SI", "NO").contains(d.get("poliza")), "Indique si lleva póliza.");
        validar(d.get("valor").toString().matches("\\d{0,15}"), "Escriba el valor en pesos, sin puntos ni decimales.");
        long estudio = f.actual != null ? (long) f.actual.get("estudio") : db.queryForObject(
                "insert into estudio_plan (linea, vigencia, area) values (?, ?, ?) returning id",
                Long.class, linea, y, f.area());
        insertar(u, estudio, f.revision() + 1, "BORRADOR", d, null, null, "");
        return vista(u, y, cargar(u, y, linea));
    }

    private void insertar(Actor u, long estudio, int revision, String estado, Map<String, Object> d,
            byte[] archivo, String nombre, String nota) {
        db.update("""
            insert into estudio_plan_version (estudio, revision, estado, datos, archivo, nombre_archivo, autor, nota)
            values (?, ?, ?, ?::jsonb, ?, ?, ?, ?)
            """, estudio, revision, estado, escribir(d), archivo, nombre, u.usuario(), nota);
        auth.registrar(u, "ESTUDIO_" + estado, estudio + "/" + revision);
    }

    private byte[] word(Ficha f, int y) {
        var d = leer((String) f.actual.get("datos"));
        var falta = new TreeSet<String>();
        OBLIGATORIOS.forEach((campo, nombre) -> {
            if (Objects.toString(d.get(campo), "").isBlank()) falta.add(nombre);
        });
        validar(falta.isEmpty(), "Falta diligenciar: " + String.join(", ", falta) + ".");
        var plan = leer((String) f.linea.get("datos"));
        d.put("necesidadTexto", necesidadPropia(d.get("necesidadTexto")));
        d.put("obligaciones", sinNumeros(Objects.toString(d.get("obligaciones"), "")));
        for (var campo : List.of("salaActa", "tablaMemorando", "tablaSesion", "tablaActa", "paaSesion", "paaActa",
                "paaMemorando"))
            if (marcador(d.get(campo))) d.put(campo, "");
        d.put("vigencia", y);
        d.put("contrato", f.linea.get("id_necesidad"));
        d.put("idNecesidad", f.linea.get("id_necesidad"));
        if (Objects.toString(d.get("idPaa"), "").isBlank()) d.put("idPaa", plan.get("idPaa"));
        d.put("objetoPaa", plan.get("objeto"));
        d.put("dependencia", f.linea.get("dependencia"));
        var reparto = PlazoEstudio.vigencias(d, y);
        if (reparto != null) {
            d.put("actual", Long.toString(reparto[0]));
            d.put("futura", Long.toString(reparto[1]));
        } else {
            // La distribución por vigencia del plan solo vale si el valor no se cambió.
            boolean mismoValor = Objects.toString(plan.get("total"), "").equals(d.get("valor"));
            d.put("actual", mismoValor ? plan.get("actual") : d.get("valor"));
            d.put("futura", mismoValor ? plan.get("futura") : null);
        }
        tarifa(y, plan.get("categoria")).forEach((k, v) -> {
            if (Objects.toString(d.get(k), "").isBlank()) d.put(k, v);
        });
        String fecha = Objects.toString(d.get("fecha"), "");
        if (!fecha.isBlank()) {
            var dia = java.time.LocalDate.parse(fecha);
            d.put("fechaTexto", PlazoEstudio.cantidad(dia.getDayOfMonth()) + " de "
                    + dia.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.forLanguageTag("es-CO"))
                    + " de " + dia.getYear());
        }
        return FormatoEstudio.generar(d, true);
    }

    private static boolean marcador(Object v) {
        String s = Objects.toString(v, "").strip();
        return s.isEmpty() || s.matches("(?i)x{2,}");
    }

    /** Quita de la necesidad los párrafos que el formato ya escribe, cuando se pegó el apartado completo. */
    static String necesidadPropia(Object texto) {
        return unir(texto).lines()
                .filter(l -> !l.startsWith("La Comisión Nacional del Servicio Civil (CNSC), fue creada")
                        && !l.startsWith("Así las cosas, la CNSC requiere")
                        && !l.startsWith("De conformidad con lo aprobado en sesión"))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private static String sinNumeros(String texto) {
        return texto.lines().map(l -> l.replaceFirst("^\\s*\\d{1,2}[.)]\\s*", "").strip())
                .filter(l -> !l.isEmpty()).collect(java.util.stream.Collectors.joining("\n"));
    }

    /** El texto pegado desde un PDF llega cortado por renglones: se vuelven a armar los párrafos. */
    static String unir(Object texto) {
        var parrafos = new ArrayList<String>();
        boolean aparte = true;
        String anterior = "";
        for (String renglon : Objects.toString(texto, "").split("\\R")) {
            String l = renglon.strip();
            if (l.isEmpty()) { aparte = true; continue; }
            boolean sigue = !aparte && !l.matches("\\d{1,2}[.)].*") && (Character.isLowerCase(l.charAt(0))
                    || anterior.length() >= 60 && !anterior.matches(".*[.:;!?\u201d\"]$"));
            if (sigue) parrafos.set(parrafos.size() - 1, parrafos.getLast() + " " + l);
            else parrafos.add(l);
            anterior = l;
            aparte = false;
        }
        return String.join("\n", parrafos);
    }

    private void archivar(int y, Ficha f, Map<String, Object> d, String archivo, byte[] contenido) {
        carpetas.guardar(y, (String) f.linea.get("dependencia"), Objects.toString(d.get("contratista"), ""),
                (String) f.linea.get("id_necesidad"), ETAPA, archivo, contenido);
    }

    /** Descarga el formato oficial Word F-GC-003 V14 (26/11/2025) diligenciado con los datos del estudio. */
    @GetMapping("/linea/{linea}/word")
    ResponseEntity<byte[]> descargarWord(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "Guarde primero el estudio.");
        String idNec = Carpetas.limpio((String) f.linea.get("id_necesidad"));
        return descarga("F-GC-003_Estudio_previo_" + idNec + "_r" + f.revision() + ".docx", DOCX, word(f, y));
    }

    /** Descarga el último PDF firmado en el flujo; si aún no hay firmado, genera un PDF resumen. */
    @GetMapping("/linea/{linea}/pdf")
    ResponseEntity<byte[]> descargarPdf(Principal p, @PathVariable int y, @PathVariable long linea) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "Guarde primero el estudio.");
        // Si ya existe un PDF firmado en el flujo, siempre se entrega el último cargado con sus firmas.
        var firmado = db.queryForList("""
            select archivo, nombre_archivo from estudio_plan_version
            where estudio = ? and archivo is not null and nombre_archivo ilike '%.pdf'
            order by revision desc limit 1
            """, f.actual.get("estudio"));
        if (!firmado.isEmpty()) {
            byte[] bytes = (byte[]) firmado.getFirst().get("archivo");
            String nombre = Objects.toString(firmado.getFirst().get("nombre_archivo"),
                    "Estudio_previo_" + Carpetas.limpio((String) f.linea.get("id_necesidad")) + ".pdf");
            return descarga(nombre, "application/pdf", bytes);
        }
        var d = leer((String) f.actual.get("datos"));
        String idNec = Carpetas.limpio((String) f.linea.get("id_necesidad"));
        var secciones = new ArrayList<String[]>();
        secciones.add(new String[]{"Dependencia", Objects.toString(f.linea.get("dependencia"), "")});
        secciones.add(new String[]{"Necesidad / ID PAA", idNec + " / " + Objects.toString(d.get("idPaa"), "")});
        secciones.add(new String[]{"Contratista", Objects.toString(d.get("contratista"), "")});
        secciones.add(new String[]{"Objeto", Objects.toString(d.get("objeto"), "")});
        secciones.add(new String[]{"Descripción de la necesidad", Objects.toString(d.get("necesidadTexto"), "")});
        secciones.add(new String[]{"Perfil / Categoría / Nivel",
                Objects.toString(d.get("perfil"), "") + " · " + Objects.toString(d.get("categoria"), "") + " · " + Objects.toString(d.get("nivel"), "")});
        secciones.add(new String[]{"Estudios requeridos", Objects.toString(d.get("estudios"), "")});
        secciones.add(new String[]{"Experiencia requerida", Objects.toString(d.get("experiencia"), "")});
        secciones.add(new String[]{"NBC", Objects.toString(d.get("nbc"), "")});
        secciones.add(new String[]{"Valor / Honorarios mensuales",
                Objects.toString(d.get("valor"), "") + " / " + Objects.toString(d.get("mensual"), "")});
        secciones.add(new String[]{"Plazo", Objects.toString(d.get("plazo"), "")});
        secciones.add(new String[]{"Forma de pago", Objects.toString(d.get("formaPago"), "")});
        secciones.add(new String[]{"Obligaciones", Objects.toString(d.get("obligaciones"), "")});
        secciones.add(new String[]{"Póliza", Objects.toString(d.get("poliza"), "")});
        secciones.add(new String[]{"Supervisión", Objects.toString(d.get("supervision"), "")});
        secciones.add(new String[]{"Responsable de área",
                Objects.toString(d.get("firmante"), "") + " · " + Objects.toString(d.get("firmanteCargo"), "")});
        secciones.add(new String[]{"Proyectó / Aprobó",
                Objects.toString(d.get("proyecto"), "") + " / " + Objects.toString(d.get("aprobo"), "")});
        byte[] pdf = PdfFormato.generar("F-GC-003 V14", "Estudios Previos · Contratación Directa",
                "Vigencia " + y + " · Revisión " + f.revision(), secciones);
        return descarga("Estudio_previo_" + idNec + "_r" + f.revision() + ".pdf", "application/pdf", pdf);
    }

    @PostMapping("/linea/{linea}/enviar")
    @Transactional
    Map<String, Object> enviar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestBody Map<String, Object> entrada) {
        return enviar(auth.actor(p), y, linea, entrada.get("revision"), null);
    }

    /**
     * Permite cargar un estudio previo ya elaborado (PDF o Word), extraer su texto para ejecutar el análisis
     * de obligaciones/subordinación y dejarlo en BORRADOR editable antes de guardarlo y enviarlo.
     */
    @PostMapping("/linea/{linea}/cargar-existente")
    @Transactional
    Map<String, Object> cargarExistente(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam MultipartFile archivo) throws IOException {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        permiso(u.enlace() && f.area().equals(u.area()));
        validar(!"APROBADO".equals(f.estado()), "El estudio previo ya está aprobado.");
        validar(!archivo.isEmpty() && archivo.getSize() <= 15 * 1024 * 1024, "Cargue un PDF o Word (.docx) de hasta 15 MB.");
        byte[] bytes = archivo.getBytes();
        boolean pdf = esPdf(bytes);
        validar(pdf || esDocx(bytes, archivo), "El archivo debe ser PDF o Word (.docx).");

        // Extraer texto del PDF o Word para prellenar campos y ejecutar el análisis en pantalla.
        String extraido = extraerTexto(bytes, pdf);
        var d = datos(f, y);
        extraerCampos(extraido, d);

        long estudio = f.actual != null ? (long) f.actual.get("estudio") : db.queryForObject("""
            insert into estudio_plan (linea, vigencia, area) values (?, ?, ?) returning id
            """, Long.class, linea, y, f.area());
        int rev = f.revision() + 1;
        String nombre = "Estudio_previo_cargado_r" + rev + (pdf ? ".pdf" : ".docx");
        // Se conserva en BORRADOR para que el usuario revise el análisis y edite antes de guardar/enviar.
        insertar(u, estudio, rev, "BORRADOR", d, bytes, nombre, "Cargado para revisión y edición antes de enviar");
        archivar(y, f, d, nombre, bytes);
        return vista(u, y, cargar(u, y, linea));
    }

    private static String extraerTexto(byte[] bytes, boolean pdf) {
        try {
            if (pdf) {
                try (var doc = org.apache.pdfbox.Loader.loadPDF(bytes)) {
                    return new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
                }
            }
            try (var doc = new org.apache.poi.xwpf.usermodel.XWPFDocument(new java.io.ByteArrayInputStream(bytes))) {
                var sb = new StringBuilder();
                for (var par : doc.getParagraphs()) sb.append(par.getText()).append('\n');
                for (var tbl : doc.getTables())
                    for (var row : tbl.getRows())
                        for (var cell : row.getTableCells()) sb.append(cell.getText()).append('\n');
                return sb.toString();
            }
        } catch (Exception e) {
            return "";
        }
    }

    private static void extraerCampos(String texto, Map<String, Object> d) {
        if (texto == null || texto.isBlank()) return;
        String norm = texto.replace('\r', '\n');
        // Extraer bloque de obligaciones específicas si aparece en el documento.
        var mObl = java.util.regex.Pattern.compile("(?is)(?:4\\.2\\.1\\s*)?obligaciones\\s+espec[ií]ficas\\s*:?(.{20,6000}?)(?:4\\.2\\.2|obligaciones\\s+generales|4\\.3\\s+plazo)").matcher(norm);
        if (mObl.find()) {
            var lineas = new ArrayList<String>();
            for (String l : mObl.group(1).split("\n")) {
                String limpia = l.replaceFirst("^\\s*\\d{1,2}[.)]\\s*", "").strip();
                if (limpia.length() >= 10) lineas.add(limpia);
            }
            if (!lineas.isEmpty()) d.put("obligaciones", String.join("\n", lineas));
        }
        // Extraer objeto si está presente y el campo aún está vacío.
        if (Objects.toString(d.get("objeto"), "").isBlank()) {
            var mObj = java.util.regex.Pattern.compile("(?is)4\\.1\\s+objeto\\s*:?\\s*(.{20,1200}?)(?:4\\.2|obligaciones)").matcher(norm);
            if (mObj.find()) d.put("objeto", mObj.group(1).replaceAll("\\s+", " ").strip());
        }
        // Extraer NBC si aparece en el texto y aún está vacío.
        if (Objects.toString(d.get("nbc"), "").isBlank()) {
            var mNbc = java.util.regex.Pattern.compile("(?is)NBC\\s+de\\s+([^,.;\\n]{4,180})").matcher(norm);
            if (mNbc.find()) d.put("nbc", mNbc.group(1).replaceAll("\\s+", " ").strip());
        }
    }

    @PostMapping("/linea/{linea}/enviar-firmado")
    @Transactional
    Map<String, Object> enviarFirmado(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam String revision, @RequestParam MultipartFile archivo) throws IOException {
        validar(!archivo.isEmpty() && archivo.getSize() <= 10 * 1024 * 1024, "Cargue el estudio firmado (PDF o Word, hasta 10 MB).");
        byte[] firmado = archivo.getBytes();
        validar(esPdf(firmado) || esDocx(firmado, archivo), "El archivo firmado debe ser PDF o Word (.docx).");
        return enviar(auth.actor(p), y, linea, revision, firmado);
    }

    private static boolean esPdf(byte[] c) {
        return c.length > 4 && new String(c, 0, 5).equals("%PDF-");
    }

    private static boolean esDocx(byte[] c, MultipartFile archivo) {
        return c.length > 4 && c[0] == 'P' && c[1] == 'K'
                && Objects.toString(archivo.getOriginalFilename(), "").toLowerCase(Locale.ROOT).endsWith(".docx");
    }

    private Map<String, Object> enviar(Actor u, int y, long linea, Object revision, byte[] firmado) {
        var f = paraEditar(u, y, linea, revision);
        validar("BORRADOR".equals(f.estado()), "Guarde los cambios antes de enviar.");
        validar(f.revisor != null, "La jefatura de la OAJ aún no ha designado enlace para su dependencia.");
        var bloqueadas = ReglasObligaciones.bloqueadas(leer((String) f.actual.get("datos")).get("obligaciones"));
        validar(bloqueadas.isEmpty(), "Ajuste las obligaciones con riesgo de subordinación: " + bloqueadas + ".");
        byte[] generado = word(f, y);
        byte[] contenido = firmado == null ? generado : firmado;
        var d = leer((String) f.actual.get("datos"));
        String nombre = firmado == null ? "Estudio_previo_r" + (f.revision() + 1) + ".docx"
                : "Estudio_previo_firmado_area_r" + (f.revision() + 1) + (esPdf(firmado) ? ".pdf" : ".docx");
        insertar(u, (long) f.actual.get("estudio"), f.revision() + 1, "ENVIADO", d, contenido, nombre, "");
        archivar(y, f, d, nombre, contenido);
        return vista(u, y, cargar(u, y, linea));
    }

    @PostMapping("/linea/{linea}/revisar")
    @Transactional
    Map<String, Object> revisar(Principal p, @PathVariable int y, @PathVariable long linea,
            @RequestParam String revision, @RequestParam String accion,
            @RequestParam(defaultValue = "") String nota,
            @RequestParam(required = false) MultipartFile archivo) throws IOException {
        var u = auth.actor(p);
        bloquear(linea);
        var f = cargar(u, y, linea);
        permiso(u.rol().equals("OAJ") && u.usuario().equals(f.revisor));
        conflicto(String.valueOf(f.revision()).equals(revision));
        validar("ENVIADO".equals(f.estado()), "El estudio no está pendiente de revisión.");
        validar(nota.length() <= 4000, "La observación es demasiado larga.");
        var d = leer((String) f.actual.get("datos"));
        long estudio = (long) f.actual.get("estudio");
        if ("DEVOLVER".equals(accion)) {
            validar(!nota.isBlank(), "Escriba el motivo de la devolución.");
            insertar(u, estudio, f.revision() + 1, "DEVUELTO", d, null, null, nota.strip());
        } else {
            validar("APROBAR".equals(accion), "Seleccione devolver o aprobar.");
            validar(archivo != null && !archivo.isEmpty() && archivo.getSize() <= 10 * 1024 * 1024,
                    "Cargue el estudio firmado (PDF o Word, hasta 10 MB).");
            byte[] contenido = archivo.getBytes();
            boolean pdf = contenido.length > 4 && new String(contenido, 0, 5).equals("%PDF-");
            boolean docx = contenido.length > 4 && contenido[0] == 'P' && contenido[1] == 'K'
                    && Objects.toString(archivo.getOriginalFilename(), "").toLowerCase(Locale.ROOT).endsWith(".docx");
            validar(pdf || docx, "El archivo firmado debe ser PDF o Word (.docx).");
            String nombre = "Estudio_previo_firmado_r" + (f.revision() + 1) + (pdf ? ".pdf" : ".docx");
            insertar(u, estudio, f.revision() + 1, "APROBADO", d, contenido, nombre, nota.strip());
            archivar(y, f, d, nombre, contenido);
            // Disparador automático y pasivo del VRM al regresar firmado/aprobado el estudio previo de la OAJ.
            cotejoVrm.ejecutarYGuardar(linea, y, "Al aprobar estudio previo (OAJ)");
        }
        return vista(u, y, cargar(u, y, linea));
    }

    @GetMapping("/linea/{linea}/archivo/{revision}")
    ResponseEntity<byte[]> archivo(Principal p, @PathVariable int y, @PathVariable long linea, @PathVariable int revision) {
        var u = auth.actor(p);
        var f = cargar(u, y, linea);
        validar(f.actual != null, "No hay archivos.");
        var filas = db.queryForList("""
            select archivo, nombre_archivo from estudio_plan_version
            where estudio = ? and revision = ? and archivo is not null
            """, f.actual.get("estudio"), revision);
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
