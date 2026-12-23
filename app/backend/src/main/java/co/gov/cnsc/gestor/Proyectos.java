package co.gov.cnsc.gestor;

import java.io.*;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.function.Predicate;

import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.*;
import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.*;

/** Redacción de proyectos anuales. No asigna número, firma, fecha ni estado administrativo. */
public final class Proyectos {
    private Proyectos() {}

    private static final Locale CO = Locale.forLanguageTag("es-CO");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' uuuu", CO);
    private static final int ANCHO = 10000;
    private static final String MARCA = "PROYECTO SIN FIRMA";
    private static final String TINTA = "192630";
    private static final String ROJO = "8F2724";

    private record Fila(String clase, String codigo, String concepto, String recurso, BigInteger valor) {
        boolean nacion() { return recurso.equals("10") || recurso.equals("NACION"); }
        boolean ingreso() { return clase.equals("INGRESO"); }
        String capitulo() {
            if (ingreso()) return "INGRESO";
            return codigo.split("-", 2)[0];
        }
        String fuente() {
            return switch (recurso) {
                case "10" -> "10 Nación";
                case "20" -> "20 Propios";
                case "21" -> "21 Propios";
                case "NACION" -> "Nación";
                case "PROPIOS" -> "Propios";
                case "TOTAL" -> "Total";
                default -> recurso;
            };
        }
    }

    private static String t(Map<?, ?> m, String campo) {
        return Objects.toString(m.get(campo), "").strip().replaceAll("[\\p{Cntrl}]+", " ");
    }

    private static String pesos(BigInteger valor) {
        return NumberFormat.getIntegerInstance(CO).format(valor);
    }

    private static String fecha(String valor) {
        try { return LocalDate.parse(valor).format(FECHA); }
        catch (DateTimeParseException ex) { return ""; }
    }

    private static Map<?, ?> acto(Map<?, ?> datos, String tipo) {
        Map<?, ?> resultado = null;
        if (datos.get("actos") instanceof List<?> actos) {
            for (Object a : actos) if (a instanceof Map<?, ?> m && tipo.equals(t(m, "tipo"))) {
                if (resultado != null) throw new IllegalArgumentException("Hay más de un registro para " + tipo + ".");
                resultado = m;
            }
        }
        return resultado == null ? Map.of() : resultado;
    }

    private static List<Fila> filas(Map<?, ?> acto) {
        List<Fila> f = new ArrayList<>();
        Set<List<String>> claves = new HashSet<>();
        if (!(acto.get("partidas") instanceof List<?> partidas)) return f;
        for (Object p : partidas) {
            if (!(p instanceof Map<?, ?> m)) throw new IllegalArgumentException("Partida presupuestal incompleta.");
            String clase = t(m, "clase"), codigo = t(m, "codigo"), origen = t(m, "recurso"), nombre = t(m, "nombre");
            if (!Set.of("INGRESO","GASTO").contains(clase) || codigo.isBlank() || nombre.isBlank() || origen.isBlank())
                throw new IllegalArgumentException("Revise clase, código, concepto y recurso de la partida " + codigo + ".");
            if (!claves.add(List.of(clase, codigo, origen)))
                throw new IllegalArgumentException("Partida repetida en " + t(acto,"tipo") + ". Revise " + codigo + " y su recurso " + origen + ".");
            String cadena = t(m, "valor");
            if (!cadena.matches("\\d{1,22}(?:\\.0{1,10})?"))
                throw new IllegalArgumentException("El importe de " + codigo + " debe expresarse en pesos enteros no negativos.");
            f.add(new Fila(clase, codigo, nombre, origen, new BigDecimal(cadena).toBigIntegerExact()));
        }
        return f;
    }

    private static BigInteger suma(List<Fila> filas, Predicate<Fila> filtro) {
        return filas.stream().filter(filtro).map(Fila::valor).reduce(BigInteger.ZERO, BigInteger::add);
    }

