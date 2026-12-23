package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.ClasificadorCps.Tipo;
import java.io.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.zip.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;

/** Copia de trabajo del F-GC-007 V6.0. No firma ni emite el concepto del área. */
final class FormatoExperiencia {
    private static final String RUTA="precontractual/f-gc-007_evaluacion_de_experiencia_v6_20210510_este_si.docx";
    private static final String W="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final DateTimeFormatter FECHA=DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final String COMPLETAR="[Por completar]";
    private static final String MARCA="PROYECTO SIN FIRMA";
    private FormatoExperiencia(){}

    private static byte[] plantilla() throws IOException {
        try(var in=FormatoExperiencia.class.getResourceAsStream("/estudios/formatos.zip");
            var z=new ZipInputStream(Objects.requireNonNull(in))){
            for(ZipEntry e;(e=z.getNextEntry())!=null;)
                if(RUTA.equals(e.getName()))return z.readAllBytes();
        }
        throw new IOException("No se encontró la plantilla institucional F-GC-007.");
    }

    private static String texto(Object valor){
        String limpio=Objects.toString(valor,"").replaceAll("[\\s\\p{Z}]+"," ").strip();
        if(limpio.codePoints().anyMatch(c->c<32 || c>=0xd800 && c<=0xdfff || c==65534 || c==65535))
            throw new IllegalArgumentException("Revise los caracteres de la evaluación de experiencia.");
        return limpio;
    }
    private static String campo(Map<?,?> datos,String clave){
        String valor=texto(datos.get(clave));
        return valor.isBlank()?COMPLETAR:valor;
    }
    private static LocalDate fecha(Object valor){
        try { return LocalDate.parse(texto(valor)); }
        catch(DateTimeParseException ex){ return null; }
    }
    private static String formato(LocalDate fecha){
        return fecha==null?"pendiente":FECHA.format(fecha);
    }

    private record Fila(Tipo tipo,String soporte,LocalDate inicio,LocalDate fin,LocalDate desde,LocalDate hasta){}

    private static final class Revision {
        final Map<?,?> clasificacion;
        final List<Fila> filas=new ArrayList<>();
        final LocalDate corte,hito;
        boolean pendientes,simultaneidad,requiereHito;

        Revision(Map<String,Object> datos){
            corte=fecha(datos.get("corte"));
            hito=fecha(datos.get("hito"));
            clasificacion=datos.get("clasificacion") instanceof Map<?,?> c?c:Map.of();
            var compatibles=EnumSet.noneOf(Tipo.class);
            if(clasificacion.get("componentes") instanceof List<?> partes)for(var parte:partes)
                if(parte instanceof Map<?,?> componente){
                    Tipo minimo=Tipo.leer(componente.get("tipo"));
                    compatibles.addAll(minimo.admite());
                    requiereHito|=minimo.profesional();
                }
            boolean sinMinimo="SIN_MINIMO".equals(clasificacion.get("estado"));
            pendientes=(!sinMinimo && compatibles.isEmpty()) || "PENDIENTE".equals(clasificacion.get("estado"))
                || clasificacion.get("pendientes") instanceof Number p && p.intValue()>0;
            simultaneidad=clasificacion.get("diasSimultaneos") instanceof Number n && n.intValue()>0;
            if(datos.get("tramos") instanceof List<?> tramos)for(var valor:tramos){
                if(!(valor instanceof Map<?,?> t) || !Boolean.TRUE.equals(t.get("cotejado"))){
                    pendientes=true; continue;
                }
                Tipo tipo=Tipo.leer(t.get("tipo"));
                String soporte=texto(t.get("soporte"));
                if(tipo==Tipo.PENDIENTE || soporte.codePoints().noneMatch(Character::isLetterOrDigit)){
                    pendientes=true;continue;
                }
                if(!compatibles.contains(tipo))continue;
                var inicio=fecha(t.get("desde"));var fin=fecha(t.get("hasta"));
                requiereHito|=tipo.profesional();
                if(inicio==null||fin==null||fin.isBefore(inicio)||tipo.profesional()&&hito==null){
                    pendientes=true;continue;
                }
                LocalDate desde=tipo.profesional()&&inicio.isBefore(hito)?hito:inicio;
                LocalDate hasta=corte!=null&&fin.isAfter(corte)?corte:fin;
                if(!hasta.isBefore(desde))filas.add(new Fila(tipo,soporte,inicio,fin,desde,hasta));
            }
            pendientes|=!sinMinimo && filas.isEmpty();
            filas.sort(Comparator.comparing(Fila::desde));
            for(int i=1;i<filas.size();i++)
                if(!filas.get(i).desde.isAfter(filas.get(i-1).hasta))simultaneidad=true;
        }

