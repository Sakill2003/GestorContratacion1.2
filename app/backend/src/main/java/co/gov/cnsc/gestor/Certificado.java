package co.gov.cnsc.gestor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;
import org.apache.poi.util.Units;
import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTblLayoutType;

/**
 * Proyecto editable a partir del F-GC-009. La revisión de los soportes, la
 * habilitación para generar y la firma pertenecen al trámite del expediente.
 */
final class Certificado {
    private static final String MARCA = "PROYECTO SIN FIRMA";
    private static final String TITULO = "CERTIFICADO DE IDONEIDAD Y EXPERIENCIA";
    private static final String DELEGACION = "Resolución CNSC 12315 del 7 de diciembre de 2026, artículo 3, numerales 14 y 15";
    private static final int[] ANCHOS = {3000, 1600, 2850, 2550};
    private static final DateTimeFormatter FECHA =
        DateTimeFormatter.ofPattern("d 'de' MMMM 'de' uuuu", Locale.forLanguageTag("es-CO"));
    private static final Pattern REFERENCIA_ANTERIOR =
        Pattern.compile("(?iu)\\b(?:0?3\\.?053|2020211000030535|DAC|direcci[oó]n de apoyo corporativo)\\b");

    private Certificado() {}

    private static String campo(Map<String,Object> d, String clave, String etiqueta) {
        String s=Objects.toString(d.get(clave),"").replaceAll("[\\s\\p{Z}]+"," ").strip();
        if (s.matches("(?i)x{2,}|\\[por completar\\]"))
            throw new IllegalArgumentException("El campo «" + etiqueta + "» tiene un marcador provisional («" + s + "»). Escriba el nombre real.");
        if ((s.isEmpty() && !clave.equals("equivalencia")) || s.length()>32767
            || !s.codePoints().allMatch(c ->
                c>=32 && (c<0xd800 || c>0xdfff) && c!=0xfffe && c!=0xffff))
            throw new IllegalArgumentException("Revise el campo «" + etiqueta + "» del certificado.");
        return s;
    }

    private static String punto(String texto) {
        return texto.endsWith(".") ? texto : texto + ".";
    }

