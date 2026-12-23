package co.gov.cnsc.gestor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.*;

/** Solicitud para firma, F-GF-001 v11, a partir de las imputaciones individuales del expediente. */
final class FormatoCdp {
    private FormatoCdp() {}
    private static final Locale CO=Locale.forLanguageTag("es-CO");
    // En Excel se admiten 15 cifras significativas. El límite evita recortar un peso en la apertura.
    private static final long LIMITE=999_999_999_999_999L;

    private record Fila(String codigo,String recurso,String uso,long valor,long futura,String recursoVF,
                        String soporte,String linea,String proyecto,String producto,String convocatoria) {
        boolean inversion(){ return codigo.startsWith("C-"); }
    }

    private static void exigir(boolean bien,String aviso){
        if(!bien)throw new IllegalArgumentException(aviso);
    }

    private static String dato(Map<?,?> m,String clave){
        String s=Objects.toString(m.get(clave),"").strip().replaceAll("[\\s\\p{Z}]+"," ");
        exigir(s.length()<=32767 && s.codePoints().allMatch(c->c>=32 && c!=65534 && c!=65535),
            "Revise la extensión o los caracteres de "+clave+".");
        return s;
    }
    private static String obligatorio(String s,String etiqueta){
        exigir(!s.isBlank(),"Complete "+etiqueta+" para solicitar el CDP.");
        return s;
    }
    private static String campo(Map<?,?> datos,String clave){
        return obligatorio(dato(datos,clave),clave);
    }
    private static String elegir(String... opciones){
        for(String s:opciones)if(!s.isBlank())return s;
        return "";
    }
    private static long pesos(String texto){
        try {
            BigDecimal n=new BigDecimal(texto);
            exigir(n.signum()>=0 && n.compareTo(BigDecimal.valueOf(LIMITE))<=0,
                "Revise los importes de la solicitud. Se admiten hasta 15 cifras en pesos enteros.");
            return n.longValueExact();
        } catch (NumberFormatException|ArithmeticException e) {
            throw new IllegalArgumentException("Use pesos enteros, sin redondear ni incluir separadores de miles.");
        }
    }

    private static List<Fila> imputaciones(Map<String,Object> d,long total){
        var resultado=new ArrayList<Fila>();
        exigir(d.get("distribucion") instanceof List<?>,"Faltan las imputaciones del contrato.");
        long suma=0;
        for(Object objeto:(List<?>)d.get("distribucion")){
            exigir(objeto instanceof Map<?,?>,"Revise la distribución del contrato.");
            Map<?,?> fila=(Map<?,?>)objeto;
            long valor=pesos(campo(fila,"valor")), futura=pesos(elegir(dato(fila,"futura"),"0"));
            if(valor+futura==0)continue;
            String[] clave=campo(fila,"rubro").split("\\|",-1);
            String codigo=clave[0].strip(), recurso=dato(fila,"recurso");
            exigir(clave.length==1 || clave.length==2 && (recurso.isBlank() || recurso.equals(clave[1].strip())),
                "El recurso de la partida no coincide con la distribución.");
            if(clave.length==2)recurso=clave[1].strip();
            boolean inv=codigo.startsWith("C-");
            exigir(codigo.matches("(A-02-|C-)[0-9A-Za-z]+(-[0-9A-Za-z]+)*"),
                "Seleccione una partida final de bienes y servicios o de inversión.");
            exigir(recurso.equals("20") || inv && recurso.equals("21"),"Revise el recurso de "+codigo+" en el F-GF-001.");
            String linea=obligatorio(elegir(dato(fila,"linea"),dato(fila,"idPaa"),dato(d,"linea"),dato(d,"idPaa")),"la línea del PAA");
            exigir(!linea.equalsIgnoreCase("NO APLICA"),"La solicitud debe indicar una línea del PAA.");
            String uso=elegir(dato(fila,"uso"),dato(d,"uso")).split(" ")[0];
            exigir(uso.matches(inv?"1\\.3\\.([5-9]|10)":"2\\.3\\.[1-6]"),"Revise el uso del gasto en "+codigo+".");
            String proyecto=elegir(dato(fila,"proyecto"),dato(d,"proyecto"));
            String producto=elegir(dato(fila,"producto"),dato(d,"producto"));
            if(inv)exigir(!proyecto.isEmpty()&&!producto.isEmpty(),"Indique el proyecto y el producto de inversión.");
            String soporte=elegir(dato(fila,"soporteVF"),dato(d,"soporteVF"));
            String recursoVF=elegir(dato(fila,"recursoFuturo"),recurso);
            if(futura>0){
                exigir(!soporte.isEmpty(),"Falta el soporte de autorización de la vigencia futura.");
                exigir(recursoVF.equals("20") || inv && recursoVF.equals("21"),"Revise el recurso de la vigencia futura.");
            }
            suma+=valor+futura;
            exigir(suma<=LIMITE,"El total supera la precisión de Excel.");
            resultado.add(new Fila(codigo,recurso,uso,valor,futura,recursoVF,soporte,linea,proyecto,producto,
                elegir(dato(fila,"convocatoria"),dato(d,"convocatoria"))));
        }
        exigir(suma==total && total>0,"La distribución corriente y futura no coincide con el valor del contrato.");
        var codigos=new HashSet<String>();
        for(var f:resultado)codigos.add(f.codigo);
        for(var f:resultado){
            for(int corte=f.codigo.lastIndexOf('-');corte>0;corte=f.codigo.lastIndexOf('-',corte-1))
                exigir(!codigos.contains(f.codigo.substring(0,corte)),"Retire la cuenta superior. Se deben imputar solo partidas finales.");
        }
        resultado.sort(Comparator.comparing(Fila::inversion));
        return resultado;
    }