        String estado(){
            String estado=switch(texto(clasificacion.get("estado"))){
                case "TIEMPO_CUBIERTO" -> "El cálculo preliminar cubre los mínimos de tiempo.";
                case "TIEMPO_INSUFICIENTE" -> "El cálculo preliminar muestra un faltante de experiencia.";
                case "SIN_MINIMO" -> "La tabla no exige experiencia mínima. Revise las alternativas de formación.";
                default -> "Falta completar el cotejo de experiencia.";
            };
            if(pendientes || corte==null || requiereHito&&hito==null)
                estado="Cotejo incompleto. Revise los períodos y soportes pendientes.";
            return estado+" Corte "+formato(corte)+"."+(requiereHito?" Hito profesional "+formato(hito)+".":"");
        }
    }

    private static List<Element> hijos(Element padre,String etiqueta){
        var lista=new ArrayList<Element>();
        for(Node n=padre.getFirstChild();n!=null;n=n.getNextSibling())
            if(n instanceof Element e && (etiqueta==null || etiqueta.equals(e.getLocalName())))lista.add(e);
        return lista;
    }
    private static Element agregar(Element padre,String nombre){
        var nuevo=padre.getOwnerDocument().createElementNS(W,"w:"+nombre);
        padre.appendChild(nuevo);return nuevo;
    }
    private static Element propiedad(Element padre,String nombre,String valor){
        var nuevo=agregar(padre,nombre);nuevo.setAttributeNS(W,"w:val",valor);return nuevo;
    }
    private static void escribir(Element p,String texto,int puntos,boolean destacado){
        for(var e:hijos(p,null))if(!"pPr".equals(e.getLocalName()))p.removeChild(e);
        var r=agregar(p,"r");var estilo=agregar(r,"rPr");
        var fuente=agregar(estilo,"rFonts");
        fuente.setAttributeNS(W,"w:ascii","Arial");fuente.setAttributeNS(W,"w:hAnsi","Arial");
        if(destacado)agregar(estilo,"b");
        propiedad(estilo,"color",destacado?"174873":"1D2730");
        propiedad(estilo,"sz",Integer.toString(puntos*2));
        boolean primera=true;
        for(String linea:texto.split("\n",-1)){
            if(!primera)agregar(r,"br");
            agregar(r,"t").setTextContent(linea);
            primera=false;
        }
    }
    private static void celda(Element fila,int indice,String texto,int puntos,boolean centro){
        Element tc=hijos(fila,"tc").get(indice);
        for(Element p:hijos(tc,"p"))tc.removeChild(p);
        Element p=agregar(tc,"p"), formato=agregar(p,"pPr");
        propiedad(formato,"pStyle","TableParagraph");
        var esp=agregar(formato,"spacing");
        esp.setAttributeNS(W,"w:before","45");esp.setAttributeNS(W,"w:after","45");
        propiedad(formato,"jc",centro?"center":"left");
        escribir(p,texto,puntos,false);
    }

