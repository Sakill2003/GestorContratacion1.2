package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.texto;
import static co.gov.cnsc.gestor.Gestor.validar;
import static java.math.BigDecimal.ZERO;
import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;

/** Exportación del F-GF-004 V4. La hoja Control conserva la instantánea de la base. */
final class FormatoNecesidades {
    static final int LIMITE=3000;
    private static final String RECURSO="/necesidades/F-GF-004-V4.xlsx";
    private static final String[] TEXTO={"rubro","idPaa","idAnterior","objeto","actividad","producto",
        "proyecto","concepto","contratista","observaciones"};
    private static final String COLUMNAS="BCDEMNOPQU";
    private static final List<String> TITULOS=List.of("Fila Excel","ID interno","Estado","Prioridad","Tipo",
        "Gasto","Código perfil","Perfil","Tabla base","Fecha ficha","Mensual I","Actual K","Futura L","Total J",
        "Diferencia T","Avisos","Por revisar","Revisión");
    private FormatoNecesidades(){}

    static void validarCantidad(int cantidad){
        validar(cantidad<=LIMITE,"El F-GF-004 admite hasta 3.000 necesidades activas por dependencia. No se generó un archivo parcial.");
    }

    private static BigDecimal numero(Map<String,Object> f,String campo){
        if(texto(f,campo).isEmpty())return ZERO;
        return new BigDecimal(texto(f,campo));
    }
    private static void poner(Cell c,Object valor){
        if(valor==null)return;
        if(valor instanceof Number n){
            BigDecimal x=new BigDecimal(n.toString()).stripTrailingZeros();
            validar(x.precision()<=15 && x.precision()-x.scale()<=15
                    && BigDecimal.valueOf(x.doubleValue()).compareTo(x)==0,
                "El valor de "+c.getAddress()+" supera la precisión de Excel. Revise la ficha antes de exportar.");
            c.setCellValue(x.doubleValue());
        }else{
            String t=valor.toString();
            validar(t.length()<=32767 && t.codePoints().allMatch(p->p==9 || p==10 || p==13 ||
                p>=32 && (p<0xd800||p>0xdfff) && p!=65534 && p!=65535),
                "La celda "+c.getAddress()+" excede la capacidad de Excel o contiene caracteres incompatibles.");
            if(!t.isEmpty())c.setCellValue(t);
        }
    }
    private static void formula(XSSFRow r,int col,String formula,BigDecimal resultado){
        var c=r.getCell(col);
        c.setCellFormula(formula);
        poner(c,resultado);
    }

    private static XSSFCellStyle estilo(XSSFWorkbook w,IndexedColors color,boolean cabecera){
        var e=w.createCellStyle();
        e.setFillForegroundColor(color.getIndex());e.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        var fuente=w.createFont();fuente.setFontName("Calibri");fuente.setFontHeightInPoints((short)10);
        fuente.setColor((cabecera?IndexedColors.WHITE:IndexedColors.DARK_BLUE).getIndex());fuente.setBold(cabecera);
        e.setFont(fuente);e.setWrapText(true);e.setVerticalAlignment(VerticalAlignment.CENTER);
        return e;
    }
    private static void titulo(XSSFSheet s,int n,String contenido,XSSFCellStyle e){
        var r=s.createRow(n);r.setHeightInPoints(30);
        var c=r.createCell(0);c.setCellStyle(e);poner(c,contenido);
        s.addMergedRegion(new CellRangeAddress(n,n,0,9));
    }
    private static void avisos(Set<String> destino,Object datos){
        if(datos instanceof List<?> lista)for(Object item:lista)if(item!=null)destino.add(item.toString());
    }

