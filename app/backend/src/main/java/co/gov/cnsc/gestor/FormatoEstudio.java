package co.gov.cnsc.gestor;

import java.io.*;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;
import org.xml.sax.helpers.DefaultHandler;

/** F-GC-003 V14. La generación siempre parte del original de la CNSC.
 * La lectura se hace sobre el texto del DOCX recibido, nunca sobre sus metadatos. */
final class FormatoEstudio {
    static final int MAX_DOCX = 10 * 1024 * 1024;
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String DOC = "word/document.xml";
    private static final String REL = "word/_rels/document.xml.rels";
    private static final String TIPO = "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml";
    private static final String CCE = "https://www.colombiacompra.gov.co/sites/default/files/manuales/cce_manual_riesgo_web.pdf";
    private static final String INVALIDO = "Seleccione un DOCX íntegro del formato F-GC-003 V14.";
    private static final String ACTIVO = "El DOCX contiene vínculos externos, campos o contenido activo no admitido.";
    private static final String PENDIENTE = "[por completar]";
    private static final String MARCA = "BORRADOR SIN FIRMA · Para revisión";
    private static final Pattern REFERENCIA = Pattern.compile(Pattern.quote(MARCA)
        + " · (\\d{4}|\\[por completar\\]) · Ref\\. (.+)");
    private static final Pattern BLANCOS = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern MARCADOR = Pattern.compile("(?i)[\\s._…–—\\-\\[\\]x]+|\\[por completar\\]");
    private static final Set<String> ACTIVOS = Set.of("altChunk", "subDoc", "object", "control", "OLEObject",
        "attachedTemplate", "mailMerge", "dataBinding", "script", "movie");
    private static final Set<String> CAMBIOS = Set.of("ins", "del", "moveFrom", "moveTo", "vanish",
        "webHidden", "specVanish", "txbxContent", "fldChar", "instrText", "fldSimple", "sdt", "drawing", "pict");

    private FormatoEstudio() {}

    private static void exigir(boolean ok, String mensaje) {
        if (!ok) throw new IllegalArgumentException(mensaje);
    }

    private static DocumentBuilder lector() throws Exception {
        var f = DocumentBuilderFactory.newDefaultNSInstance();
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        f.setAttribute("http://www.oracle.com/xml/jaxp/properties/maxElementDepth", "96");
        f.setExpandEntityReferences(false);
        f.setXIncludeAware(false);
        var parser = f.newDocumentBuilder();
        parser.setErrorHandler(new DefaultHandler());
        return parser;
    }

    private static Document xml(DocumentBuilder lector, byte[] contenido) throws Exception {
        exigir(contenido != null, INVALIDO);
        return lector.parse(new ByteArrayInputStream(contenido));
    }

    private static byte[] guardarXml(Document doc) throws Exception {
        var fabrica = TransformerFactory.newDefaultInstance();
        fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        fabrica.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        fabrica.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        var salida = new ByteArrayOutputStream();
        fabrica.newTransformer().transform(new DOMSource(doc), new StreamResult(salida));
        return salida.toByteArray();
    }