    private static String fecha(String iso) {
        try {
            if (!iso.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new IllegalArgumentException("Revise la fecha del certificado.");
            LocalDate fecha=LocalDate.parse(iso);
            if (fecha.isBefore(LocalDate.of(2026,12,7)))
                throw new IllegalArgumentException("La fecha es anterior a la Resolución CNSC 12315 del 7 de diciembre de 2026.");
            return fecha.format(FECHA);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Revise la fecha del certificado.");
        }
    }

    static byte[] generar(Map<String,Object> d) {
        if (d==null) throw new IllegalArgumentException("Falta la información del certificado.");
        String firmante=campo(d,"firmante","Nombre para firma de Secretaría General");
        String fundamento=campo(d,"fundamento","Fundamento de la competencia");
        String dia=fecha(campo(d,"fecha","Fecha del proyecto"));
        String nombre=campo(d,"nombre","Nombre de la persona propuesta");
        String documento=campo(d,"documento","Cédula de ciudadanía");
        String area=campo(d,"dependencia","Dependencia solicitante");
        String jefe=campo(d,"jefe","Responsable de área solicitante");
        String perfil=campo(d,"perfil","Perfil");
        String requerida=campo(d,"experienciaRequerida","Experiencia requerida");
        String equivalencia=campo(d,"equivalencia","Equivalencia");
        String objeto=campo(d,"objeto","Objeto contractual");
        String formacion=campo(d,"formacion","Formación acreditada");
        String experiencia=campo(d,"experienciaAcreditada","Experiencia acreditada");
        String reviso=campo(d,"reviso","Revisó");
        String elaboro=campo(d,"elaboro","Elaboró");
        String contrato=campo(d,"contrato","Referencia del contrato");
        String vigencia=campo(d,"vigencia","Vigencia");
        String planta=switch(campo(d,"planta","Situación de la planta")) {
            case "INEXISTENCIA" -> "no existe personal de planta que pueda desarrollar las actividades objeto de la contratación.";
            case "INSUFICIENCIA" -> "el personal de planta que puede desarrollar las actividades objeto de la contratación es insuficiente para atender la necesidad.";
            default -> throw new IllegalArgumentException("Seleccione inexistencia o insuficiencia de personal en planta.");
        };
        if (!documento.matches("[0-9]+|[0-9]{1,3}(?:\\.[0-9]{3})+"))
            throw new IllegalArgumentException("Revise el número de cédula de ciudadanía.");
        if (!vigencia.matches("[0-9]{4}")) throw new IllegalArgumentException("Revise la vigencia del contrato.");
        if (REFERENCIA_ANTERIOR.matcher(fundamento).find() || !fundamento.matches(".*\\b12\\.?315\\b.*"))
            throw new IllegalArgumentException("Coteje la competencia del Secretario General con la Resolución CNSC 12315 de 2026.");

        try (var doc=new XWPFDocument(); var out=new ByteArrayOutputStream()) {
            formato(doc);
            var referencia=parrafo(doc,ParagraphAlignment.CENTER,110);
            referencia.setKeepNext(true);
            texto(referencia,"Vigencia " + vigencia + "    ·    Referencia " + contrato,9,false);

            var autoridad=parrafo(doc,ParagraphAlignment.CENTER,80);
            autoridad.setKeepNext(true);
            texto(autoridad,"EL SECRETARIO GENERAL DE LA COMISIÓN NACIONAL DEL SERVICIO CIVIL",11,true);
            var acto=parrafo(doc,ParagraphAlignment.CENTER,100);
            acto.setKeepNext(true);
            texto(acto,"En ejercicio de las funciones delegadas mediante la " + DELEGACION + ",",10,false);
            var titulo=parrafo(doc,ParagraphAlignment.CENTER,170);
            titulo.setKeepNext(true);
            texto(titulo,"CERTIFICA",11,true);

            cuerpo(doc,"Que, de acuerdo con los estudios previos " + (area.startsWith("Despacho") ? "del " : "de la ") + area + ", a cargo de " + jefe +
                ", se requiere una persona con el perfil «" + perfil + "». El requisito de experiencia es " +
                punto(requerida) + (equivalencia.isEmpty() ? "" : " La equivalencia aplicada corresponde a " + punto(equivalencia)));
            cuerpo(doc,"El objeto contractual es «" + objeto.replaceFirst("\\.$", "") + "».");
            cuerpo(doc,"Que, revisada la planta de empleos de la Comisión Nacional del Servicio Civil, " + planta);
            var candidato=parrafo(doc,ParagraphAlignment.BOTH,140);
            texto(candidato,"Que el Grupo de Talento Humano contrastó la hoja de vida de ",11,false);
            texto(candidato,nombre,11,true);
            texto(candidato,", con cédula de ciudadanía n.º " + documento +
                ", con los soportes registrados en el SIGEP. La formación acreditada corresponde a " +
                punto(formacion) + " La experiencia acreditada corresponde a " + punto(experiencia),11,false);
            cuerpo(doc,"Que, según los soportes y la evaluación de experiencia aportada por la dependencia solicitante, " +
                nombre + " cumple el perfil requerido y cuenta con la idoneidad y la experiencia necesarias para ejecutar el objeto contractual en " + (area.startsWith("Despacho") ? "el " : "la ") + area + ".");

            var lugar=parrafo(doc,ParagraphAlignment.LEFT,0);
            lugar.setKeepNext(true);
            texto(lugar,"Bogotá, D. C., " + dia + ".",11,false);
            var firma=parrafo(doc,ParagraphAlignment.CENTER,20);
            firma.setKeepNext(true);
            firma.setSpacingBefore(700);
            texto(firma,firmante,11,true);
            var cargo=parrafo(doc,ParagraphAlignment.CENTER,170);
            cargo.setKeepNext(true);
            texto(cargo,"Secretario General",11,false);
            var revision=parrafo(doc,ParagraphAlignment.LEFT,30);
            revision.setKeepNext(true);
            texto(revision,"Revisó    ",9,true);
            texto(revision,reviso,9,false);
            var elaboracion=parrafo(doc,ParagraphAlignment.LEFT,30);
            texto(elaboracion,"Elaboró    ",9,true);
            texto(elaboracion,elaboro,9,false);
            doc.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo preparar el proyecto de certificado en Word.",ex);
        }
    }

    private static XWPFParagraph parrafo(XWPFDocument doc,ParagraphAlignment alineacion,int despues) {
        var p=doc.createParagraph();
        p.setSpacingBetween(1.08);
        p.setSpacingBefore(0);
        p.setSpacingAfter(despues);
        p.setAlignment(alineacion);
        p.getCTP().getPPr().addNewWidowControl();
        return p;
    }

    private static XWPFRun texto(XWPFParagraph p,String cadena,int tam,boolean negrita) {
        var run=p.createRun();
        run.setFontFamily("Arial");
        run.setFontSize(tam);
        run.setBold(negrita);
        run.setText(cadena);
        return run;
    }

    private static void cuerpo(XWPFDocument doc,String cadena) {
        texto(parrafo(doc,ParagraphAlignment.BOTH,140),cadena,11,false);
    }

    private static XWPFParagraph celda(XWPFTable tabla,int fila,int col,int ancho) {
        var c=tabla.getRow(fila).getCell(col);
        c.setWidth(Integer.toString(ancho));
        c.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        var p=c.getParagraphs().getFirst();
        p.setAlignment(ParagraphAlignment.CENTER);
        p.setSpacingBefore(0);
        p.setSpacingAfter(0);
        p.setSpacingBetween(1.0);
        return p;
    }

    /** El JPEG del F-GC-003 coincide byte a byte con el que lleva el F-GC-009 original. */
    private static void logo(XWPFParagraph p) throws Exception {
        try (var in=Certificado.class.getResourceAsStream("/estudios/F-GC-003.docx")) {
            if (in!=null) try (var zip=new ZipInputStream(in)) {
                for (var e=zip.getNextEntry();e!=null;e=zip.getNextEntry()) {
                    if (!e.getName().equals("word/media/image1.jpg")) continue;
                    p.createRun().addPicture(zip,Document.PICTURE_TYPE_JPEG,"CNSC.jpg",Units.toEMU(95),Units.toEMU(41));
                    return;
                }
            }
        }
        throw new IOException("Falta el logotipo de la plantilla de la CNSC.");
    }

    private static void formato(XWPFDocument doc) throws Exception {
        var sec=doc.getDocument().getBody().addNewSectPr();
        var tam=sec.addNewPgSz();
        tam.setW(BigInteger.valueOf(12240));
        tam.setH(BigInteger.valueOf(15840));
        var margen=sec.addNewPgMar();
        margen.setLeft(BigInteger.valueOf(1120));
        margen.setRight(BigInteger.valueOf(1120));
        margen.setHeader(BigInteger.valueOf(540));
        margen.setTop(BigInteger.valueOf(2520));
        margen.setFooter(BigInteger.valueOf(525));
        margen.setBottom(BigInteger.valueOf(1020));
        doc.getProperties().getCoreProperties().setTitle(MARCA + " · F-GC-009");
        doc.getProperties().getCoreProperties().setCreator("Gestor Integral de Contratación CNSC");

        var cabecera=doc.createHeader(HeaderFooterType.DEFAULT);
        var tabla=cabecera.createTable(2,4);
        tabla.setWidth(10000);
        tabla.setCellMargins(45,55,45,55);
        tabla.getCTTbl().getTblPr().addNewTblLayout().setType(STTblLayoutType.FIXED);
        var grid=tabla.getCTTbl().getTblGrid();
        if(grid==null) grid=tabla.getCTTbl().addNewTblGrid();
        while(grid.sizeOfGridColArray()>0) grid.removeGridCol(0);
        for(int w:ANCHOS) grid.addNewGridCol().setW(BigInteger.valueOf(w));
        var primera=tabla.getRow(0);
        primera.removeCell(3);
        logo(celda(tabla,0,0,ANCHOS[0]));
        texto(celda(tabla,0,1,ANCHOS[1]),"Formato",9,false);
        var titulo=celda(tabla,0,2,ANCHOS[2]+ANCHOS[3]);
        primera.getCell(2).getCTTc().getTcPr().addNewGridSpan().setVal(BigInteger.TWO);
        texto(titulo,"FORMATO",10,true).addBreak();
        texto(titulo,TITULO,10,true);
        texto(celda(tabla,1,0,ANCHOS[0]),"Código F-GC-009",9,true);
        texto(celda(tabla,1,1,ANCHOS[1]),"Versión 6.0",9,true);
        texto(celda(tabla,1,2,ANCHOS[2]),"Fecha 30/11/2021",9,true);
        var pagina=celda(tabla,1,3,ANCHOS[3]);
        texto(pagina,"Página ",9,true);
        pagina.getCTP().addNewFldSimple().setInstr(" PAGE ");
        texto(pagina," de ",9,true);
        pagina.getCTP().addNewFldSimple().setInstr(" NUMPAGES ");
        var aviso=cabecera.createParagraph();
        aviso.setAlignment(ParagraphAlignment.CENTER);
        aviso.setSpacingBefore(65);
        aviso.setSpacingAfter(0);
        texto(aviso,MARCA + " · Adaptación del formato de referencia para revisión",9,true).setColor("852B2B");
        var pie=doc.createFooter(HeaderFooterType.DEFAULT).createParagraph();
        pie.setAlignment(ParagraphAlignment.CENTER);
        pie.setSpacingAfter(0);
        texto(pie,"Proyecto de trabajo · Verificar el formato vigente en el SIG y la competencia antes de la firma.",8,false);
    }
}
