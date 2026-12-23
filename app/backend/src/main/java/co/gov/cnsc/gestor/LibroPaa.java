package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Cuadre.*;
import static co.gov.cnsc.gestor.PlanAnual.seccion;
import java.math.BigDecimal;
import java.io.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/** Libro de revisión interna por corte. Los textos se escriben siempre como literales. */
final class LibroPaa {
 private final Workbook libro;
 private final CellStyle titulo,banda,cuerpo,importe,alterno,valor;
 private final String leyenda;
 private LibroPaa(Workbook libro,Map<String,Object> d,boolean vigente){
  this.libro=libro;
  var docs=filas(d,"soportes");
  leyenda="CNSC   /   PAA "+d.get("vigencia")+"    ·    VERSIÓN "+d.get("version")+"    ·    "+
    (vigente?"CONCILIADO":"HISTÓRICO")+"    /    "+(docs.isEmpty()?"Sin soporte de aprobación":"Aprobación registrada · "+texto(docs.getFirst(),"referencia"));
  titulo=estilo(IndexedColors.DARK_BLUE,true,false);
  banda=estilo(IndexedColors.TEAL,true,false);
  cuerpo=estilo(IndexedColors.WHITE,false,false);
  importe=estilo(IndexedColors.WHITE,false,true);
  alterno=estilo(IndexedColors.LIGHT_CORNFLOWER_BLUE,false,false);
  valor=estilo(IndexedColors.LIGHT_CORNFLOWER_BLUE,false,true);
 }
 private CellStyle estilo(IndexedColors fondo,boolean cabecera,boolean numero){
  var estilo=libro.createCellStyle();
  estilo.setFillForegroundColor(fondo.getIndex());estilo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
  estilo.setVerticalAlignment(VerticalAlignment.CENTER);
  var f=libro.createFont();f.setBold(cabecera);f.setFontName("Calibri");f.setFontHeightInPoints((short)11);
  f.setColor((cabecera?IndexedColors.WHITE:IndexedColors.DARK_BLUE).getIndex());estilo.setFont(f);
  estilo.setWrapText(!numero);
  if(numero)estilo.setDataFormat(libro.createDataFormat().getFormat("#,##0;[Red](#,##0);0"));
  return estilo;
 }
 private void tabla(String nombre,String campos,String cabecera,int[] anchos,List<Map<String,Object>> datos){
  var hoja=libro.createSheet(nombre);String[] llaves=campos.split(" "),titulos=cabecera.split(";");
  var r0=hoja.createRow(0);r0.setHeightInPoints(36);
  var c0=r0.createCell(0);c0.setCellValue(leyenda);c0.setCellStyle(titulo);
  hoja.addMergedRegion(new CellRangeAddress(0,0,0,llaves.length-1));
  var r=hoja.createRow(1);r.setHeightInPoints(32);
  for(int j=0;j<llaves.length;j++){
   hoja.setColumnWidth(j,anchos[j]*256);
   var c=r.createCell(j);c.setCellValue(titulos[j]);c.setCellStyle(banda);
  }
  int i=2;
  for(var d:datos){
   boolean par=i%2==0;
   var fila=hoja.createRow(i++);int alto=1;
   for(int j=0;j<llaves.length;j++){
    var c=fila.createCell(j);
    Object x=d.get(llaves[j]);
    if(x instanceof Number n&&new BigDecimal(n.toString()).precision()<=15){
     c.setCellValue(n.doubleValue());c.setCellStyle(par?importe:valor);
    }else{
     String t=Objects.toString(x,"");
     validar(t.length()<=32767,"Una celda supera el máximo de Excel. Consulte el detalle de la versión.");
     c.setCellValue(t);c.setCellStyle(par?cuerpo:alterno);
     alto=Math.max(alto,1+t.length()/Math.max(4,anchos[j]-3));
    }
   }
   fila.setHeightInPoints(Math.min(390,11+16*alto));
  }
  hoja.createFreezePane(1,2);
  if(!datos.isEmpty())hoja.setAutoFilter(new CellRangeAddress(1,i-1,0,llaves.length-1));
  hoja.setDisplayGridlines(false);hoja.setFitToPage(true);hoja.getPrintSetup().setLandscape(true);
  hoja.getPrintSetup().setFitWidth((short)1);hoja.getPrintSetup().setFitHeight((short)0);
  hoja.getFooter().setRight("CNSC · "+nombre+" · &P de &N");
 }
 private void llenar(Map<String,Object> d){
  var v=seccion(d,"valores");
  var resumen=new ArrayList<Map<String,Object>>();
  for(String[] fila:new String[][]{{"Adquisiciones incluidas","actual","futura"},{"Exclusiones justificadas","excluidoActual","excluidoFuturo"},{"Necesidades conciliadas","conciliadoActual","conciliadoFuturo"}}){
   BigDecimal k=Planeacion.monto(v.get(fila[1])),l=Planeacion.monto(v.get(fila[2]));
   resumen.add(Map.of("grupo",fila[0],"actual",k,"futura",l,"total",k.add(l)));
  }
  tabla("Balance","grupo actual futura total","Componente;Vigencia actual · COP;Vigencias futuras · COP;Total · COP",new int[]{40,26,26,26},resumen);
  tabla("Líneas PAA","linea dependencias necesidades rubros actual futura total","Línea de PAA;Dependencias;Necesidades;Rubros y recursos;Vigencia · COP;Futuras · COP;Total · COP",
    new int[]{19,23,17,48,22,22,22},filas(d,"lineas"));
  tabla("Distribución","linea id revision area tipo objeto rubro actual futura total soporteVF justificacion proyecto",
    "Línea o exclusión;Necesidad;Revisión;Área;Tipo;Objeto;Rubro y recurso;Vigencia · COP;Futuras · COP;Total · COP;Soporte VF;Motivo;Proyecto",
    new int[]{19,14,13,11,18,64,35,21,21,21,35,42,24},filas(d,"detalle"));
  tabla("Techos","rubro nombre techo comprometidoPlan otros saldo","Rubro y recurso;Partida;Apropiación · COP;Necesidades · COP;Otras afectaciones · COP;Saldo · COP",
    new int[]{38,52,23,23,23,23},filas(d,"techos"));
  tabla("Actos","tipo instrumento numero fecha sha256","Acto;Instrumento;Número;Fecha;Huella SHA-256 del PDF",
    new int[]{26,18,20,18,72},filas(d,"actos"));
  tabla("Cierres","codigo sigla nombre cantidad id instante","Código;Sigla;Dependencia;Necesidades;Registro;Cierre del reporte",
    new int[]{13,16,56,17,14,36},filas(d,"cierres"));
  var avales=new ArrayList<Map<String,Object>>();
  for(var a:filas(d,"conformidades")){
   var r=new LinkedHashMap<>(a);r.put("huella",d.get("huella"));r.put("revision",d.get("presupuesto"));avales.add(r);
  }
  tabla("Conformidades","rol usuario instante soporte revision huella","Oficina;Cuenta;Registro;Soporte;Rev. presupuesto;Huella de la revisión",
    new int[]{16,22,36,46,19,72},avales);
  tabla("Aprobación","registro referencia fecha rol usuario motivo sha","Registro;Referencia;Fecha;Oficina;Registró;Constancia del cotejo;Huella SHA-256 del PDF",
    new int[]{12,28,16,14,22,50,72},filas(d,"soportes"));
 }
 static byte[] generar(Map<String,Object> d,boolean vigente)throws IOException{
  try(var libro=new SXSSFWorkbook(100);var salida=new ByteArrayOutputStream()){
   libro.setCompressTempFiles(true);new LibroPaa(libro,d,vigente).llenar(d);libro.write(salida);return salida.toByteArray();
  }
 }
}