    private static void comparar(List<Fila> f, List<Fila> origen, String etiqueta) {
        if (origen.isEmpty()) return;
        for (String clase : List.of("GASTO", "INGRESO")) {
            Predicate<Fila> esClase = x -> x.clase.equals(clase);
            if (origen.stream().noneMatch(esClase)) continue;
            if (!suma(f, esClase).equals(suma(origen, esClase)))
                throw new IllegalArgumentException("El total de " + clase.toLowerCase(CO) + " no coincide con " + etiqueta + ".");
            for (String recurso : List.of("NACION", "20", "21")) {
                Predicate<Fila> fuente = recurso.equals("NACION") ? Fila::nacion : x -> x.recurso.equals(recurso);
                Predicate<Fila> filtro = esClase.and(fuente);
                // En la ley se consolidan 20 y 21 como PROPIOS. Ausencia de una fuente detallada equivale
                // a cero solo cuando ambos cuadros desglosan todas las fuentes a ese mismo nivel.
                Set<String> agregados = recurso.equals("NACION") ? Set.of("TOTAL") : Set.of("TOTAL","PROPIOS");
                Predicate<Fila> agregado = esClase.and(x -> agregados.contains(x.recurso));
                if (f.stream().noneMatch(agregado) && origen.stream().noneMatch(agregado)
                        && !suma(f, filtro).equals(suma(origen, filtro)))
                    throw new IllegalArgumentException("Diferencia frente a " + etiqueta + " en " + clase + ", recurso " + recurso + ".");
            }
            if (clase.equals("GASTO")) {
                for (String cap : List.of("A","B","C")) {
                    Predicate<Fila> partida = x -> x.capitulo().equals(cap);
                    if (!suma(f, partida).equals(suma(origen, partida)))
                        throw new IllegalArgumentException("La apropiación de " + cap + " difiere de " + etiqueta + ".");
                }
            }
        }
    }

    private static boolean verificado(Map<?, ?> a) {
        return Boolean.TRUE.equals(a.get("verificado")) && !t(a,"numero").isEmpty()
            && !fecha(t(a,"fecha")).isEmpty() && !t(a,"archivo").isEmpty();
    }

    private static String referencia(String nombre, Map<?, ?> a) {
        String num = t(a,"numero"), dia = fecha(t(a,"fecha"));
        return nombre + " " + (num.isEmpty() ? "[número pendiente]" : num)
                + " del " + (dia.isEmpty() ? "[fecha pendiente]" : dia);
    }