    private static void experiencia(Element tabla,Revision revision){
        var filas=hijos(tabla,"tr");
        for(int i=0;i<2;i++){
            var pr=hijos(filas.get(i),"trPr").getFirst();
            var repetir=agregar(pr,"tblHeader");
            pr.insertBefore(repetir,hijos(pr,"jc").getFirst());
        }
        celda(filas.getFirst(),4,"TIPO DE\nEXPERIENCIA",9,true);
        for(int i=0;i<Math.max(2,revision.filas.size());i++){
            var fila=(Element)filas.get(3).cloneNode(true);
            fila.removeAttributeNS("http://schemas.microsoft.com/office/word/2010/wordml","paraId");
            fila.removeAttributeNS("http://schemas.microsoft.com/office/word/2010/wordml","textId");
            tabla.insertBefore(fila,filas.get(4));
            var pr=hijos(fila,"trPr").getFirst();
            pr.insertBefore(agregar(pr,"cantSplit"),pr.getFirstChild());
            Fila f=i<revision.filas.size()?revision.filas.get(i):null;
            String referencia="", fechas="";
            if(f!=null){
                referencia="Experiencia "+f.tipo.nombre()+"\nSoporte y motivo · "+f.soporte+"\n[Completar funciones]";
                fechas=formato(f.inicio)+"\na\n"+formato(f.fin);
                if(!f.desde.equals(f.inicio)||!f.hasta.equals(f.fin))
                    referencia+="\nIntervalo para cotejo · "+formato(f.desde)+" a "+formato(f.hasta);
            }
            boolean vacia=f==null && (!revision.filas.isEmpty()||i>0);
            celda(fila,0,vacia?"":COMPLETAR,9,true);
            celda(fila,1,f==null&&!vacia?"[Completar con las certificaciones pertinentes]":referencia,9,false);
            celda(fila,2,fechas,8,true);
            celda(fila,3,f==null?"":"Por validar",8,true);
            celda(fila,4,f!=null&&f.tipo.profesional()?"X":"",10,true);
            celda(fila,5,f!=null&&(f.tipo==Tipo.RELACIONADA||f.tipo==Tipo.PROFESIONAL_RELACIONADA)?"X":"",10,true);
            celda(fila,6,f!=null&&f.tipo==Tipo.LABORAL?"X":"",10,true);
        }
        tabla.removeChild(filas.get(2));tabla.removeChild(filas.get(3));
        for(int i=4;i<7;i++)celda(filas.get(i),1,"[Por validar]",9,true);
    }

    private static void diligenciar(Document doc,Map<String,Object> d,Revision revision){
        var b=hijos((Element)doc.getElementsByTagNameNS(W,"body").item(0),null);
        if(b.size()!=38 || !b.get(3).getTextContent().contains("EXPERIENCIA"))
            throw new IllegalStateException("Verifique la versión del F-GC-007.");
        escribir(b.get(5),MARCA+" · Vigencia "+campo(d,"vigencia")+" · Ref. "+campo(d,"contrato"),10,true);
        escribir(b.get(7),"Jefatura solicitante · "+campo(d,"jefe"),10,false);
        escribir(b.get(10),"DATOS PARA REVISIÓN DEL ÁREA",11,true);
        var persona=hijos(b.get(13),"tr");
        celda(persona.getFirst(),0,"Nombre completo del posible contratista",10,false);
        var campos=List.of("nombre","documento","formacion");
        for(int i=0;i<campos.size();i++)celda(persona.get(i),1,campo(d,campos.get(i)),10,false);
        celda(persona.get(3),1,"[Cotejar título con el soporte]",10,false);
        celda(persona.get(4),1,"[Cotejar fecha de grado]",10,false);
        var requisitos=hijos(b.get(15),"tr");
        campos=List.of("objeto","perfil","experienciaRequerida");
        for(int i=0;i<campos.size();i++)celda(requisitos.get(i),1,campo(d,campos.get(i)),10,false);
        escribir(b.get(17),"Habilitación legal para desarrollar el objeto contractual pendiente de verificación.",10,false);
        escribir(b.get(20),"Concepto del área pendiente. "+revision.estado(),10,false);
        escribir(b.get(22),revision.simultaneidad?"Hay simultaneidad entre períodos. Cuente una sola vez los días comunes."
            :"Verifique entidades, funciones, jornadas y tiempos antes de registrar los totales.",9,true);
        experiencia(b.get(23),revision);
        escribir(b.get(25),"Complete los campos pendientes y valide los totales antes de emitir el concepto.",9,true);
        escribir(b.get(26),"Lugar y fecha de firma · "+COMPLETAR,10,false);
        escribir(b.get(28),"Firma ___________________________________________",10,false);
        escribir(b.get(29),"Nombre y cargo de quien firma · "+COMPLETAR,10,false);
        escribir(b.get(32),"Revisión · "+COMPLETAR,9,false);
        escribir(b.get(33),"Elaboración · "+COMPLETAR,9,false);
    }