    /** Se acotan los bytes efectivos y se comprueba el directorio del ZIP, sin extraer archivos al disco. */
    private static Map<String,byte[]> abrir(byte[] docx) throws IOException {
        exigir(docx != null && docx.length >= 22 && docx.length <= MAX_DOCX, "Se requiere un DOCX de hasta 10 MB.");
        var partes = new LinkedHashMap<String,byte[]>();
        var nombres = new HashSet<String>();
        int disponible = 25 * 1024 * 1024;
        try (var zip = org.apache.commons.compress.archivers.zip.ZipFile.builder().setByteArray(docx).get()) {
            var entries = zip.getEntries();
            int cuenta = 0;
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String ruta = entry.getName();
                String min = ruta.toLowerCase(Locale.ROOT);
                exigir(++cuenta <= 200 && !entry.isUnixSymlink() && zip.canReadEntryData(entry)
                    && ruta.matches("[\\[\\]a-zA-Z0-9_./\\-]{1,240}") && !ruta.startsWith("/") && !ruta.contains("..")
                    && nombres.add(min), INVALIDO);
                if (entry.isDirectory()) continue;
                boolean esXml = ruta.endsWith(".xml") || ruta.endsWith(".rels");
                exigir((esXml || min.matches("(word/media/|docprops/thumbnail)[a-z0-9_.-]*\\.(png|jpg|jpeg)"))
                    && !min.contains("vba") && !min.contains("activex") && !min.contains("embeddings"), ACTIVO);
                int limite = Math.min(disponible, esXml ? 4 * 1024 * 1024 : MAX_DOCX);
                exigir(entry.getSize() >= 0 && entry.getSize() <= limite, "El DOCX supera los límites de lectura.");
                try (var in = zip.getInputStream(entry)) {
                    byte[] data = in.readNBytes(limite + 1);
                    var crc = new CRC32();
                    crc.update(data);
                    exigir(data.length == entry.getSize() && crc.getValue() == entry.getCrc(), INVALIDO);
                    disponible -= data.length;
                    partes.put(ruta, data);
                }
            }
        }
        exigir(partes.keySet().containsAll(Set.of("[Content_Types].xml", "_rels/.rels", DOC, REL)), INVALIDO);
        return partes;
    }

    private static byte[] empaquetar(Map<String,byte[]> partes) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            for (var parte : partes.entrySet()) {
                zip.putNextEntry(new ZipEntry(parte.getKey()));
                zip.write(parte.getValue());
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static Map<String,byte[]> original() throws IOException {
        try (var in = FormatoEstudio.class.getResourceAsStream("/estudios/F-GC-003.docx")) {
            if (in == null) throw new IOException("Falta el original F-GC-003.");
            return abrir(in.readAllBytes());
        }
    }

    private static List<Element> hijos(Node p) {
        var lista = new ArrayList<Element>();
        for (var n = p.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element e) lista.add(e);
        return lista;
    }

    private static List<Element> cuerpo(Document doc) {
        var raiz = doc.getDocumentElement();
        exigir(W.equals(raiz.getNamespaceURI()) && "document".equals(raiz.getLocalName()), INVALIDO);
        var body = raiz.getElementsByTagNameNS(W, "body");
        exigir(body.getLength() == 1, INVALIDO);
        return hijos(body.item(0));
    }

    private static String plano(Element e) {
        var out = new StringBuilder();
        var nodos = e.getElementsByTagNameNS(W, "*");
        for (int i = 0; i < nodos.getLength(); i++) {
            var n = nodos.item(i);
            switch (n.getLocalName()) {
                case "t" -> out.append(n.getTextContent());
                case "br", "cr" -> out.append('\n');
                case "tab" -> out.append(' ');
                case "noBreakHyphen" -> out.append('-');
            }
        }
        return out.toString().strip();
    }

    private static String simple(String s) {
        return BLANCOS.matcher(s).replaceAll(" ").strip();
    }

    private static String titulo(String s) {
        return Normalizer.normalize(simple(s), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
            .toLowerCase(Locale.ROOT).replaceFirst("^[0-9.]+\\s*", "").replaceFirst("[.:]+$", "").strip();
    }

    private static String dato(Map<String,Object> d, String nombre) {
        var valor = simple(Objects.toString(d.get(nombre), ""));
        exigir(valor.length() <= 32767 && valor.codePoints().allMatch(c -> c >= 32 && c != 65534 && c != 65535),
            "Revise el tamaño y los caracteres del campo " + nombre + ".");
        return valor.isEmpty() ? PENDIENTE : valor;
    }

    private static String valor(Map<String,Object> d) {
        String v = dato(d,"valor");
        if (PENDIENTE.equals(v)) return v;
        try {
            var pesos = new BigDecimal(v);
            exigir(pesos.signum() > 0 && pesos.stripTrailingZeros().scale() <= 0
                && pesos.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) <= 0, "Revise el valor contractual en pesos.");
            return "$" + NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CO")).format(pesos);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Indique el valor contractual en pesos enteros, sin separadores.");
        }
    }

    /** Conserva el estilo y la numeración de los párrafos de la plantilla. */
    private static void escribir(Element p, String texto) {
        var doc = p.getOwnerDocument();
        var r = doc.createElementNS(W, "w:r");
        var props = (Element)p.getElementsByTagNameNS(W, "r").item(0);
        if (props != null) {
            var estilo = props.getElementsByTagNameNS(W, "rPr").item(0);
            if (estilo != null) r.appendChild(estilo.cloneNode(true));
        }
        for (var e : hijos(p)) if (!e.getLocalName().equals("pPr")) p.removeChild(e);
        var t = doc.createElementNS(W, "w:t");
        t.setTextContent(texto);
        r.appendChild(t);
        p.appendChild(r);
    }

    private static Element copia(Element p, String contenido) {
        var nuevo = (Element)p.cloneNode(true);
        nuevo.removeAttributeNS("http://schemas.microsoft.com/office/word/2010/wordml", "paraId");
        nuevo.removeAttributeNS("http://schemas.microsoft.com/office/word/2010/wordml", "textId");
        escribir(nuevo,contenido);
        return nuevo;
    }

    private static void apartado(Element p, String contenido) {
        p.getParentNode().insertBefore(copia(p,contenido), p.getNextSibling());
    }

    private static void identificacion(List<Element> b, Map<String,Object> d) {
        var aviso = copia(b.get(102), MARCA + " · " + dato(d,"vigencia") + " · Ref. " + dato(d,"contrato"));
        b.getFirst().getParentNode().insertBefore(aviso,b.getFirst());
        escribir(b.get(3), "Consideraciones específicas de " + dato(d,"dependencia"));
        escribir(b.get(4), dato(d,"necesidadTexto"));
        escribir(b.get(5), dato(d,"justificacion"));
        if (!PENDIENTE.equals(dato(d,"entregables")))
            apartado(b.get(5), "Entregables previstos · " + dato(d,"entregables"));
        if (!PENDIENTE.equals(dato(d,"alcance"))) apartado(b.get(5), dato(d,"alcance"));
        escribir(b.get(6), "Relación con la planeación institucional de la vigencia " + dato(d,"vigencia")
            + ". [Cotejar el PEI y el acta de aprobación aplicable.]");
        var fila = (Element)b.get(7).getElementsByTagNameNS(W,"tr").item(1);
        var celdas = fila.getElementsByTagNameNS(W,"p");
        String[] valores = {dato(d,"objetivo"), dato(d,"estrategia"), dato(d,"meta"),
            "ID Necesidad " + dato(d,"idNecesidad"), "ID PAA " + dato(d,"idPaa"), "Objeto del plan · " + dato(d,"objetoPaa")};
        for (int i=0; i<valores.length; i++) escribir((Element)celdas.item(i),valores[i]);
        escribir(b.get(8), "[Verificar la inclusión en el Plan Anual de Adquisiciones, la sesión de Sala Plena, el acta y la comunicación.]");
        escribir(b.get(10), "[Si corresponde, registrar la decisión de Sala Plena, el número del acta y su fecha.]");
        escribir(b.get(28), "Referencia para los honorarios · " + dato(d,"honorarios")
            + ". [Verificar la tabla y el soporte de su aprobación.]");
        String[] campos = {"categoria","nivel","estudios","experiencia"};
        for (int i=0; i<campos.length; i++) {
            var p = b.get(29+i);
            escribir(p,plano(p).split(":")[0] + " · " + dato(d,campos[i]));
        }
        escribir(b.get(33), "Perfil propuesto · " + dato(d,"perfil")
            + ". [Precisar los núcleos de conocimiento y su relación con la necesidad.]");
        escribir(b.get(98), "Sí ___     No ___     [Pendiente de verificación con el PAA aprobado.]");
        escribir(b.get(100), "Dado en Bogotá D. C., el [fecha pendiente].");
        escribir(b.get(102), "[Sin firma]");
        escribir(b.get(104), "Proyectó · [por completar]");
    }

    private static String campo(Map<String,Object> d, String nombre) {
        return Objects.toString(d.get(nombre), "").strip();
    }

    private static String o(Map<String,Object> d, String nombre) {
        var v = campo(d, nombre);
        return v.isEmpty() ? "________" : v;
    }

    private static void quitar(List<Element> b, int... indices) {
        for (int i : indices) if (b.get(i).getParentNode() != null) b.get(i).getParentNode().removeChild(b.get(i));
    }

    /** Escribe con la letra de otro párrafo, para no heredar el rojo de las instrucciones de la plantilla. */
    private static void escribirComo(Element p, Element modelo, String texto) {
        escribir(p, texto);
        var run = (Element)p.getElementsByTagNameNS(W, "r").item(0);
        for (var e : hijos(run)) if (e.getLocalName().equals("rPr")) run.removeChild(e);
        var origen = (Element)modelo.getElementsByTagNameNS(W, "r").item(0);
        var estilo = origen == null ? null : origen.getElementsByTagNameNS(W, "rPr").item(0);
        if (estilo != null) run.insertBefore(estilo.cloneNode(true), run.getFirstChild());
    }

    /** Un párrafo por cada línea escrita, detrás del ancla y con su mismo estilo. */
    private static void parrafos(Element ancla, List<String> lineas) {
        var ultimo = ancla;
        for (var linea : lineas) {
            var nuevo = copia(ancla, linea);
            ultimo.getParentNode().insertBefore(nuevo, ultimo.getNextSibling());
            ultimo = nuevo;
        }
    }

    /** Párrafos corrientes (sin numeración ni viñeta) a continuación del ancla. */
    private static void corrientes(Element ancla, Element modelo, List<String> lineas) {
        var ultimo = ancla;
        for (var linea : lineas) {
            var nuevo = copia(modelo, linea);
            ultimo.getParentNode().insertBefore(nuevo, ultimo.getNextSibling());
            ultimo = nuevo;
        }
    }

    private static List<String> lineas(Object texto) {
        return Objects.toString(texto, "").lines().map(FormatoEstudio::simple).filter(s -> !s.isEmpty()).toList();
    }

    private static String enLetras(Object n) {
        var v = Objects.toString(n, "");
        if (!v.matches("\\d{1,15}") || Long.parseLong(v) == 0) return "";
        return FormatoCdp.letras(Long.parseLong(v)).toUpperCase(Locale.ROOT) + " (" + pesos(n, "") + ")";
    }

    /** Estudio completo a partir del plan: se llena todo y se retiran las instrucciones de diligenciamiento. */
    private static void delPlan(List<Element> b, Map<String,Object> d, String perfilOriginal) {
        int vigencia = Integer.parseInt(dato(d, "vigencia"));
        var normal = b.get(8);
        escribir(b.get(0), plano(b.get(0)).replace("de febrero de 2023 y", "de febrero de 2023 modificada por la "
            + "Resolución 3431 del 29 de abril de 2026 y"));

        var necesidad = lineas(d.get("necesidadTexto"));
        escribir(b.get(4), necesidad.isEmpty() ? PENDIENTE : necesidad.getFirst());
        if (necesidad.size() > 1) parrafos(b.get(4), necesidad.subList(1, necesidad.size()));
        String requiere = campo(d, "requiere");
        escribir(b.get(5), requiere.isEmpty() ? "Así las cosas, la CNSC requiere contratar: " + dato(d, "objeto")
            : "Así las cosas, la CNSC requiere la contratación de " + punto(requiere));
        quitar(b, 3);

        String plan = campo(d, "planEstrategico");
        escribir(b.get(6), (plan.isEmpty() ? "La presente necesidad se enmarca en el Plan Estratégico Institucional"
            : punto(plan).replaceFirst("\\.$", "")) + ", el cual se ve reflejado para la presente necesidad en el Plan "
            + "Anual de Adquisiciones, vigencia " + vigencia + ", conforme se evidencia en la siguiente tabla:");
        var fila = (Element)b.get(7).getElementsByTagNameNS(W, "tr").item(1);
        var celdas = fila.getElementsByTagNameNS(W, "p");
        String[] valores = {o(d, "objetivo"), campo(d, "estrategia").isEmpty() ? "N/A" : campo(d, "estrategia"),
            o(d, "meta"), "ID Necesidad No. " + o(d, "idNecesidad"), "ID PAA " + o(d, "idPaa"),
            "Objeto: " + o(d, "objetoPaa")};
        for (int i = 0; i < valores.length; i++) escribir((Element)celdas.item(i), valores[i]);
        escribir(b.get(8), "Esta necesidad está incluida en el Plan Anual de Adquisiciones, vigencia " + vigencia
            + ", el cual fue aprobado por la Sala Plena en sesión del " + o(d, "paaSesion") + ", según consta en el Acta No. "
            + o(d, "paaActa") + ", comunicada mediante Memorando " + o(d, "paaMemorando") + " de igual fecha.");

        quitar(b, 9, 11);
        if (campo(d, "salaActa").isEmpty()) quitar(b, 10);
        else escribirComo(b.get(10), normal, "Lo anterior fue aprobado de acuerdo al acta No. " + punto(campo(d, "salaActa")));
        String planta = switch (campo(d, "planta")) {
            case "1" -> "no hay personal de planta para ejecutar el servicio a contratar.";
            case "3" -> "no hay personal de planta que pueda desarrollar el objeto y obligaciones del contrato, debido "
                + "al grado de especialización que implica la contratación del servicio.";
            default -> "no hay personal de planta suficiente para ejecutar el servicio a contratar.";
        };
        escribirComo(b.get(12), normal, "Por último, es preciso señalar que " + planta);
        quitar(b, 13, 14);

        escribir(b.get(28), "En atención a lo informado por la Secretaría de Sesiones de la COMISIÓN mediante memorando No. "
            + o(d, "tablaMemorando") + ", la Sala de Comisionados aprobó la tabla de honorarios en sesión de Comisión del "
            + o(d, "tablaSesion") + ", según consta en acta No. " + o(d, "tablaActa") + ", así:");
        escribir(b.get(29), "Categoría: " + o(d, "categoria"));
        escribir(b.get(30), "Nivel: " + o(d, "nivel"));
        escribir(b.get(31), "Estudios: " + o(d, "estudios"));
        escribir(b.get(32), "Experiencia: " + o(d, "experiencia"));
        var futura = enLetras(d.get("futura"));
        if (!futura.isEmpty()) corrientes(b.get(32), normal, List.of(
            "Teniendo en cuenta que el presente contrato comprende un plazo de ejecución que se extiende a la vigencia "
            + (vigencia + 1) + ", amparado con vigencias futuras, y que a la fecha de elaboración del presente estudio previo "
            + "no se cuenta con la tabla de honorarios aprobada para dicha vigencia, los honorarios correspondientes a la "
            + "vigencia " + (vigencia + 1) + " se calcularán inicialmente con base en la tabla de honorarios aprobada para la "
            + "vigencia " + vigencia + ".",
            "Una vez se apruebe la tabla de honorarios para la vigencia " + (vigencia + 1) + ", se efectuarán los ajustes a "
            + "que haya lugar y, de resultar procedente, la adición contractual correspondiente, previa expedición del "
            + "certificado de disponibilidad presupuestal y con sujeción a los límites establecidos en el parágrafo del "
            + "artículo 40 de la Ley 80 de 1993."));

        String base = perfilOriginal.replace("(Establecer núcleos y no profesiones)",
            "disciplinas pertenecientes a los NBC de " + dato(d, "nbc"));
        base = base.replace("los servicios XXXXX", requiere.isEmpty() ? "los servicios descritos en el numeral 4.1"
            : "los servicios de " + requiere.replaceFirst("\\.$", ""));
        String proposito = campo(d, "proposito");
        base = proposito.isEmpty()
            ? base.replaceFirst(" con el propósito de adelantar.*$", ".")
            : base.replace("para XXXX.", "para " + punto(proposito));
        escribir(b.get(33), base);

        quitar(b, 54);
        String total = enLetras(d.get("valor"));
        escribir(b.get(53), plano(b.get(53)).replaceFirst("\\[valor en letras\\] PESOS MONEDA CORRIENTE \\([^)]*\\)",
            java.util.regex.Matcher.quoteReplacement(total)));
        var actual = enLetras(d.get("actual"));
        escribir(b.get(55), "Valor Vigencia " + vigencia + ": " + (actual.isEmpty() ? total : actual) + ".");
        if (futura.isEmpty()) quitar(b, 56);
        else escribir(b.get(56), "Valor Vigencia " + (vigencia + 1) + ": " + futura + ".");
        var pagos = lineas(d.get("formaPago"));
        corrientes(b.get(59), normal, pagos.isEmpty() ? List.of(PENDIENTE) : pagos);
        quitar(b, 59, 60, 61);
        escribirComo(b.get(63), b.get(62), plano(b.get(63)));

        quitar(b, 82, 83, 87);
        garantia(b, "SI".equals(d.get("poliza")));

        escribir(b.get(100), "Dado en Bogotá D.C., el " + o(d, "fechaTexto") + ".");
        escribir(b.get(102), o(d, "firmante").toUpperCase(Locale.ROOT));
        escribir(b.get(103), campo(d, "firmanteCargo").isEmpty() ? "Responsable de área" : campo(d, "firmanteCargo"));
        escribir(b.get(104), "Proyectó: " + o(d, "proyecto"));
        if (!campo(d, "aprobo").isEmpty()) parrafos(b.get(104), List.of("Aprobó: " + campo(d, "aprobo")));
    }

    private static final java.util.regex.Pattern CIFRA = java.util.regex.Pattern.compile(
            "[A-ZÁÉÍÓÚÑ][A-ZÁÉÍÓÚÑ ]+PESOS? (DE PESOS )?MONEDA CORRIENTE \\(\\$[\\d.]+\\)");

    /** Como en el formato diligenciado: la suma en letras y números va en negrilla. */
    private static void negritas(Element p) {
        String texto = plano(p);
        var m = CIFRA.matcher(texto);
        if (!m.find()) return;
        var modelo = (Element) p.getElementsByTagNameNS(W, "r").item(0).cloneNode(true);
        for (var e : hijos(p)) if (!e.getLocalName().equals("pPr")) p.removeChild(e);
        int desde = 0;
        do {
            tramo(p, modelo, texto.substring(desde, m.start()), false);
            tramo(p, modelo, m.group(), true);
            desde = m.end();
        } while (m.find());
        tramo(p, modelo, texto.substring(desde), false);
    }

    private static void tramo(Element p, Element modelo, String texto, boolean negrita) {
        if (texto.isEmpty()) return;
        var doc = p.getOwnerDocument();
        var r = (Element) modelo.cloneNode(true);
        Element estilo = null;
        for (var e : hijos(r)) {
            if (e.getLocalName().equals("rPr")) estilo = e;
            else r.removeChild(e);
        }
        if (negrita) {
            if (estilo == null) estilo = (Element) r.appendChild(doc.createElementNS(W, "w:rPr"));
            var previo = estilo.getElementsByTagNameNS(W, "rFonts").item(0);
            estilo.insertBefore(doc.createElementNS(W, "w:b"),
                    previo == null ? estilo.getFirstChild() : previo.getNextSibling());
        }
        var t = doc.createElementNS(W, "w:t");
        t.setAttributeNS("http://www.w3.org/XML/1998/namespace", "xml:space", "preserve");
        t.setTextContent(texto);
        r.appendChild(t);
        p.appendChild(r);
    }

    private static String punto(String s) {
        var t = simple(s);
        return t.endsWith(".") ? t : t + ".";
    }

    private static String pesos(Object n, String porDefecto) {
        var v = Objects.toString(n, "");
        if (!v.matches("\\d{1,15}") || Long.parseLong(v) == 0) return porDefecto;
        return "$" + NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CO")).format(Long.parseLong(v));
    }

    /** Deja únicamente la opción de garantías que corresponde. */
    private static void garantia(List<Element> b, boolean exige) {
        int uno=-1, dos=-1, fin=-1;
        for (int i=0; i<b.size(); i++) {
            var t = simple(plano(b.get(i)));
            if (t.equals("Opción 1:")) uno=i;
            if (t.equals("Opción 2:")) dos=i;
            if (dos>=0 && fin<0 && titulo(t).startsWith("proceso de contratacion cobijado")) fin=i;
        }
        if (uno<0 || dos<uno || fin<dos) throw new IllegalStateException("Revise la versión del original F-GC-003.");
        var sobran = new ArrayList<Element>();
        if (exige) sobran.addAll(b.subList(uno, dos+1));
        else { sobran.add(b.get(uno)); sobran.addAll(b.subList(dos, fin)); }
        for (var e : sobran) if (e.getParentNode()!=null) e.getParentNode().removeChild(e);
    }

    private static void contrato(List<Element> b, Map<String,Object> d) {
        var obj = dato(d,"objeto");
        var lista = Objects.toString(d.get("obligaciones"),"").lines()
            .map(FormatoEstudio::simple).filter(s -> !s.isEmpty()).toList();
        exigir(!MARCADOR.matcher(obj).matches() && !lista.isEmpty() && lista.size()<=200
                && lista.stream().allMatch(s -> !MARCADOR.matcher(s).matches() && s.length()<=32767),
            "Complete el objeto y las obligaciones específicas, una por línea.");
        escribir(b.get(38),obj);
        var base = b.get(45);
        for (var s : lista) base.getParentNode().insertBefore(copia(base,s),base);
        // Se retiran exclusivamente las instrucciones de diligenciamiento del numeral 4 y su línea de ejemplo.
        for (var i : List.of(39,43,44,45)) b.get(i).getParentNode().removeChild(b.get(i));
        escribir(b.get(49),plano(b.get(49)).replace("(definir el tiempo)",dato(d,"plazo")));
        escribir(b.get(53),plano(b.get(53)).replace("XXXXXXXXXX PESOS MONEDA CORRIENTE ($XXX)",
            "[valor en letras] PESOS MONEDA CORRIENTE (" + valor(d) + ")"));
        escribir(b.get(55),"Vigencia " + dato(d,"vigencia") + " · [importe si corresponde]");
        escribir(b.get(56),"Vigencia [año] · [importe si corresponde]");
        escribir(b.get(59),dato(d,"formaPago"));
        for (int i : List.of(60,61)) escribir(b.get(i),"Vigencia [año] · [distribución si corresponde]");
        if (!PENDIENTE.equals(dato(d,"supervision"))) apartado(b.get(65),"Propuesta del área · " + dato(d,"supervision"));
    }

    static byte[] generar(Map<String,Object> datos) {
        return generar(datos, false);
    }

    static byte[] generar(Map<String,Object> datos, boolean desdePlan) {
        try {
            var partes = original();
            var parser = lector();
            var doc = xml(parser,partes.get(DOC));
            var b = cuerpo(doc);
            if (b.size()!=106 || !titulo(plano(b.get(37))).equals("objeto") ||
                !titulo(plano(b.get(42))).equals("obligaciones especificas"))
                throw new IllegalStateException("Revise la versión del original F-GC-003.");
            var perfilOriginal = plano(b.get(33));
            if (!desdePlan) identificacion(b,datos);
            contrato(b,datos);
            if (desdePlan) delPlan(b,datos,perfilOriginal);
            var cuerpo = (Element) b.stream().filter(x -> x.getParentNode() != null).findFirst().orElseThrow().getParentNode();
            for (var x : hijos(cuerpo)) if (x.getLocalName().equals("p")) negritas(x);
            // El enlace institucional del modelo se conserva como referencia de texto.
            var enlace = (Element)doc.getElementsByTagNameNS(W,"hyperlink").item(0);
            if (enlace != null) {
                var parrafo = (Element)enlace.getParentNode();
                escribir(parrafo,plano(parrafo).replace("link de Colombia Compra Para",
                    "manual de Colombia Compra Eficiente (" + CCE + "). Para"));
            }
            var rels = xml(parser,partes.get(REL));
            for (var rel : hijos(rels.getDocumentElement()))
                if (CCE.equals(rel.getAttribute("Target"))) rels.getDocumentElement().removeChild(rel);
            partes.put(DOC,guardarXml(doc));
            partes.put(REL,guardarXml(rels));
            // El que sale del plan es el documento para firmar: va sin marca de borrador.
            if (!desdePlan) {
                var pie = xml(parser,partes.get("word/footer1.xml"));
                escribir((Element)pie.getElementsByTagNameNS(W,"p").item(0),MARCA);
                partes.put("word/footer1.xml",guardarXml(pie));
            }
            return empaquetar(partes);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo preparar el F-GC-003.",ex);
        }
    }

    private static void validarParte(String nombre, Document doc) {
        var all = doc.getElementsByTagName("*");
        exigir(all.getLength() <= 120000, "El documento es demasiado complejo.");
        for (int i=0; i<all.getLength(); i++) {
            var e = (Element)all.item(i);
            String k = e.getLocalName();
            exigir(!ACTIVOS.contains(k), ACTIVO);
            if (nombre.endsWith(".rels") && k.equals("Relationship")) {
                String dest = e.getAttribute("Target");
                String tipo = e.getAttribute("Type");
                boolean cce = nombre.equals(REL) && dest.equals(CCE) && tipo.equals(R + "/hyperlink");
                exigir(cce || (!"External".equalsIgnoreCase(e.getAttribute("TargetMode"))
                    && !dest.startsWith("//") && !dest.contains("\\") && !dest.contains(":")
                    && !tipo.toLowerCase(Locale.ROOT).matches(".*(activex|oleobject|vba|attachedtemplate|afchunk).*")), ACTIVO);
            }
            if (nombre.equals("[Content_Types].xml")) {
                String ct = e.getAttribute("ContentType").toLowerCase(Locale.ROOT);
                exigir(!ct.matches(".*(macroenabled|vbaproject|activex|oleobject).*"), ACTIVO);
            }
            if (k.equals("instrText") || k.equals("fldSimple")) {
                String codigo = k.equals("instrText") ? e.getTextContent() : e.getAttributeNS(W,"instr");
                exigir(simple(codigo).matches("(?i)(PAGE|NUMPAGES)( \\\\[*] MERGEFORMAT)?"), ACTIVO);
            }
        }
    }

    private static void verificarFormato(Map<String,Document> xmls) {
        exigir(hijos(xmls.get("[Content_Types].xml").getDocumentElement()).stream()
            .anyMatch(e -> ("/"+DOC).equals(e.getAttribute("PartName")) && TIPO.equals(e.getAttribute("ContentType"))), INVALIDO);
        var destino = hijos(xmls.get("_rels/.rels").getDocumentElement()).stream()
            .filter(e -> (R+"/officeDocument").equals(e.getAttribute("Type"))).toList();
        exigir(destino.size()==1 && destino.getFirst().getAttribute("Target").matches("/?word/document\\.xml"), INVALIDO);
        var refs = xmls.get(DOC).getElementsByTagNameNS(W,"headerReference");
        var relaciones = hijos(xmls.get(REL).getDocumentElement());
        exigir(refs.getLength()>0,INVALIDO);
        boolean valido=false;
        for (int i=0; i<refs.getLength(); i++) {
            String id = ((Element)refs.item(i)).getAttributeNS(R,"id");
            for (var e : relaciones) {
                if (!id.equals(e.getAttribute("Id")) || !(R+"/header").equals(e.getAttribute("Type"))) continue;
                String ruta = e.getAttribute("Target").replaceFirst("^/word/","");
                var hdr = xmls.get("word/"+ruta);
                exigir(hdr!=null,INVALIDO);
                String txt = titulo(plano(hdr.getDocumentElement())).replace(" ","");
                if (txt.contains("f-gc-003") && txt.contains("version:14fecha:26/11/2025")
                    && txt.contains("estudiospreviosdecontrataciondirecta")) valido=true;
            }
        }
        exigir(valido,"Conserve el encabezado del F-GC-003, versión 14 del 26/11/2025.");
    }

    private static int posicion(List<Element> b, String texto) {
        int indice=-1;
        for (int i=0; i<b.size(); i++) {
            var p=b.get(i);
            if (p.getLocalName().equals("p") && titulo(plano(p)).equals(texto)) {
                exigir(indice<0, "Hay títulos repetidos en el numeral 4. Revise el DOCX.");
                indice=i;
            }
        }
        exigir(indice>=0,"Conserve los títulos del F-GC-003. Falta el apartado de " + texto + ".");
        return indice;
    }

    private static String contenido(List<Element> b, int desde, int hasta, Set<String> guias, String separador) {
        var lineas = new ArrayList<String>();
        for (var p : b.subList(desde+1,hasta)) {
            if (Set.of("bookmarkStart","bookmarkEnd","proofErr").contains(p.getLocalName())) continue;
            exigir(p.getLocalName().equals("p"),"Use párrafos de texto para el objeto y las obligaciones.");
            var nodos = p.getElementsByTagNameNS(W,"*");
            for (int i=0;i<nodos.getLength();i++)
                exigir(!CAMBIOS.contains(nodos.item(i).getLocalName()),
                    "Revise las marcas de cambios y deje el numeral 4 en texto visible antes de cargarlo.");
            String s = plano(p);
            if (guias.contains(simple(s))) continue;
            s.lines().map(FormatoEstudio::simple).filter(l -> !l.isBlank()).forEach(lineas::add);
        }
        exigir(!lineas.isEmpty() && lineas.stream().noneMatch(s -> MARCADOR.matcher(s).matches()),
            "Complete el objeto y las obligaciones específicas del numeral 4 del F-GC-003.");
        return String.join(separador,lineas);
    }

    static Map<String,Object> leer(byte[] docx) {
        try {
            var partes=abrir(docx);
            var parser=lector();
            var xmls=new HashMap<String,Document>();
            for (var entry:partes.entrySet()) {
                String ruta=entry.getKey();
                if (!ruta.endsWith(".xml") && !ruta.endsWith(".rels")) continue;
                var doc=xml(parser,entry.getValue());
                validarParte(ruta,doc);
                if (Set.of("[Content_Types].xml","_rels/.rels",DOC,REL).contains(ruta) || ruta.startsWith("word/header"))
                    xmls.put(ruta,doc);
            }
            verificarFormato(xmls);
            var b=cuerpo(xmls.get(DOC));
            int seccion=posicion(b,"descripcion del objeto a contratar con sus especificaciones tecnicas");
            int objeto=posicion(b,"objeto");
            int contratista=posicion(b,"obligaciones del contratista");
            int especificas=posicion(b,"obligaciones especificas");
            int comunes=posicion(b,"obligaciones generales o comunes");
            exigir(seccion<objeto && objeto<contratista && contratista<especificas
                && especificas<comunes && comunes<posicion(b,"plazo"), "Revise el orden del numeral 4.");
            // Al cargar un estudio preparado fuera del gestor, excluir solo las instrucciones exactas del modelo.
            var modelo=cuerpo(xml(parser,original().get(DOC)));
            var instrucciones=Set.of(simple(plano(modelo.get(39))),simple(plano(modelo.get(43))),simple(plano(modelo.get(44))));
            Map<String,Object> datos = new LinkedHashMap<>();
            datos.put("objeto",contenido(b,objeto,contratista,instrucciones," "));
            datos.put("obligaciones",contenido(b,especificas,comunes,instrucciones,"\n"));
            // La referencia visible ayuda a detectar archivos cruzados. La autorización reside en el servidor.
            boolean marcada=false;
            for (var p : b) {
                if (!p.getLocalName().equals("p")) continue;
                String aviso = simple(plano(p));
                if (!aviso.startsWith(MARCA)) continue;
                var m=REFERENCIA.matcher(aviso);
                exigir(!marcada && m.matches(), "Revise la referencia y la vigencia de la copia del gestor.");
                marcada=true;
                if (!PENDIENTE.equals(m.group(1))) datos.put("vigenciaDocumento",m.group(1));
                if (!PENDIENTE.equals(m.group(2))) datos.put("contratoDocumento",m.group(2));
            }
            return datos;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException(INVALIDO);
        }
    }
}
