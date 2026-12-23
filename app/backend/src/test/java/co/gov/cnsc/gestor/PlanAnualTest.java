package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfSystemProperty(named="ensayo.pg",matches="si")
class PlanAnualTest extends EnsayoCps {
 static final int Y=2026;
 static final String BASE="/api/2026", PAA=BASE+"/paa";
 @Autowired Presupuesto presupuesto;
 @Autowired PlanAnual plan;
 Cuenta oap,dac,consolida;
 Map<String,Object> distribucion(String linea,int k,int l){
  return Map.of("id",necesidad,"revision",1,"rubro",RUBRO+"|20","linea",linea,"valor",k,"futura",l,
    "justificacion","Ejercicio de exclusión","soporteVF","Constancia de prueba");
 }
 List<Map<String,Object>> reparto(){
  return List.of(distribucion("04",12000000,40),distribucion("04",3000000,30),distribucion("NO APLICA",519000,10));
 }
 void inicial()throws Exception{
  preparar(Y);
  oap=cuenta("OAP");dac=cuenta("DAC");consolida=cuenta("CONSOLIDADOR");
  db.update("""
    update necesidad set datos=datos||'{"futura":80,"total":15519080,"contratista":"DATO RESERVADO","objeto":"=Rótulo literal"}'::jsonb where id=?
    """,necesidad);
  db.update("insert into cierre_area(vigencia,area,ultima,usuario,constancia) select ?,codigo,0,?,'Ensayo' from area",Y,area.usuario());
 }
 JsonNode guardar(List<Map<String,Object>> lineas)throws Exception{
  var exp=Presupuesto.vacio(Y);
  var actos=new ArrayList<Map<String,Object>>();
  for(String t:Cuadre.TIPOS){
   var datos=pdf("Ejercicio de PAA "+t);String h=Planeacion.sha(datos);
   presupuesto.archivar(Y,t,h,datos,oap.usuario());
   var partidas=new ArrayList<Map<String,Object>>();
   for(String clase:List.of("INGRESO","GASTO")){
    String codigo=clase.equals("GASTO")?RUBRO:"I-01";
    partidas.add(Map.of("codigo",codigo,"nombre",clase+" de ensayo","valor",15519000,"clase",clase,
     "recurso","20","padre",codigo+"|20","pagina","1"));
   }
   actos.add(Map.of("tipo",t,"numero","Ejercicio "+t,"sha256",h,"verificado",true,"fecha","2026-01-01","partidas",partidas));
  }
  exp.put("revision",presupuesto.leer(Y).get("revision"));exp.put("actos",actos);
  exp.put("motivo","Cifras simuladas");exp.put("distribucion",lineas);
  return recibir(postJson(oap,BASE+"/presupuesto",exp)).path("informe");
 }
 String conciliar()throws Exception{
  var info=guardar(reparto());assertTrue(info.path("conciliable").asBoolean(),info.toString());
  String h=info.path("huella").asText();
  var nota=Map.of("huella",h,"soporte","Aval ficticio");
  recibir(postJson(oap,BASE+"/conformidad",nota));
  assertFalse(leer(dac,PAA).path("corte").path("vigente").asBoolean());
  recibir(postJson(dac,BASE+"/conformidad",nota));
  return h;
 }
 RequestBuilder adjuntar(Cuenta c,String h,int anterior,boolean cotejado,byte[] pdf){
  return multipart(PAA+"/1/aprobacion").file(new MockMultipartFile("archivo","ensayo.pdf","application/pdf",pdf))
   .param("huella",h).param("anterior",""+anterior).param("referencia","Acta de prueba").param("fecha","2026-01-05")
   .param("motivo","Cotejo de las partidas del ejemplo").param("cotejado",""+cotejado)
   .session(c.sesion()).header("X-CSRF-TOKEN",c.csrf());
 }
 @Test void guardaCadaCorteConSusImportesSinIncluirAlCandidato()throws Exception{
  inicial();var h=conciliar();plan.recuperar();
  var r=leer(consolida,PAA);var c=r.path("corte");
  assertEquals(1,r.path("versiones").size());assertEquals(h,c.path("huella").asText());
  assertTrue(c.path("vigente").asBoolean());assertFalse(c.toString().contains("DATO RESERVADO"));
  assertEquals(1,c.path("lineas").size());assertEquals(1,c.path("lineas").get(0).path("necesidades").asInt());
  assertEquals(15000070,c.path("valores").path("total").asLong());assertEquals(519000,c.path("valores").path("excluidoActual").asLong());
  assertEquals(10,c.path("valores").path("excluidoFuturo").asInt());
  assertEquals(0,c.path("techos").get(0).path("saldo").asInt());
  assertEquals(4,c.path("actos").size());assertEquals(12,c.path("cierres").size());assertEquals(2,c.path("conformidades").size());
  byte[] excel=archivo(oap,PAA+"/1/excel");
  try(var libro=new XSSFWorkbook(new ByteArrayInputStream(excel))){
   assertEquals(8,libro.getNumberOfSheets());
   assertEquals(15519080,libro.getSheet("Balance").getRow(4).getCell(3).getNumericCellValue());
   assertEquals("=Rótulo literal",libro.getSheet("Distribución").getRow(2).getCell(5).getStringCellValue());
   assertEquals("04",libro.getSheet("Líneas PAA").getRow(2).getCell(0).getStringCellValue());
  }
  var ruta=System.getProperty("ejemplo.paa");
  if(ruta!=null)java.nio.file.Files.write(java.nio.file.Path.of(ruta),excel,java.nio.file.StandardOpenOption.CREATE_NEW);
 }
 @Test void paraRegistrarSeExigenActoCotejoRolYVersion()throws Exception{
  inicial();var h=conciliar();var archivo=pdf("Aprobación general");
  for(Cuenta a:List.of(area,abogado,cuenta("CANDIDATO"))){
   mvc.perform(get(PAA).session(a.sesion())).andExpect(status().isForbidden());
   mvc.perform(get(PAA+"/1/excel").session(a.sesion())).andExpect(status().isForbidden());
   mvc.perform(get(PAA+"/1/aprobacion/1").session(a.sesion())).andExpect(status().isForbidden());
  }
  mvc.perform(adjuntar(consolida,h,0,true,archivo)).andExpect(status().isForbidden());
  mvc.perform(adjuntar(oap,h,0,false,archivo)).andExpect(status().isBadRequest());
  mvc.perform(adjuntar(dac,h,0,true,new byte[8])).andExpect(status().isBadRequest());
  mvc.perform(adjuntar(dac,"obsoleta",0,true,archivo)).andExpect(status().isConflict());
  recibir(adjuntar(oap,h,0,true,archivo));
  assertArrayEquals(archivo,archivo(consolida,PAA+"/1/aprobacion/1"));
  mvc.perform(adjuntar(dac,h,0,true,archivo)).andExpect(status().isConflict());
  mvc.perform(adjuntar(dac,h,1,true,archivo)).andExpect(status().isBadRequest());
  recibir(adjuntar(dac,h,1,true,pdf("Corrección")));
  assertEquals(2,leer(dac,PAA).path("corte").path("soportes").size());
  assertArrayEquals(archivo,archivo(oap,PAA+"/1/aprobacion/1"));
  mvc.perform(get("/api/2028/paa/1/aprobacion/1").session(oap.sesion())).andExpect(status().isBadRequest());
 }
 @Test void alConciliarDeNuevoNoSeTransfiereLaAprobacion()throws Exception{
  inicial();String h=conciliar();recibir(adjuntar(oap,h,0,true,pdf("Aprobación uno")));
  assertNotEquals(h,conciliar());
  var siguiente=leer(oap,PAA);assertEquals(2,siguiente.path("versiones").size());
  assertTrue(siguiente.path("corte").path("soportes").isEmpty());
  var previo=leer(dac,PAA+"?version=1").path("corte");
  assertFalse(previo.path("vigente").asBoolean());assertEquals(1,previo.path("soportes").size());
  mvc.perform(adjuntar(oap,h,1,true,pdf("Intento sobre anterior"))).andExpect(status().isConflict());
  try(var libro=new XSSFWorkbook(new ByteArrayInputStream(archivo(dac,PAA+"/1/excel")))){
   assertTrue(libro.getSheetAt(0).getRow(0).getCell(0).getStringCellValue().contains("HISTÓRICO"));
  }
 }
 @Test void diferenciaDeUnPesoEnLFrenaLaConciliacion()throws Exception{
  inicial();var mal=List.of(distribucion("A",15519000,40),distribucion("B",0,41));
  var inf=guardar(mal);assertFalse(inf.path("conciliable").asBoolean());
  assertTrue(inf.path("alertas").toString().contains("-1 COP frente a L"));
  assertTrue(leer(oap,PAA).path("versiones").isEmpty());
 }
 @Test void vigenciaFuturaDeUnaLineaNoPagaOtraNiLaExclusion(){
  necesidad=27;
  var plan=List.of(distribucion("A",100,12),distribucion("B",200,14),distribucion("NO APLICA",90,10));
  var cupo=Cdp.calcularCupo("27",plan,List.of(),BigDecimal.valueOf(390),BigDecimal.valueOf(36));
  var exceso=Map.<String,Object>of("distribucion",List.of(Map.of("linea","A","rubro",RUBRO+"|20","valor",10,"futura",13,"uso","2.3.1","soporteVF","Acta")));
  assertThrows(IllegalArgumentException.class,()->Cdp.validarDistribucion(exceso,cupo,BigDecimal.valueOf(23),false));
 }
}