    // El modelo contiene dos variantes de cabecera y un total de páginas fijo. Las filas pueden ampliar el documento.
    private static void encabezado(Document doc){
        var textos=doc.getElementsByTagNameNS(W,"t");
        for(int i=0;i<textos.getLength();i++){
            var t=(Element)textos.item(i);
            if("Formato".equals(t.getTextContent())){
                t.setTextContent(MARCA);
                var r=(Element)t.getParentNode();
                var p=(Element)r.getParentNode();
                for(var ind:hijos(hijos(p,"pPr").getFirst(),"ind")){
                    ind.setAttributeNS(W,"w:left","50");
                    ind.setAttributeNS(W,"w:right","50");
                }
                var props=hijos(r,"rPr").getFirst();
                for(var sz:hijos(props,"sz"))props.removeChild(sz);
                propiedad(props,"sz","18");
            }
            if("2".equals(t.getTextContent()) && t.getParentNode().getParentNode().getTextContent().contains("Página")){
                var r=(Element)t.getParentNode();var p=(Element)r.getParentNode();
                var paginas=agregar(p,"fldSimple");
                paginas.setAttributeNS(W,"w:instr"," NUMPAGES ");paginas.setAttributeNS(W,"w:dirty","true");
                t.setTextContent("…");paginas.appendChild(r);
            }
        }
    }

    static byte[] generar(Map<String,Object> datos){
        var d=datos==null?Map.<String,Object>of():datos;
        var revision=new Revision(d);
        return armar(xml->diligenciar(xml,d,revision));
    }

    /** Evaluación que diligencia el área: filas ya calculadas por {@link Experiencia}. */
    static byte[] generarPlan(Map<String,Object> d){
        return armar(xml->delPlan(xml,d));
    }

