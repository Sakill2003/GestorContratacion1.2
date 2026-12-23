package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.zip.GZIPInputStream;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Funciones de VRM-VA/1.1 para el perfil contractual. Sin procesos externos ni consultas de red. */
@Component
final class MotorCps {
    private final Planeacion s;
    private final Semaphore cupos=new Semaphore(2);
    static final String VERSION="VRM-CPS/1.2";
    static final String CORTE_SNIES="2026-08-02";
    private static final String HUELLA="0a6c5f71f4c43e3e24ce1c84f0d0f90e6e7861f8872ea8dc64f4d7390c0b071b";
    MotorCps(Planeacion s){this.s=s;}

    record Entrada(Map<String,Object> datos,byte[] pdf){}
    Entrada preparar(Map<String,Object> lectura, LocalDate corte, long estudio, long candidato) {
        var d=new LinkedHashMap<String,Object>();
        d.put("modo","contratacion_cps");d.put("corte",corte.toString());
        d.put("tramos",VrmSigep.tramos(lectura,corte));
        var codigos=new LinkedHashSet<String>();
        for(var fila:(List<?>)lectura.get("formacion"))
            for(String celda:fila.toString().split("\\|"))
                if(celda.strip().matches("SNIES: [0-9]{1,6}"))codigos.add(celda.strip().substring(7));
        d.put("snies",codigos);
        int num=0;var funciones=new ArrayList<Map<String,Object>>();
        for(var fila:(List<?>)lectura.get("experiencia")){
            num++;
            for(String celda:fila.toString().split("\\|"))
                if(celda.strip().startsWith("Funciones: ")&&funciones.size()<300) {
                    var texto=celda.strip().substring(11);
                    funciones.add(Map.of("fila",num,"texto",texto.substring(0,Math.min(240,texto.length()))));break;
                }
        }
        d.put("funciones",funciones);
        var obligaciones=s.db.queryForObject("select datos->>'obligaciones' from estudio_actual where id=?",String.class,estudio);
        d.put("obligaciones",Objects.toString(obligaciones,"").lines().map(String::strip).filter(l->!l.isEmpty()).limit(100).toList());
        var docs=s.db.queryForList("""
            select contenido,huella from soporte_evento where candidatura=? and codigo='COMP_FORMACION'
            and accion='ARCHIVO' order by id desc limit 1
            """,candidato);
        byte[] pdf=new byte[0];
        if(!docs.isEmpty()){
            pdf=(byte[])docs.getFirst().get("contenido");
            String h=Planeacion.sha(pdf);
            validar(h.equals(docs.getFirst().get("huella")),"Verifique la huella del PDF de formación.");
            d.put("huella",h);
        }
        return new Entrada(d,pdf);
    }


    private static Map<String,Object> pendiente(String mensaje){
        return Map.of("control","PENDIENTE","avisos",List.of(mensaje));
    }

