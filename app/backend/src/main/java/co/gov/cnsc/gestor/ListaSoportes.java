package co.gov.cnsc.gestor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdfparser.PDFParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;

/** Los roles identifican a quien registra la evidencia, no sustituyen a su emisor o firmante. */
public final class ListaSoportes {
    private ListaSoportes() {}

    private static final String P = "P-GC-004 V7, p. 7, n.º ";
    private static final String CONTROL = "P-GC-004 V7, p. 11, actividad 7";
    private static final String COMPLEMENTO = "Complementario del piloto 0.9.1, src/lib/reglas.ts, SOPORTES";
    private static final Set<String> CONDICIONALES = Set.of("01","02","03","OAJ_PROFESIONAL");
    private static final Set<String> PARA_CERTIFICAR = Set.of("08","10","TH_SIGEP","TH_PLANTA");
    private static final Set<String> FIRMA_CANDIDATO = Set.of("13","14");

    private static Map<String,Object> punto(String codigo, String titulo, String rol, String fuente) {
        return Map.of("codigo",codigo,"titulo",titulo,"rol",rol,"fuente",fuente,
                "condicional",CONDICIONALES.contains(codigo),"opcional",codigo.startsWith("COMP_"),
                "certificacion",PARA_CERTIFICAR.contains(codigo),"firmaCandidato",FIRMA_CANDIDATO.contains(codigo));
    }

    private static final List<Map<String,Object>> CATALOGO = List.of(
        punto("01","Justificación de contrato con el mismo objeto · F-GC-010","ENLACE",P+"1 y pp. 6–7"),
        punto("02","Autorización de contrato con el mismo objeto · F-GC-008","SG",P+"2 y pp. 6–7"),
        punto("03","Memorando de autorización de Sala para contratar","ENLACE",P+"3 y p. 10, actividad 5"),
        punto("04","Estudios previos de contratación directa · F-GC-003","ENLACE",P+"4 y p. 10, actividad 4"),
        punto("05","Memorando de solicitud de CDP","ENLACE",P+"5"),
        punto("06","Solicitud de CDP · F-GF-001","ENLACE",P+"6 y p. 10, actividad 6"),
        punto("07","CDP o vigencias futuras, o ambos","OAJ",P+"7 y pp. 11–12, actividades 8 y 9"),
        punto("08","Evaluación de experiencia · F-GC-007","ENLACE",P+"8 y p. 6"),
        punto("09","Certificado de idoneidad e inexistencia de personal en planta · F-GC-009","SG",P+"9 y p. 6"),
        punto("10","Hoja de vida del SIGEP","CANDIDATO",P+"10 y p. 6"),
        punto("11","Bienes y rentas","CANDIDATO",P+"11"),
        punto("12","Resolución de cláusulas comunes aplicable","OAJ",P+"12"),
        punto("13","Autorización expresa de recolección y tratamiento de datos personales","CANDIDATO",P+"13"),
        punto("14","Acuerdo de confidencialidad y no divulgación","CANDIDATO",P+"14"),

        punto("TH_SIGEP","Cotejo de SIGEP y sus soportes, inhabilidades e incompatibilidades y hoja de vida firmada por la jefatura de Talento Humano",
                "TH","P-GC-004 V7, pp. 6 y 11, actividad 7"),
        punto("TH_PLANTA","Soporte de la verificación de inexistencia de personal en planta","TH","P-GC-004 V7, p. 6"),
        punto("OAJ_FISCAL","Verificación de antecedentes fiscales","OAJ",CONTROL),
        punto("OAJ_DISCIPLINARIO","Verificación de antecedentes disciplinarios","OAJ",CONTROL),
        punto("OAJ_JUDICIAL","Verificación de antecedentes judiciales","OAJ",CONTROL),
        punto("OAJ_PROFESIONAL","Verificación de antecedentes profesionales","OAJ",CONTROL),
        punto("OAJ_REDAM","Consulta del Registro de Deudores Alimentarios Morosos (REDAM)","OAJ",CONTROL),
        punto("OAJ_RNMC","Consulta del Registro Nacional de Medidas Correctivas (RNMC)","OAJ",CONTROL),

        punto("COMP_IDENTIDAD","Cédula u otro documento de identidad","CANDIDATO",COMPLEMENTO),
        punto("COMP_FORMACION","Soportes de formación académica","CANDIDATO",COMPLEMENTO),
        punto("COMP_EXPERIENCIA","Certificaciones de experiencia","CANDIDATO",COMPLEMENTO),
        punto("COMP_TARJETA","Tarjeta o matrícula profesional, si aplica","CANDIDATO",COMPLEMENTO)
    );

    public static List<Map<String,Object>> catalogo() { return CATALOGO; }

    private static final int MAX_BYTES = 15 * 1024 * 1024;
    private static final int MAX_REFERENCIAS = 500_000;
    private static final Set<String> CLAVES_ACTIVAS = Set.of("AA","JS","JavaScript","Launch","XFA",
            "EmbeddedFiles","EF","AF","RichMediaContent","RichMediaSettings","3DD","Collection","Movie","Sound");
    private static final Set<String> ACCIONES = Set.of("JavaScript","Launch","GoToR","GoToE","URI","SubmitForm",
            "ResetForm","ImportData","Sound","Movie","Rendition","RichMediaExecute","Thread","Hide","Named",
            "SetOCGState","Trans","GoTo3DView");
    private static final Set<String> TIPOS_ACTIVOS = Set.of("EmbeddedFile","Filespec","FileAttachment",
            "RichMedia","3D","Screen","Movie","Sound","Rendition");