    private static final class Control {
        final XSSFSheet hoja;
        final XSSFCellStyle normal,alterna,advertencia,error,dinero;
        final Map<String,Map<String,Object>> perfiles=new HashMap<>();
        final Planeacion.Escenario escenario;
        Control(XSSFWorkbook w,Planeacion.Escenario e,String area,int cantidad,LocalDate fecha){
            hoja=w.createSheet("Control");escenario=e;
            for(var t:e.tarifas())perfiles.put(texto(t,"codigo"),t);
            normal=estilo(w,IndexedColors.WHITE,false);
            alterna=estilo(w,IndexedColors.PALE_BLUE,false);
            advertencia=estilo(w,IndexedColors.LIGHT_YELLOW,false);
            error=estilo(w,IndexedColors.ROSE,false);
            dinero=estilo(w,IndexedColors.WHITE,false);
            dinero.setDataFormat(w.createDataFormat().getFormat("#,##0.##########;[Red](#,##0.##########);0"));
            var cabecera=estilo(w,IndexedColors.DARK_TEAL,true);
            titulo(hoja,0,"Necesidades de "+e.vigencia()+" · "+area+" · "+cantidad+" fichas activas · Corte "+fecha,cabecera);
            boolean proyectada=e.base()!=e.vigencia();
            String estado=!e.definido()?"Tabla pendiente de definición.":
                (proyectada?"Proyección con la tabla de "+e.base()+".":"Tabla de "+e.vigencia()+".");
            titulo(hoja,1,estado+" "+e.referencia(),!e.definido()||proyectada?advertencia:alterna);
            titulo(hoja,2,"Copia para revisión. Los importes de Control corresponden a la base al descargar. Las fórmulas de F-GF-004 se actualizan al editar el libro.",normal);
            int[] anchos={11,15,16,12,20,20,13,30,13,15,20,20,20,20,20,55,55,12};
            var titulos=hoja.createRow(3);titulos.setHeightInPoints(30);
            for(int i=0;i<TITULOS.size();i++){
                hoja.setColumnWidth(i,anchos[i]*256);
                var c=titulos.createCell(i);poner(c,TITULOS.get(i));c.setCellStyle(cabecera);
            }
            hoja.createFreezePane(2,4);
            if(cantidad>0)hoja.setAutoFilter(new CellRangeAddress(3,cantidad+3,0,TITULOS.size()-1));
        }

        void fila(int i,Map<String,Object> ficha,Set<String> notas,Set<String> errores){
            String codigo=texto(ficha,"perfil");
            var perfil=perfiles.get(codigo);
            boolean personal="PERSONAL".equals(ficha.get("tipo"));
            if(personal){
                if(!escenario.definido())errores.add("Falta definir la tabla de honorarios de la vigencia.");
                else if(perfil==null)errores.add("Confirme el perfil de la columna I.");
                else if(numero(ficha,"mensual").compareTo(numero(perfil,"mensual"))!=0)
                    errores.add("La columna I difiere del valor de la tabla de referencia.");
                if(escenario.definido() && escenario.base()!=escenario.vigencia())
                    notas.add("Proyección con la tabla de "+escenario.base()+". Solicite la tabla de "+escenario.vigencia()+".");
            }
            avisos(notas,ficha.get("alertas"));avisos(errores,ficha.get("errores"));
            if(!texto(ficha,"nota").isEmpty())notas.add(texto(ficha,"nota"));
            var r=hoja.createRow(4+i);
            String aviso=String.join("\n",notas),errorFicha=String.join("\n",errores);
            Object[] campos={11+i,texto(ficha,"id"),ficha.get("estado"),ficha.get("prioridad"),ficha.get("tipo"),
                ficha.get("gasto"),codigo,perfil==null?"":perfil.get("perfil"),ficha.get("base"),ficha.get("fecha"),
                personal?ficha.get("mensual"):null,ficha.get("actual"),ficha.get("futura"),ficha.get("total"),
                ficha.get("diferencia"),aviso,errorFicha,ficha.get("revision")};
            for(int j=0;j<campos.length;j++){
                var c=r.createCell(j);poner(c,campos[j]);
                c.setCellStyle(j==16&&!errores.isEmpty()?error:j==15&&!notas.isEmpty()?advertencia:
                    j>=10&&j<=14?dinero:i%2==0?normal:alterna);
            }
            int lineas=Math.max(lineas(aviso,48),lineas(errorFicha,48));
            r.setHeightInPoints(Math.min(405,Math.max(36,16*lineas+8)));
        }
    }