    public static byte[] generar(int vigencia, String tipo, Map<String,Object> expediente) {
        if (!"ADOPCION".equals(tipo) && !"DESAGREGACION".equals(tipo))
            throw new IllegalArgumentException("Elija adopción o desagregación.");
        if (expediente == null || !Integer.toString(vigencia).equals(t(expediente,"vigencia")))
            throw new IllegalArgumentException("El expediente corresponde a otra vigencia.");
        boolean adopta = "ADOPCION".equals(tipo);
        var anual = acto(expediente, "LEY");
        var decreto = acto(expediente, "DECRETO");
        var adopcion = acto(expediente, "ADOPCION");
        var actual = acto(expediente, tipo);
        var filas = filas(actual);
        if (filas.isEmpty()) throw new IllegalArgumentException("Diligencie las partidas del proyecto antes de generar el documento.");
        var ingresos = filas.stream().filter(Fila::ingreso).toList();
        var gastos = filas.stream().filter(f -> !f.ingreso()).toList();
        BigInteger total = suma(ingresos, f -> true);
        if (total.signum() <= 0 || !total.equals(suma(gastos, f -> true)))
            throw new IllegalArgumentException("El proyecto requiere ingresos y gastos positivos e iguales al peso.");
        if (filas.stream().noneMatch(f->f.recurso.equals("TOTAL"))
                && !suma(ingresos, Fila::nacion).equals(suma(gastos, Fila::nacion)))
            throw new IllegalArgumentException("Los aportes de la Nación difieren entre ingresos y gastos.");
        comparar(filas, filas(anual), "el presupuesto nacional de la vigencia");
        comparar(filas, filas(decreto), "el decreto de liquidación");
        if (!adopta) comparar(filas, filas(adopcion), "la adopción");

        boolean porDecreto = "DECRETO".equals(t(anual, "instrumento"));
        if (porDecreto && !t(anual,"numero").isBlank() && t(anual,"numero").equals(t(decreto,"numero"))
                && t(anual,"fecha").equals(t(decreto,"fecha")))
            throw new IllegalArgumentException("El decreto que expide el presupuesto anual y el decreto de liquidación deben identificarse por separado.");
        String refAnual = referencia(porDecreto ? "el Decreto" : "la Ley", anual);
        String refDecreto = referencia("el Decreto", decreto);
        String detalle = adopta ? "Adopción" : "Desagregación";
        String monto = "$" + pesos(total);
        BigInteger funcionamiento = suma(gastos, f -> f.capitulo().equals("A"));
        BigInteger inversion = suma(gastos, f -> f.capitulo().equals("C"));
        BigInteger otros = total.subtract(funcionamiento).subtract(inversion);
        String sesion = t(expediente, "sesion"), fechaSesion = fecha(t(expediente, "fechaSesion"));
        String soporte = t(expediente, "soporte");
        boolean historico = verificado(actual);
        String epigrafe = adopta
            ? "Por la cual se adopta el presupuesto de ingresos, gastos de funcionamiento e inversión de la Comisión Nacional del Servicio Civil para la vigencia fiscal " + vigencia
            : "Por la cual se desagrega el presupuesto de ingresos y gastos de la Comisión Nacional del Servicio Civil para la vigencia fiscal comprendida entre el 1 de enero y el 31 de diciembre de " + vigencia;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            formato(doc, detalle, vigencia, historico);
            titulo(doc, "RESOLUCIÓN N.º [por asignar]");
            centro(doc, "[Fecha de expedición]", 10, false, false);
            centro(doc, "“" + epigrafe + "”", 11, false, true);
            if (historico)
                alerta(doc, "Ejercicio de referencia con un acto ya incorporado. No procede una segunda expedición.");
            if (!verificado(anual) || !verificado(decreto) || (!adopta && !verificado(adopcion))) {
                List<String> pendientes = new ArrayList<>();
                if (!verificado(anual)) pendientes.add("presupuesto nacional");
                if (!verificado(decreto)) pendientes.add("decreto de liquidación y anexo");
                if (!adopta && !verificado(adopcion)) pendientes.add("resolución de adopción");
                alerta(doc, "Cifras provisionales. Falta verificar " + String.join(", ",pendientes) + ".");
            }
            titulo(doc, adopta ? "LA COMISIÓN NACIONAL DEL SERVICIO CIVIL" : "QUIEN EJERCE LA PRESIDENCIA DE LA COMISIÓN NACIONAL DEL SERVICIO CIVIL");
            String facultades = adopta
                ? "En ejercicio de sus facultades constitucionales y legales, en especial las previstas en el artículo 130 de la Constitución Política, el artículo 7 de la Ley 909 de 2004, el Decreto 111 de 1996, el artículo 25 del Acuerdo CNSC 164 de 2011 y el numeral 2 del artículo 3 del Acuerdo CNSC 75 de 2023, y"
                : "En ejercicio de las facultades previstas en el artículo 130 de la Constitución Política, el artículo 26 del Acuerdo CNSC 164 de 2011 y el numeral 18 del artículo 12 del Acuerdo CNSC 75 de 2023, en concordancia con los artículos 2.8.1.5.3 y 2.9.1.2.7 del Decreto 1068 de 2015, y";
            centro(doc, facultades, 11, false, false);
            titulo(doc, "CONSIDERANDO");
            cuerpo(doc, "Que el artículo 130 de la Constitución Política confía a la Comisión Nacional del Servicio Civil (CNSC) la administración y vigilancia de las carreras de los servidores públicos, salvo las de carácter especial. El artículo 7 de la Ley 909 de 2004 reconoce a la Comisión personería jurídica, autonomía administrativa y patrimonio propio.");
            if (adopta) {
                cuerpo(doc, "Que, de conformidad con el artículo 25 del Acuerdo CNSC 164 de 2011, la Presidencia presenta a la Sala Plena el proyecto de presupuesto de la vigencia siguiente. El numeral 2 del artículo 3 del Acuerdo CNSC 75 de 2023 atribuye a la Sala Plena la aprobación del presupuesto anual.");
            } else {
                cuerpo(doc, "Que el artículo 26 del Acuerdo CNSC 164 de 2011 y el numeral 18 del artículo 12 del Acuerdo CNSC 75 de 2023 atribuyen a la Presidencia la desagregación del presupuesto anual conforme a las cuantías aprobadas por la Sala Plena.");
            }
            cuerpo(doc, "Que " + refAnual + " establece el presupuesto de rentas y recursos de capital y las apropiaciones para la vigencia fiscal " + vigencia + ", incluidas las correspondientes a la CNSC.");
            cuerpo(doc, "Que " + refDecreto + ", por el cual se liquida el Presupuesto General de la Nación para " + vigencia
                + ", y su anexo detallan las apropiaciones de la sección 3801, Comisión Nacional del Servicio Civil, por " + monto
                + ", de los cuales $" + pesos(funcionamiento) + " corresponden a funcionamiento y $" + pesos(inversion)
                + " a inversión" + (otros.signum()==0 ? "" : ", con $" + pesos(otros) + " en las demás categorías del cuadro de gastos") + ".");
            if (sesion.isBlank() || fechaSesion.isBlank() || soporte.isBlank()) {
                alerta(doc, "[Incorporar el sentido de la decisión de Sala Plena, la fecha de la sesión, el acta y el soporte de la comunicación una vez se hayan verificado.]");
            } else {
                cuerpo(doc, "Que la Sala Plena, en sesión " + sesion + " del " + fechaSesion
                    + ", según consta en el soporte " + soporte + ", [incorporar el sentido de la decisión sobre el presupuesto de " + vigencia + " tras cotejar el acta].");
            }
            if (!adopta) {
                if (verificado(adopcion)) {
                    cuerpo(doc, "Que mediante " + referencia("la Resolución CNSC", adopcion) + " se adoptó el presupuesto de ingresos y gastos para " + vigencia + ". La desagregación debe respetar las cuantías y destinaciones de esa decisión.");
                } else {
                    alerta(doc, "[Identificar y verificar la resolución de adopción y el alcance de la autorización para desagregar antes de someter este proyecto a firma.]");
                }
                cuerpo(doc, "Que la ejecución en el Sistema Integrado de Información Financiera (SIIF Nación) exige el detalle previsto en el Catálogo de Clasificación Presupuestal, conforme al artículo 2.9.1.2.7 del Decreto 1068 de 2015.");
                if (vigencia == 2026 && !porDecreto && "2559".equals(t(anual,"numero")))
                    cuerpo(doc,"Que el artículo 19 de la Ley 2559 de 2025 permite desagregar las apropiaciones del anexo del decreto de liquidación sin cambiar su destinación y exige registrar la operación en SIIF Nación.");
            }
            cuerpo(doc, adopta ? "Que, en mérito de lo expuesto, la Comisión Nacional del Servicio Civil," : "Que, en mérito de lo expuesto, la Presidencia de la Comisión Nacional del Servicio Civil,").setKeepNext(true);
            titulo(doc, "RESUELVE");
            String verbo = adopta ? "Adoptar" : "Desagregar";
            articulo(doc, "PRIMERO", verbo + " el presupuesto de ingresos de la CNSC para la vigencia fiscal " + vigencia + " por " + monto + ", incluidos los aportes de la Nación, conforme al siguiente detalle.").setKeepNext(true);
            cuadro(doc, ingresos, "ingresos", total);
            articulo(doc, "SEGUNDO", verbo + " el presupuesto de gastos de la CNSC para la vigencia fiscal " + vigencia + " por " + monto + ", con las apropiaciones que se relacionan en el siguiente cuadro.").setKeepNext(true);
            cuadro(doc, gastos, "gastos", total);
            if (gastos.stream().allMatch(f -> Set.of("10","20","21").contains(f.recurso))) {
                String fuentes = "Las apropiaciones se financian con aportes de la Nación por $" + pesos(suma(gastos,Fila::nacion))
                    + " (recurso 10) y con recursos propios por $" + pesos(suma(gastos,f->!f.nacion()))
                    + ", distribuidos en $" + pesos(suma(gastos,f->"20".equals(f.recurso))) + " del recurso 20 y $"
                    + pesos(suma(gastos,f->"21".equals(f.recurso))) + " del recurso 21.";
                cuerpo(doc, fuentes);
            }
            if (adopta) {
                articulo(doc, "TERCERO", "Clasificar los ingresos conforme al Catálogo de Clasificación Presupuestal vigente. Los ingresos propios comprenden los ingresos corrientes, entre ellos las tasas, las sanciones y la venta de bienes y servicios, y los recursos de capital, incluidos los rendimientos financieros y los recursos del balance. Los aportes de la Nación se identificarán separadamente de los recursos propios.");
                articulo(doc, "CUARTO", "Aplicar las definiciones de gasto del decreto de liquidación para " + vigencia + " y de su anexo. El funcionamiento comprende las apropiaciones para atender las funciones de la entidad, entre ellas los gastos de personal, la adquisición de bienes y servicios, las transferencias corrientes y los tributos. La inversión corresponde a los programas y proyectos identificados en el artículo segundo. Cada apropiación conservará su destinación y fuente de financiación.");
                articulo(doc, "QUINTO", "La Presidencia de la CNSC desagregará el presupuesto adoptado mediante resolución, de conformidad con el artículo 26 del Acuerdo CNSC 164 de 2011.");
            } else {
                articulo(doc, "TERCERO", "Comunicar esta resolución a quien ejerza la Dirección de Apoyo Corporativo de la CNSC para el registro de la desagregación en SIIF Nación y las demás actuaciones de su competencia.");
            }
            articulo(doc, adopta ? "SEXTO" : "CUARTO", "La presente resolución rige a partir de la fecha de su expedición.").setKeepNext(true);
            titulo(doc, "COMUNÍQUESE Y CÚMPLASE");
            centro(doc, "Dada en Bogotá, D. C., el [fecha de expedición].", 11, false, false);
            centro(doc, "[Nombre de quien ejerce la Presidencia de la CNSC]", 11, true, false);
            centro(doc, "Proyectó [nombre y cargo]     Revisó [nombre y cargo]     Aprobó [nombre y cargo]", 9, false, false);
            doc.write(salida);
            return salida.toByteArray();
        } catch (Exception ex) {
            if (ex instanceof IllegalArgumentException e) throw e;
            throw new IllegalStateException("No se pudo formar el documento Word.",ex);
        }
    }

    private static void formato(XWPFDocument doc, String detalle, int y, boolean historico) throws Exception {
        var config = doc.getDocument().getBody().addNewSectPr();
        var tam = config.addNewPgSz();
        tam.setW(BigInteger.valueOf(12240));
        tam.setH(BigInteger.valueOf(18720)); // Oficio 8,5 × 13 pulgadas, conforme a los modelos CNSC.
        var margen = config.addNewPgMar();
        margen.setLeft(BigInteger.valueOf(1120)); margen.setRight(BigInteger.valueOf(1120));
        margen.setTop(BigInteger.valueOf(1920)); margen.setBottom(BigInteger.valueOf(1140));
        margen.setHeader(BigInteger.valueOf(620)); margen.setFooter(BigInteger.valueOf(625));
        var meta = doc.getProperties().getCoreProperties();
        meta.setTitle("Proyecto de " + detalle.toLowerCase(CO) + " presupuestal CNSC " + y);
        meta.setCreator("Gestor Integral de Contratación CNSC");
        var encabezado = doc.createHeader(HeaderFooterType.DEFAULT);
        var cabecera = encabezado.createTable(1,3);
        ancho(cabecera, 2400, 4800, 2800); cabecera.removeBorders();
        var izq = celda(cabecera, 0, 0, 2400, ParagraphAlignment.CENTER);
        var centro = celda(cabecera, 0, 1, 4800, ParagraphAlignment.CENTER);
        var der = celda(cabecera, 0, 2, 2800, ParagraphAlignment.CENTER);
        imagen(izq,"escudo",37,40); izq.createRun().addBreak();
        texto(izq, "REPÚBLICA DE COLOMBIA", 8, true, TINTA);
        texto(centro, MARCA, 10, true, ROJO).addBreak();
        texto(centro, detalle + " presupuestal " + y, 10, false, TINTA);
        imagen(der,"cnsc",115,44);
        var pie = doc.createFooter(HeaderFooterType.DEFAULT).createParagraph();
        pie.setAlignment(ParagraphAlignment.CENTER);
        pie.setBorderTop(Borders.SINGLE);
        texto(pie,(historico ? "Ejercicio de referencia" : "Proyecto para revisión") + "   /   Sin efectos administrativos   /   Página ",9,false,TINTA);
        pie.getCTP().addNewFldSimple().setInstr(" PAGE ");
        texto(pie, " de ",9,false,TINTA);
        pie.getCTP().addNewFldSimple().setInstr(" NUMPAGES ");
    }

    private static void imagen(XWPFParagraph p,String nombre,int ancho,int alto) throws Exception {
        try (InputStream f = Proyectos.class.getResourceAsStream("/proyectos/"+nombre+".jpg")) {
            if (f==null) throw new IOException("Falta el encabezado institucional.");
            p.createRun().addPicture(f,Document.PICTURE_TYPE_JPEG,nombre+".jpg",Units.toEMU(ancho),Units.toEMU(alto));
        }
    }

    private static XWPFRun texto(XWPFParagraph p,String valor,int puntos,boolean negrita,String color) {
        var run=p.createRun();
        run.setFontFamily("Arial"); run.setFontSize(puntos); run.setBold(negrita);
        run.setColor(color); run.setText(valor);
        return run;
    }

    private static XWPFParagraph parrafo(XWPFDocument doc, ParagraphAlignment alineacion) {
        var p=doc.createParagraph();
        p.setSpacingBetween(1.11); p.setSpacingBefore(50); p.setSpacingAfter(112);
        p.setAlignment(alineacion);
        var prop = p.getCTP().getPPr();
        prop.addNewWidowControl();
        return p;
    }

    private static void centro(XWPFDocument doc,String linea,int tam,boolean negrita,boolean cursiva) {
        var p=parrafo(doc,ParagraphAlignment.CENTER);
        p.setKeepNext(!linea.startsWith("Proyectó"));
        texto(p,linea,tam,negrita,TINTA).setItalic(cursiva);
    }

    private static void titulo(XWPFDocument doc,String titulo) { centro(doc,titulo,11,true,false); }
    private static XWPFParagraph cuerpo(XWPFDocument doc,String linea) {
        var p=parrafo(doc,ParagraphAlignment.BOTH); texto(p,linea,11,false,TINTA); return p;
    }

    private static void alerta(XWPFDocument doc,String nota) {
        var p=parrafo(doc,ParagraphAlignment.LEFT); texto(p,nota,10,true,ROJO);
    }

    private static XWPFParagraph articulo(XWPFDocument doc,String ordinal,String redaccion) {
        var p=parrafo(doc,ParagraphAlignment.BOTH); p.setSpacingBefore(160);
        texto(p,"ARTÍCULO "+ordinal+". ",11,true,TINTA); texto(p,redaccion,11,false,TINTA);
        return p;
    }

    private static void ancho(XWPFTable tabla,int... columnas) {
        tabla.setWidth(ANCHO);
        tabla.getCTTbl().getTblPr().addNewTblLayout().setType(STTblLayoutType.FIXED);
        var grid=tabla.getCTTbl().getTblGrid();
        if(grid==null)grid=tabla.getCTTbl().addNewTblGrid();
        while(grid.sizeOfGridColArray()>0)grid.removeGridCol(0);
        for(int ancho:columnas)grid.addNewGridCol().setW(BigInteger.valueOf(ancho));
        tabla.setCellMargins(55,85,55,85);
    }

    private static XWPFParagraph celda(XWPFTable tabla,int i,int j,int columna,ParagraphAlignment alineacion) {
        var c=tabla.getRow(i).getCell(j);
        c.setWidth(Integer.toString(columna));
        c.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        var p=c.getParagraphs().getFirst();
        p.setAlignment(alineacion); p.setSpacingAfter(0); p.setSpacingBefore(0); p.setSpacingBetween(1.03);
        return p;
    }

    private static final int[] ANCHOS = {2250, 4220, 1330, 2200};
    private static void linea(XWPFTable tabla,boolean cabecera,boolean total,String... datos) {
        var r=cabecera ? tabla.getRow(0) : tabla.createRow();
        int i=tabla.getNumberOfRows()-1;
        r.setCantSplitRow(true);
        if(cabecera)r.setRepeatHeader(true);
        for (int j=0;j<datos.length;j++){
            var p=celda(tabla,i,j,ANCHOS[j],j==3?ParagraphAlignment.RIGHT:ParagraphAlignment.LEFT);
            if(cabecera)p.setKeepNext(true);
            if (cabecera || total) r.getCell(j).setColor(cabecera?"D9E2E9":"E9EEF1");
            texto(p,datos[j],9,cabecera||total,TINTA);
        }
    }

    private static void cuadro(XWPFDocument doc,List<Fila> filas,String titulo,BigInteger total) {
        var tabla=doc.createTable(1,4);
        ancho(tabla,ANCHOS);
        var trazo=XWPFTable.XWPFBorderType.SINGLE;
        tabla.setInsideHBorder(trazo,4,0,"C4CED4");tabla.setInsideVBorder(trazo,4,0,"C4CED4");
        tabla.setTopBorder(trazo,4,0,"A8B6BE");tabla.setBottomBorder(trazo,4,0,"A8B6BE");
        tabla.setLeftBorder(trazo,4,0,"A8B6BE");tabla.setRightBorder(trazo,4,0,"A8B6BE");
        linea(tabla,true,false,"Cuenta","Concepto","Recurso","Valor en pesos");
        Map<String,List<Fila>> bloques = new LinkedHashMap<>();
        for(var f:filas){
            String clave = f.ingreso() ? (f.nacion()?"Aporte de la Nación":"Recursos propios") : switch (f.capitulo()) {
                case "A" -> "Funcionamiento";
                case "B" -> "Servicio de la deuda";
                case "C" -> "Inversión";
                default -> "Otros gastos";
            };
            if ("TOTAL".equals(f.recurso()) && f.ingreso()) clave="Ingresos";
            bloques.computeIfAbsent(clave,k->new ArrayList<>()).add(f);
        }
        bloques.forEach((bloque,items)->{
            for(Fila f:items) linea(tabla,false,false,f.codigo.equals("APORTE-NACION")?"Aporte nacional":f.codigo,f.concepto,f.fuente(),pesos(f.valor));
            if(items.size()>1 && bloques.size()>1)linea(tabla,false,true,"Subtotal",bloque,"",pesos(suma(items,x->true)));
        });
        linea(tabla,false,true,"Total", "Presupuesto de "+titulo,"",pesos(total));
    }
}