    // Barrido del recurso comprimido. No se carga una segunda base de datos.
    static List<String> programas(Set<String> codigos,List<String> avisos) throws IOException {
        var encontrados=new HashMap<String,String>();
        var solicitados=codigos.stream().limit(20).toList();
        var filtro=Set.copyOf(solicitados);
        if(filtro.isEmpty()){
            avisos.add("No se encontró un código SNIES explícito. Coteje los títulos con la institución.");
            return List.of();
        }
        try(var in=new ClassPathResource("snies/programas.tsv.gz").getInputStream()){
            byte[] recurso=in.readAllBytes();
            if(!HUELLA.equals(Planeacion.sha(recurso)))throw new IOException("Catálogo distinto");
            try(var lector=new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(new ByteArrayInputStream(recurso)),StandardCharsets.UTF_8))){
                for(String fila;(fila=lector.readLine())!=null;){
                    int fin=fila.indexOf('\t');
                    if(fin<=0)throw new IOException();
                    String id=fila.substring(0,fin);
                    if(filtro.contains(id)){
                        String registro="SNIES "+id+" · "+fila.substring(fin+1).replace("\t"," · ")+" · corte "+CORTE_SNIES;
                        if(encontrados.put(id,registro)!=null)throw new IOException("Código ambiguo");
                    }
                }
            }
        }
        if(codigos.size()>20)avisos.add("Se consultaron los primeros 20 códigos. Revise los demás.");
        for(String codigo:solicitados)if(!encontrados.containsKey(codigo))
            avisos.add("El código SNIES "+codigo+" requiere cotejo con la institución.");
        return solicitados.stream().map(encontrados::get).filter(Objects::nonNull).toList();
    }

    private static Set<String> palabras(String texto){
        var tokens=new HashSet<String>();
        for(String t:Normalizer.normalize(texto,Normalizer.Form.NFD).replaceAll("\\p{M}","")
                .toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))if(t.length()>3)tokens.add(t);
        return tokens;
    }
    private record Par(int fila,int linea,double indice){}
    static List<String> cruces(List<Map<String,Object>> funciones,List<String> obligaciones){
        // Índice de Jaccard y tres sugerencias como máximo. No asignar experiencia por similitud.
        var pares=new ArrayList<Par>();
        var terminos=obligaciones.stream().map(MotorCps::palabras).toList();
        for(var f:funciones){
            var a=palabras(texto(f,"texto"));if(a.isEmpty())continue;
            for(int j=0;j<terminos.size();j++){
                var b=terminos.get(j);int comunes=0;
                for(String palabra:a)if(b.contains(palabra))comunes++;
                if(comunes>0)pares.add(new Par((int)f.get("fila"),j+1,(double)comunes/(a.size()+b.size()-comunes)));
            }
        }
        return pares.stream().sorted(Comparator.comparingDouble(Par::indice).reversed()
                .thenComparingInt(Par::fila).thenComparingInt(Par::linea)).limit(3)
            .map(p->"Fila "+p.fila+" de experiencia y línea "+p.linea+" de obligaciones").toList();
    }
    static long dias(List<List<String>> tramos){
        // Segundo cómputo por eventos de entrada y salida. Incluye ambos extremos de cada intervalo.
        var eventos=new TreeMap<Long,Integer>();
        for(var t:tramos){
            long inicio=LocalDate.parse(t.getFirst()).toEpochDay(),fin=LocalDate.parse(t.getLast()).toEpochDay();
            validar(fin>=inicio,"Revise las fechas de vinculación.");
            eventos.merge(inicio,1,Integer::sum);eventos.merge(fin+1,-1,Integer::sum);
        }
        long anterior=0,total=0;int activos=0;
        for(var punto:eventos.entrySet()){
            if(activos>0)total+=punto.getKey()-anterior;
            activos+=punto.getValue();anterior=punto.getKey();
        }
        return total;
    }
    private static boolean hayQr(BufferedImage imagen,List<String> avisos){
        int ancho=imagen.getWidth(),alto=imagen.getHeight();
        int[] pixeles=imagen.getRGB(0,0,ancho,alto,null,0,ancho);
        var binario=new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(ancho,alto,pixeles)));
        try{
            // Ningún contenido del QR se guarda, sigue o ejecuta.
            new QRCodeReader().decode(binario,Map.of(DecodeHintType.TRY_HARDER,true));return true;
        }catch(NotFoundException ausente){return false;}
        catch(ReaderException ilegible){avisos.add("Un código no pudo leerse. Revise el original con el emisor.");return false;}
    }
    static String revisarPdf(byte[] pdf,String huella,List<String> avisos) {
        if(pdf.length==0)return "SIN_ANEXO_DE_FORMACION";
        validar(Planeacion.sha(pdf).equals(huella),"El soporte de formación cambió.");
        try(var doc=Loader.loadPDF(pdf)){
            var render=new PDFRenderer(doc);render.setSubsamplingAllowed(true);
            int n=doc.getNumberOfPages();boolean visto=false;
            if(n>10)avisos.add("Se examinaron las diez primeras páginas. Revise las páginas restantes.");
            for(int j=0;j<Math.min(10,n);j++){
                var caja=doc.getPage(j).getCropBox();
                float lado=Math.max(caja.getWidth(),caja.getHeight());
                if(!Float.isFinite(lado)||lado<1||lado>12000)throw new IOException();
                var imagen=render.renderImage(j,Math.min(2.5f,1650f/lado));
                try{if(hayQr(imagen,avisos)){visto=true;break;}}finally{imagen.flush();}
            }
            if(visto){
                avisos.add("Se leyó un QR en el anexo. Confirme la autenticidad con la institución emisora.");
                return "QR_DECODIFICADO";
            }
            avisos.add("No se identificó un QR legible en las páginas revisadas. Compruebe el documento original.");
            return "SIN_QR_DETECTADO";
        }catch(IOException|RuntimeException ex){
            avisos.add("La inspección del soporte fue incompleta. Coteje el original con el emisor.");
            return "LECTURA_INCOMPLETA";
        }
    }

    @SuppressWarnings("unchecked")
    Map<String,Object> consultar(Entrada e,int estimacion){
        if(!cupos.tryAcquire())return pendiente("Motor ocupado. Repita la consulta para completar el cruce.");
        try{
            var d=e.datos();
            long total=dias((List<List<String>>)d.get("tramos"));
            if(total!=estimacion)return pendiente("Los cálculos de tiempo difieren. Revise los períodos.");
            var avisos=new ArrayList<String>();
            var catalogo=programas((Set<String>)d.get("snies"),avisos);
            var pares=cruces((List<Map<String,Object>>)d.get("funciones"),(List<String>)d.get("obligaciones"));
            if(pares.isEmpty())avisos.add("Coteje las certificaciones. Faltan pares identificables de funciones y obligaciones.");
            String huella=texto(d,"huella");
            String qr=revisarPdf(e.pdf(),huella,avisos);
            return Map.of("version",VERSION,"modo","contratacion_cps","dias",total,"control","CALCULADO",
                    "programas",catalogo,"cruces",pares,"qr",qr,"soporte",huella,"avisos",avisos);
        }catch(IOException ex){
            return pendiente("No se pudo confirmar el catálogo del motor. Verifique la instalación y repita la consulta.");
        }finally{cupos.release();}
    }
}