    private static final String[] BASICOS={"","UN","DOS","TRES","CUATRO","CINCO","SEIS","SIETE","OCHO","NUEVE",
        "DIEZ","ONCE","DOCE","TRECE","CATORCE","QUINCE","DIECISÉIS","DIECISIETE","DIECIOCHO","DIECINUEVE",
        "VEINTE","VEINTIÚN","VEINTIDÓS","VEINTITRÉS","VEINTICUATRO","VEINTICINCO","VEINTISÉIS","VEINTISIETE","VEINTIOCHO","VEINTINUEVE"};
    private static final String[] DECENAS={"","","","TREINTA","CUARENTA","CINCUENTA","SESENTA","SETENTA","OCHENTA","NOVENTA"};
    private static final String[] CENTENAS={"","CIENTO","DOSCIENTOS","TRESCIENTOS","CUATROCIENTOS","QUINIENTOS","SEISCIENTOS","SETECIENTOS","OCHOCIENTOS","NOVECIENTOS"};

    private static String grupo(int n){
        if(n<30)return BASICOS[n];
        if(n<100)return DECENAS[n/10]+(n%10==0?"":" Y "+BASICOS[n%10]);
        if(n==100)return "CIEN";
        if(n<1000)return (CENTENAS[n/100]+" "+grupo(n%100)).strip();
        return ((n/1000==1?"MIL":grupo(n/1000)+" MIL")+" "+grupo(n%1000)).strip();
    }

    static String letras(long v){
        exigir(v>0 && v<=LIMITE,"Revise el total de la solicitud.");
        var partes=new StringJoiner(" ");
        int billones=(int)(v/1_000_000_000_000L), millones=(int)((v/1_000_000)%1_000_000);
        if(billones>0)partes.add(grupo(billones)+(billones==1?" BILLÓN":" BILLONES"));
        if(millones>0)partes.add(grupo(millones)+(millones==1?" MILLÓN":" MILLONES"));
        if(v%1_000_000>0)partes.add(grupo((int)(v%1_000_000)));
        else partes.add("DE");
        return partes.add(v==1?"PESO":"PESOS").add("MONEDA CORRIENTE").toString();
    }