    private static final String ESTATICO = "Use un PDF estático, sin acciones externas, scripts, multimedia ni adjuntos.";
    private static final String PROTEGIDO = "El PDF está protegido. Aporte una copia autorizada sin cifrado.";
    private static final String INVALIDO = "Se requiere un PDF completo, legible y con al menos una página.";

    public static void validarPdf(byte[] datos) {
        if (datos == null || datos.length < 12) throw new IllegalArgumentException(INVALIDO);
        if (datos.length > MAX_BYTES) throw new IllegalArgumentException("El PDF excede 15 MiB.");
        int fin = datos.length;
        while (fin > 0 && " \t\r\n\f".indexOf(datos[fin-1]) >= 0) fin--;
        if (fin < 12 || !new String(datos,0,9,StandardCharsets.US_ASCII).matches("%PDF-(1\\.[0-7]|2\\.0)[\\r\\n]")
                || !new String(datos,fin-5,5,StandardCharsets.US_ASCII).equals("%%EOF"))
            throw new IllegalArgumentException(INVALIDO);

        try (var entrada = new RandomAccessReadBuffer(datos);
             PDDocument pdf = new PDFParser(entrada).parse(false)) {
            var documento = pdf.getDocument();
            if (pdf.isEncrypted() || documento.getTrailer().containsKey("Encrypt")) throw new Rechazo(PROTEGIDO);
            if (documento.getXrefTable().size() > MAX_REFERENCIAS) throw new Rechazo(INVALIDO);
            revisarObjetos(documento.getTrailer());
            revisarPaginas(pdf.getDocumentCatalog().getCOSObject());
        } catch (InvalidPasswordException ex) {
            throw new IllegalArgumentException(PROTEGIDO);
        } catch (Rechazo ex) {
            throw new IllegalArgumentException(ex.getMessage());
        } catch (IOException | RuntimeException | StackOverflowError ex) {
            // Nunca devolver al cliente mensajes de análisis que incluyan datos del soporte.
            throw new IllegalArgumentException(INVALIDO);
        }
    }

    private static final class Rechazo extends IOException {
        Rechazo(String mensaje) { super(mensaje); }
    }

    /** PDFBox resuelve nombres codificados y objetos indirectos, incluidos los comprimidos. */
    private static void revisarObjetos(COSDictionary raiz) throws Rechazo {
        Set<COSBase> vistos = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<COSBase> pendientes = new ArrayDeque<>();
        pendientes.push(raiz);
        int presupuesto = MAX_REFERENCIAS;
        while (!pendientes.isEmpty()) {
            COSBase dato = pendientes.pop();
            if (!vistos.add(dato)) continue;
            if (dato instanceof COSObject ref) {
                var valor = ref.getObject();
                if (valor == null || --presupuesto < 0) throw new Rechazo(INVALIDO);
                pendientes.push(valor);
            } else if (dato instanceof COSArray lista) {
                if ((presupuesto -= lista.size()) < 0) throw new Rechazo(INVALIDO);
                for (int i=0; i<lista.size(); i++) pendientes.push(lista.get(i));
            } else if (dato instanceof COSDictionary dic) {
                if ((presupuesto -= dic.size()) < 0) throw new Rechazo(INVALIDO);
                String accion = dic.getNameAsString("S","");
                if (ACCIONES.contains(accion) || TIPOS_ACTIVOS.contains(dic.getNameAsString("Type",""))
                        || TIPOS_ACTIVOS.contains(dic.getNameAsString("Subtype",""))
                        || ("Action".equals(dic.getNameAsString("Type")) && !"GoTo".equals(accion))
                        || (dic instanceof COSStream && dic.containsKey("F"))) throw new Rechazo(ESTATICO);
                if (dic.containsKey("OpenAction")) {
                    var inicio = dic.getDictionaryObject("OpenAction");
                    if (!(inicio instanceof COSArray) && !(inicio instanceof COSDictionary a
                            && "GoTo".equals(a.getNameAsString("S")))) throw new Rechazo(ESTATICO);
                }
                for (var e : dic.entrySet()) {
                    if (CLAVES_ACTIVAS.contains(e.getKey().getName())) throw new Rechazo(ESTATICO);
                    pendientes.push(e.getValue());
                }
            }
        }
    }

    /** Comprueba las hojas reales sin confiar exclusivamente en el contador del árbol de páginas. */
    private static void revisarPaginas(COSDictionary catalogo) throws Rechazo {
        if (!"Catalog".equals(catalogo.getNameAsString("Type"))
                || !(catalogo.getDictionaryObject("Pages") instanceof COSDictionary raiz)
                || !"Pages".equals(raiz.getNameAsString("Type"))) throw new Rechazo(INVALIDO);
        Set<COSDictionary> vistos = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<COSDictionary> pendientes = new ArrayDeque<>();
        pendientes.push(raiz);
        int hojas = 0;
        while (!pendientes.isEmpty()) {
            var pagina = pendientes.pop();
            if (!vistos.add(pagina)) throw new Rechazo(INVALIDO);
            if ("Page".equals(pagina.getNameAsString("Type"))) {
                hojas++;
            } else if ("Pages".equals(pagina.getNameAsString("Type"))
                    && pagina.getDictionaryObject("Kids") instanceof COSArray hijos && hijos.size()>0) {
                for (int i=0; i<hijos.size(); i++) {
                    if (!(hijos.getObject(i) instanceof COSDictionary hijo)) throw new Rechazo(INVALIDO);
                    pendientes.push(hijo);
                }
            } else throw new Rechazo(INVALIDO);
        }
        if (hojas == 0 || hojas != raiz.getInt(COSName.COUNT)) throw new Rechazo(INVALIDO);
    }
}