    private static int lineas(String campo,int ancho){
        return campo.lines().mapToInt(l->1+l.length()/ancho).sum();
    }
    private static boolean distinta(Map<String,Object> datos,String clave,BigDecimal importe){
        return !texto(datos,clave).isBlank() && numero(datos,clave).compareTo(importe)!=0;
    }
    private static void registrar(XSSFRow r,int i,Map<String,Object> d,Control control,BigDecimal tasa,
                                   String formulaJ,String formulaL){
        int n=i+11;
        boolean personal=d==null || "PERSONAL".equals(d.get("tipo"));
        var notas=new LinkedHashSet<String>();var errores=new LinkedHashSet<String>();
        poner(r.getCell(0),d!=null&&!texto(d,"item").isBlank()?d.get("item"):i+1);
        if(d==null)d=Map.of();
        int alto=2;
        for(int k=0;k<TEXTO.length;k++){
            int j=COLUMNAS.charAt(k)-'A';
            poner(r.getCell(j),d.get(TEXTO[k]));
            alto=Math.max(alto,lineas(texto(d,TEXTO[k]),j==4?46:24));
        }
        poner(r.getCell(5),d.get("mes"));poner(r.getCell(6),d.get("duracion"));
        String unidad=texto(d,"unidad");
        poner(r.getCell(7),switch(unidad){case "MESES"->"Mes (s)";case "DIAS"->"Día(s)";case "ANIOS"->"Año(s)";default->unidad;});
        if(personal)poner(r.getCell(8),d.get("mensual"));
        poner(r.getCell(17),d.get("directo"));poner(r.getCell(18),d.get("indirecto"));
        var base=numero(d,"mensual").multiply(BigDecimal.ONE.add(tasa));
        var duracion=numero(d,"duracion");
        var actual=base.setScale(-3,RoundingMode.UP).multiply(duracion);
        var futura=duracion.add(numero(d,"mes")).subtract(BigDecimal.valueOf(13)).max(ZERO).multiply(base);
        boolean difiere=personal && (distinta(d,"actual",actual)||distinta(d,"futura",futura));
        if(personal && !d.isEmpty() && (!"MESES".equals(unidad)||difiere)){
            errores.add("La duración o los valores de la ficha no reproducen K y L. Se conservaron los importes guardados sin aplicar las fórmulas mensuales.");
            personal=false;
        }
        if(personal){
            formula(r,10,"ROUNDUP((I"+n+"*$E$8)+I"+n+",-3)*G"+n,actual);
            formula(r,11,formulaL,futura);
        }else{
            actual=numero(d,"actual");futura=numero(d,"futura");
            poner(r.getCell(10),actual);poner(r.getCell(11),futura);
            if(texto(d,"tipo").isBlank())errores.add("Falta clasificar esta necesidad. K y L conservan los valores registrados.");
        }
        var total=actual.add(futura);
        var diferencia=actual.subtract(numero(d,"directo")).subtract(numero(d,"indirecto"));
        formula(r,9,formulaJ,total);
        formula(r,19,"K"+n+"-R"+n+"-S"+n,diferencia);
        if(distinta(d,"total",total)||distinta(d,"diferencia",diferencia))
            errores.add("Revise las diferencias entre los cálculos de J o T y los importes de la base.");
        if(diferencia.signum()!=0)errores.add("T no está en cero. Revise los costos directos e indirectos.");
        if(alto>24)notas.add("Hay texto extenso. Consúltelo en la barra de fórmulas.");
        if(!d.isEmpty()){
            r.setHeightInPoints(Math.min(405,alto*16+6));
            control.fila(i,d,notas,errores);
        }
    }