    private static void delPlan(Document doc,Map<String,Object> d){
        var b=hijos((Element)doc.getElementsByTagNameNS(W,"body").item(0),null);
        if(b.size()!=38 || !b.get(3).getTextContent().contains("EXPERIENCIA"))
            throw new IllegalStateException("Verifique la versión del F-GC-007.");
        escribir(b.get(5),"El suscrito jefe "+deLa(campo(d,"dependencia"))+",",10,false);
        escribir(b.get(7),campo(d,"jefe"),11,true);
        var persona=hijos(b.get(13),"tr");
        var campos=List.of("nombre","documento","formacion","titulo","fechaGrado");
        for(int i=0;i<campos.size();i++)celda(persona.get(i),1,campo(d,campos.get(i)),10,false);
        quitarInstruccion(hijos(persona.get(2),"tc").getFirst());
        var requisitos=hijos(b.get(15),"tr");
        campos=List.of("objeto","perfil","experienciaRequerida");
        for(int i=0;i<campos.size();i++)celda(requisitos.get(i),1,campo(d,campos.get(i)),10,false);
        escribir(b.get(20),"Que, de acuerdo con el análisis y evaluación del perfil de "+campo(d,"nombre")
            +", certifico que cumple con los requisitos exigidos en los estudios previos y que, con las siguientes "
            +"certificaciones, acreditó la experiencia para desarrollar las actividades objeto de la presente contratación.",10,false);
        var tabla=b.get(23);
        var filas=hijos(tabla,"tr");
        for(Object o:(List<?>)d.get("experiencias")){
            var x=(Map<?,?>)o;
            var fila=(Element)filas.get(3).cloneNode(true);
            fila.removeAttributeNS("http://schemas.microsoft.com/office/word/2010/wordml","paraId");
            fila.removeAttributeNS("http://schemas.microsoft.com/office/word/2010/wordml","textId");
            tabla.insertBefore(fila,filas.get(4));
            String tipo=texto(x.get("tipo"));
            celda(fila,0,campo(x,"entidad"),9,false);
            celda(fila,1,campo(x,"cargo"),9,false);
            celda(fila,2,formato(fecha(x.get("inicio")))+"\na\n"+formato(fecha(x.get("fin"))),8,true);
            celda(fila,3,campo(x,"tiempo"),8,true);
            celda(fila,4,tipo.startsWith("P")?"X":"",10,true);
            celda(fila,5,tipo.endsWith("R")?"X":"",10,true);
            celda(fila,6,tipo.equals("L")?"X":"",10,true);
        }
        tabla.removeChild(filas.get(2));tabla.removeChild(filas.get(3));
        celda(filas.get(4),1,campo(d,"relacionada"),9,true);
        celda(filas.get(5),1,campo(d,"general"),9,true);
        celda(filas.get(6),1,campo(d,"total"),9,true);
        escribir(b.get(26),"Para constancia se firma en Bogotá D.C. el ____ de ______________ de ______.",10,false);
        escribir(b.get(28),campo(d,"jefe"),10,true);
        escribir(b.get(29),"Jefe "+deLa(campo(d,"dependencia")),10,false);
        escribir(b.get(32),"Revisó: "+campo(d,"reviso"),9,false);
        escribir(b.get(33),"Elaboró: "+campo(d,"elaboro"),9,false);
    }

    private static String deLa(String dependencia){
        return (dependencia.startsWith("Despacho")?"del ":"de la ")+dependencia;
    }
    /** Borra la nota en rojo «(incluir las filas…)» que la plantilla trae para quien la diligencia a mano. */
    private static void quitarInstruccion(Element celda){
        var textos=celda.getElementsByTagNameNS(W,"t");
        boolean borrar=false;
        for(int i=0;i<textos.getLength();i++){
            String t=textos.item(i).getTextContent();
            int inicio=borrar?0:t.indexOf('(');
            if(inicio>=0){textos.item(i).setTextContent(t.substring(0,inicio));borrar=true;}
        }
    }

    private static byte[] armar(java.util.function.Consumer<Document> diligencia){
        try(var in=new ZipInputStream(new ByteArrayInputStream(plantilla()));
            var salida=new ByteArrayOutputStream()){
            var fabrica=DocumentBuilderFactory.newDefaultNSInstance();
            fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            fabrica.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");
            fabrica.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
            var lector=fabrica.newDocumentBuilder();
            var tf=TransformerFactory.newDefaultInstance();
            tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");
            tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET,"");
            var escritor=tf.newTransformer();
            try(var zip=new ZipOutputStream(salida)){
                for(ZipEntry e;(e=in.getNextEntry())!=null;){
                    String nombre=e.getName();zip.putNextEntry(new ZipEntry(nombre));
                    if(Set.of("word/document.xml","word/header1.xml","docProps/core.xml").contains(nombre)){
                        var xml=lector.parse(new ByteArrayInputStream(in.readAllBytes()));
                        switch(nombre){
                            case "word/document.xml" -> diligencia.accept(xml);
                            case "word/header1.xml" -> encabezado(xml);
                            default -> {
                                var raiz=xml.getDocumentElement();
                                for(var campo:hijos(raiz,null))raiz.removeChild(campo);
                            }
                        }
                        escritor.transform(new DOMSource(xml),new StreamResult(zip));
                    }else in.transferTo(zip);
                    zip.closeEntry();
                }
            }
            return salida.toByteArray();
        }catch(IllegalArgumentException ex){throw ex;}
        catch(Exception ex){throw new IllegalStateException("No se pudo diligenciar el F-GC-007.",ex);}
    }
}