    private static XSSFRow fila(XSSFSheet s,int n){
        return s.getRow(n-1)==null?s.createRow(n-1):s.getRow(n-1);
    }
    private static XSSFCell celda(XSSFSheet s,String ref){
        var c=new CellReference(ref);
        return fila(s,c.getRow()+1).getCell(c.getCol(),Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
    }
    private static void texto(XSSFSheet s,String ref,String valor){
        exigir(valor.length()<=32767,"El contenido de "+ref+" supera la capacidad del formato.");
        celda(s,ref).setCellValue(valor);
    }
    private static void altura(XSSFSheet s,int primera,int ultima,String valor,int caracteres){
        int lineas=valor.lines().mapToInt(l->Math.max(1,(l.length()+caracteres-1)/caracteres)).sum();
        float requerida=(lineas*16f+7)/(ultima-primera+1);
        exigir(requerida<=409,"Abrevie el texto de la fila "+primera+" para conservar su impresión legible.");
        for(int n=primera;n<=ultima;n++){
            var r=fila(s,n);
            r.setHeightInPoints(Math.max(r.getHeightInPoints(),requerida));
        }
    }

    // Q:Z contienen las listas del modelo en esas mismas filas. Solo se desplaza la parte impresa A:P.
    private static void copiar(XSSFSheet s,int origen,int destino){
        var a=fila(s,origen);var b=fila(s,destino);
        b.setHeight(a.getHeight());
        for(int i=0;i<16;i++){
            var desde=a.getCell(i);
            var hasta=b.getCell(i,Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
            hasta.setBlank();
            if(desde==null){b.removeCell(hasta);continue;}
            hasta.setCellStyle(desde.getCellStyle());
            switch(desde.getCellType()){
                case STRING -> hasta.setCellValue(desde.getRichStringCellValue());
                case NUMERIC -> hasta.setCellValue(desde.getNumericCellValue());
                case BOOLEAN -> hasta.setCellValue(desde.getBooleanCellValue());
                default -> { /* Las fórmulas del bloque se reconstruyen al final con los rangos ampliados. */ }
            }
        }
    }

    private static void ampliar(XSSFSheet s,int nA,int nC){
        int extra=nA+nC-2;
        if(extra==0)return;
        var regiones=s.getMergedRegions();
        for(int i=regiones.size()-1;i>=0;i--){
            var r=regiones.get(i);
            if(r.getFirstRow()<12)continue;
            s.removeMergedRegion(i);
        }
        for(int n=39;n>=13;n--)copiar(s,n,n+extra);
        for(int n=13;n<12+nA;n++)copiar(s,12,n);
        for(int n=12+nA;n<13+extra;n++)copiar(s,13+extra,n);
        for(var r:regiones){
            if(r.getFirstRow()<12)continue;
            if(r.getFirstRow()==12){
                for(int k=12;k<13+extra;k++)
                    s.addMergedRegion(new CellRangeAddress(k,k,r.getFirstColumn(),r.getLastColumn()));
            }else s.addMergedRegion(new CellRangeAddress(r.getFirstRow()+extra,r.getLastRow()+extra,
                r.getFirstColumn(),r.getLastColumn()));
        }
        for(var validacion:s.getCTWorksheet().getDataValidations().getDataValidationArray()){
            var refs=new ArrayList<String>();
            for(Object ref:validacion.getSqref()){
                var r=CellRangeAddress.valueOf(ref.toString());
                int primero=r.getFirstRow(),ultimo=r.getLastRow();
                if(primero==11 || primero==12){
                    r.setFirstRow(primero==11?11:11+nA);
                    r.setLastRow(ultimo==11?10+nA:12+extra);
                }else if(primero>12){
                    r.setFirstRow(primero+extra);r.setLastRow(ultimo+extra);
                }
                refs.add(r.formatAsString());
            }
            validacion.setSqref(refs);
        }
        s.getWorkbook().setPrintArea(0,0,15,0,38+extra);
        s.removeRowBreak(38);s.setRowBreak(38+extra);
    }

    private static void escribirFila(XSSFSheet s,int n,Fila f){
        boolean inv=f.inversion();
        String concepto=celda(s,inv?"U1":"R2").getStringCellValue();
        String detalle=celda(s,inv?"V3":"S4").getStringCellValue();
        int sufijo=Integer.parseInt(f.uso.substring(4));
        String uso=celda(s,inv?"W"+(sufijo+3):"T"+(sufijo+6)).getStringCellValue();
        exigir(uso.startsWith(f.uso+" "),"El uso no coincide con el clasificador institucional.");
        texto(s,"D"+n,concepto);
        texto(s,"G"+n,detalle);
        texto(s,"J"+n,uso);
        celda(s,"K"+n).setCellValue(Integer.parseInt(f.recurso));
        celda(s,"L"+n).setCellValue(f.valor);
        if(f.futura>0){
            celda(s,"M"+n).setCellValue(Integer.parseInt(f.recursoVF));
            celda(s,"N"+n).setCellValue(f.futura);
        }
        altura(s,n,n,concepto,15);
        altura(s,n,n,uso,21);
    }

    private static void formula(XSSFSheet s,String ref,String calculo) {
        var c=celda(s,ref);
        c.setCellFormula(calculo);
    }

    private static void totales(XSSFSheet s,int extra,List<Fila> distribucion,long total){
        int ultima=13+extra, sumas=ultima+1;
        for(int n=12;n<=sumas;n++)formula(s,"O"+n,"+L"+n+"+N"+n);
        formula(s,"L"+sumas,"SUM(L12:L"+ultima+")");
        formula(s,"N"+sumas,"SUM(N12:N"+ultima+")");
        var evaluador=s.getWorkbook().getCreationHelper().createFormulaEvaluator();
        evaluador.evaluateAll();
        long actual=distribucion.stream().mapToLong(Fila::valor).sum();
        exigir(celda(s,"L"+sumas).getNumericCellValue()==actual && celda(s,"N"+sumas).getNumericCellValue()==total-actual
            && celda(s,"O"+sumas).getNumericCellValue()==total,"No coincide el total calculado en el Excel de la solicitud.");
    }

    private static String reunir(List<Fila> partidas,java.util.function.Function<Fila,String> campo){
        var unicos=new LinkedHashSet<String>();
        for(var f:partidas)if(f.inversion() && !campo.apply(f).isBlank())unicos.add(campo.apply(f));
        return unicos.isEmpty()?"No aplica":String.join(" · ",unicos);
    }

    private static BigDecimal porcentaje(long valor,long total){
        return BigDecimal.valueOf(valor).movePointRight(2).divide(BigDecimal.valueOf(total),4,RoundingMode.HALF_UP);
    }

    private static String observaciones(Map<String,Object> d,List<Fila> partidas,long total){
        String necesidad=obligatorio(elegir(dato(d,"necesidad"),dato(d,"idNecesidad")),"el ID de necesidad");
        String honorarios=campo(d,"honorarios");
        if(honorarios.matches("[0-9]{1,15}"))honorarios="$"+NumberFormat.getIntegerInstance(CO).format(pesos(honorarios));
        var salida=new StringJoiner("\n");
        salida.add("Solicitud para firma · Vigencia "+campo(d,"vigencia")+" · Contrato "+campo(d,"contrato")+" · ID necesidad "+necesidad);
        salida.add("Plazo "+campo(d,"plazo")+" · Honorarios "+honorarios);
        long acumulado=0;
        for(var f:partidas){
            for(int t=0;t<=1;t++){
                long importe=t==0?f.valor:f.futura;
                if(importe==0)continue;
                // Las diferencias entre porcentajes acumulados conservan 100 % al mostrar cuatro decimales.
                BigDecimal p=porcentaje(acumulado+importe,total).subtract(porcentaje(acumulado,total));
                acumulado+=importe;
                String tipo=t==0?"Corriente":"Futura";
                String fuente=t==0?f.recurso:f.recursoVF;
                String apoyo=t==0?"":" · Autorización "+f.soporte;
                String conv=f.inversion() && !f.convocatoria.isEmpty()?" · "+f.convocatoria:"";
                salida.add("ID PAA "+f.linea+" · "+f.codigo+" · Recurso "+fuente+" · "+tipo+" · "+
                    p.stripTrailingZeros().toPlainString().replace('.',',')+" %"+conv+apoyo);
            }
        }
        if(!dato(d,"observaciones").isEmpty())salida.add(dato(d,"observaciones"));
        return salida.toString();
    }

    private static void firmas(XSSFSheet s,int extra,Map<String,Object> d,boolean opera,boolean inv){
        texto(s,"A"+(34+extra),"Firma:\n\nNombre: "+campo(d,"solicitante")+"\n\nCargo: "+campo(d,"cargo")+
            "\n\nDespacho / Dependencia: "+campo(d,"dependencia"));
        texto(s,"A"+(36+extra),"Firma:\n\nNombre: "+dato(d,"profesional"));
        StringJoiner controles=new StringJoiner("\n\n");
        if(inv)controles.add("Firma:\n\nNombre: "+dato(d,"responsableOap")+
            "\nCargo: Jefe de la Oficina Asesora de Planeación\nDependencia: OAP · Inversión\nN.º de viabilidad: "+dato(d,"viabilidad"));
        if(opera)controles.add("Firma:\n\nNombre: "+dato(d,"responsableDac")+
            "\nCargo: Director de Apoyo Corporativo\nDependencia: DAC · Funcionamiento");
        texto(s,"A"+(38+extra),controles.toString());
        texto(s,"I"+(38+extra),"Firma:\n\nNombre: "+dato(d,"ordenador")+"\n\nCargo: Ordenador del gasto\n\nDespacho / Dependencia: ");
        if(inv&&opera)fila(s,38+extra).setHeightInPoints(210);
    }

    /** Todas las cifras de la solicitud proceden del contrato, no de la suma de apropiaciones. */
    static byte[] generar(Map<String,Object> datos){
        exigir(datos!=null,"Faltan los datos de la solicitud.");
        long total=pesos(campo(datos,"total"));
        List<Fila> partidas=imputaciones(datos,total);
        String vigencia=campo(datos,"vigencia");
        exigir(vigencia.matches("[0-9]{4}"),"Revise la vigencia de la solicitud.");
        LocalDate fecha;
        try{fecha=LocalDate.parse(campo(datos,"fecha"));}
        catch(DateTimeParseException ex){throw new IllegalArgumentException("Revise la fecha de la solicitud.");}
        exigir(fecha.getYear()==Integer.parseInt(vigencia),"La fecha de la solicitud debe corresponder a su vigencia.");
        int na=(int)partidas.stream().filter(f->!f.inversion()).count(), nc=partidas.size()-na;
        int nA=Math.max(1,na), nC=Math.max(1,nc), extra=nA+nC-2;
        try (var fuente=FormatoCdp.class.getResourceAsStream("/cdp/F-GF-001.xlsx");
             var w=new XSSFWorkbook(Objects.requireNonNull(fuente,"Falta el F-GF-001."));
             var out=new ByteArrayOutputStream()){
            var s=w.getSheet("F-GF-001");
            ampliar(s,nA,nC);
            texto(s,"A8",campo(datos,"dependencia"));
            // HOY() alteraría retrospectivamente la solicitud al abrir un expediente histórico.
            var dia=celda(s,"L8");
            dia.setBlank();
            dia.setCellValue(fecha);
            var estilo=w.createCellStyle();
            estilo.cloneStyleFrom(dia.getCellStyle());
            estilo.setDataFormat(w.createDataFormat().getFormat("dd/mm/yyyy"));
            dia.setCellStyle(estilo);
            for(int i=0;i<partidas.size();i++)
                escribirFila(s,12+i+(na==0?1:0),partidas.get(i));
            String importe="Valor en Letras de la Solicitud: "+letras(total);
            texto(s,"A"+(16+extra),importe);
            altura(s,16+extra,17+extra,importe,136);
            var campos=Map.of("E19",campo(datos,"objetivo"),"E20",reunir(partidas,Fila::proyecto),
                "E21",reunir(partidas,Fila::producto),"E22",reunir(partidas,Fila::convocatoria),
                "A25",campo(datos,"objeto"),"E26",campo(datos,"anexos"));
            for(var e:campos.entrySet()){
                String columna=e.getKey().substring(0,1);
                int n=Integer.parseInt(e.getKey().substring(1))+extra;
                texto(s,columna+n,e.getValue());
                altura(s,n,n,e.getValue(),columna.equals("A")?140:118);
            }
            String notas=observaciones(datos,partidas,total);
            texto(s,"A"+(29+extra),notas);
            altura(s,29+extra,31+extra,notas,130);
            firmas(s,extra,datos,na>0,nc>0);
            totales(s,extra,partidas,total);
            s.setFitToPage(true);
            s.getPrintSetup().setFitWidth((short)1);
            s.getPrintSetup().setFitHeight((short)1);
            w.write(out);
            return out.toByteArray();
        }catch(IOException ex){
            throw new IllegalStateException("No se pudo generar el F-GF-001.",ex);
        }
    }
}