    static byte[] generar(String dependencia,Planeacion.Escenario escenario,List<Map<String,Object>> filas,LocalDate fecha)
            throws IOException {
        validarCantidad(filas.size());
        BigDecimal tasa=escenario.definido() && escenario.base()<escenario.vigencia()?escenario.incremento():ZERO;
        try(var in=FormatoNecesidades.class.getResourceAsStream(RECURSO);
            var w=new XSSFWorkbook(Objects.requireNonNull(in)); var salida=new ByteArrayOutputStream()){
            var s=w.getSheet("F-GF-004");
            var control=new Control(w,escenario,dependencia,filas.size(),fecha);
            s.getRow(5).getCell(3).setCellValue(fecha);
            poner(s.getRow(6).getCell(4),dependencia);
            poner(s.getRow(7).getCell(4),tasa);
            var porcentaje=w.createCellStyle();porcentaje.cloneStyleFrom(s.getRow(7).getCell(4).getCellStyle());
            porcentaje.setDataFormat(w.createDataFormat().getFormat("0.0000%"));s.getRow(7).getCell(4).setCellStyle(porcentaje);
            poner(s.getRow(5).getCell(9),"Vigencia "+escenario.vigencia()+" · "+filas.size()+" fichas activas");
            poner(s.getRow(6).getCell(9),"Consulta de necesidades · Ver hoja Control");
            poner(s.getRow(7).getCell(9),!escenario.definido()?"Tabla pendiente":escenario.base()!=escenario.vigencia()?
                "Proyección con tabla de "+escenario.base():"Tabla de "+escenario.vigencia());
            s.setColumnWidth(1,30*256);s.setColumnWidth(4,53*256);s.setColumnWidth(20,34*256);
            for(int j:new int[]{8,9,10,11,17,18,19})s.setColumnWidth(j,23*256);
            var modelo=s.getRow(10);
            String formulaJ=modelo.getCell(9).getCellFormula(), formulaL=modelo.getCell(11).getCellFormula();
            int cantidad=Math.max(8,filas.size());
            var tabla=s.getTables().getFirst();
            String rango="C10:U"+(cantidad+10);
            tabla.getCTTable().setRef(rango);tabla.getCTTable().getAutoFilter().setRef(rango);
            tabla.updateReferences();
            // J y L usan referencias estructuradas de Tabla8. Solo estas fórmulas de la plantilla se copian.
            w.setCellFormulaValidation(false);
            var cadena=w.getCalculationChain();
            int idHoja=(int)w.getCTWorkbook().getSheets().getSheetArray(0).getSheetId();
            for(int i=0;i<cantidad;i++){
                var r=s.getRow(10+i);
                if(r==null){
                    r=s.createRow(10+i);
                    for(int j=0;j<21;j++)r.createCell(j).setCellStyle(modelo.getCell(j).getCellStyle());
                }
                for(int j:new int[]{9,10,11,19}){
                    var c=r.getCell(j,Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                    if(cadena!=null && i<8)cadena.removeItem(idHoja,c.getAddress().formatAsString());
                    if(c.getCTCell().isSetF())c.getCTCell().unsetF();
                    c.setBlank();
                }
                registrar(r,i,i<filas.size()?filas.get(i):null,control,tasa,formulaJ,formulaL);
            }
            w.setForceFormulaRecalculation(true);
            s.setAutobreaks(true);s.setFitToPage(true);
            s.getPrintSetup().setLandscape(true);
            s.getPrintSetup().setFitWidth((short)1);s.getPrintSetup().setFitHeight((short)0);
            s.setRepeatingRows(CellRangeAddress.valueOf("10:10"));
            w.write(salida);
            return salida.toByteArray();
        }
    }
}
