package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.core.task.support.TaskExecutorAdapter;
import java.util.zip.ZipInputStream;
import java.io.ByteArrayInputStream;
import java.util.*;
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
@Import(FlujoCdpTest.EjecutorZip.class)
@Transactional
@EnabledIfSystemProperty(named="ensayo.pg", matches="si")
class FlujoCdpTest extends EnsayoCps {
    private static final int Y=2098;
    private static final String BASE="/api/"+Y;
    private static final String RUTA=BASE+"/cdp";
    @Autowired Cdp cdp;
    @Autowired Presupuesto presupuesto;
    private Cuenta dac,oap;
    private PreviosEnsayo previos;
    private String ruta;

    private JsonNode decidir(Cuenta c,String accion,JsonNode f) throws Exception {
        return recibir(postJson(c,ruta+"/accion",Map.of("accion",accion,
                "nota","Constancia ficticia de revisión y coordinación","revision",f.path("revision").asInt())));
    }
    private RequestBuilder subir(String tipo,JsonNode f,byte[] bytes,boolean firmado){
        return multipart(ruta+"/archivo").file(new MockMultipartFile("archivo","prueba.pdf","application/pdf",bytes))
                .param("tipo",tipo).param("revision",f.path("revision").asText())
                .param("numeroCdp","CDP-ENSAYO-01").param("fechaCdp",Y+"-01-08")
                .param("firmado",""+firmado).session(dac.sesion()).header("X-CSRF-TOKEN",dac.csrf());
    }
    private ObjectNode diligenciar(long estudio) throws Exception {
        var f=(ObjectNode)leer(area,RUTA+"/"+estudio);
        f.put("fecha",Y+"-01-07").put("solicitante","Jefatura de ensayo").put("cargo","Jefatura")
            .put("anexos","Estudio y soportes del ejercicio").put("profesional","Profesional de prueba")
            .put("responsableDac","Director de prueba").put("ordenador","Ordenador de prueba");
        ((ObjectNode)f.path("distribucion").get(0)).put("uso","2.3.4");
        return f;
    }
    private Map<String,Object> acto(String tipo) throws Exception {
        var archivo=pdf(tipo);
        String hash=Planeacion.sha(archivo);
        presupuesto.archivar(Y,tipo,hash,archivo,dac.usuario());
        var partidas=new ArrayList<Map<String,Object>>();
        for(var clase:List.of("INGRESO","GASTO")){
            String cod=clase.equals("GASTO")?RUBRO:"I-01";
            partidas.add(Map.of("codigo",cod,"clase",clase,"recurso","20","nombre","Prueba "+clase,
                    "valor",15519000,"padre",cod+"|20","pagina","1"));
        }
        return Map.of("tipo",tipo,"sha256",hash,"numero","ENSAYO-"+tipo,"fecha",Y+"-01-01",
                "partidas",partidas,"verificado",true);
    }

    private String conciliar(String linea) throws Exception {
        preparar(Y);
        dac=cuenta("DAC");oap=cuenta("OAP");
        ruta=RUTA+"/"+id;
        var inicial=leer(dac,RUTA);
        assertFalse(inicial.path("habilitado").asBoolean());
        assertTrue(inicial.path("filas").isEmpty());assertFalse(inicial.path("alertas").isEmpty());
        mvc.perform(get(ruta).session(dac.sesion())).andExpect(status().isBadRequest());

        db.update("insert into cierre_area(vigencia,area,ultima,usuario,constancia) select ?,codigo,0,?,'Prueba' from area",
                Y,area.usuario());
        var exp=Presupuesto.vacio(Y);
        var actos=new ArrayList<Map<String,Object>>();
        for(String t:Cuadre.TIPOS)actos.add(acto(t));
        exp.put("actos",actos);exp.put("motivo","Ensayo sintético de las cuatro fuentes");
        exp.put("distribucion",List.of(Map.of("id",necesidad,"revision",1,"linea",linea,"rubro",RUBRO+"|20",
                "valor",15519000,"justificacion","NO APLICA".equals(linea)?"Exclusión justificada del ejercicio":"")));
        var presupuesto=recibir(postJson(oap,BASE+"/presupuesto",exp));
        var huella=presupuesto.path("informe").path("huella").asText();
        var aval=Map.of("huella",huella,"soporte","Ejercicio ficticio");
        recibir(postJson(oap,BASE+"/conformidad",aval));
        assertFalse(leer(dac,RUTA).path("habilitado").asBoolean());
        recibir(postJson(dac,BASE+"/conformidad",aval));
        previos=new PreviosEnsayo(Y,id);
        recibir(previos.salario(cuenta("ADMIN"),0,1700000));
        previos.ordinario();
        return huella;
    }

    private void aprobarPaa() throws Exception {
        // Vigencia futura sintética. PlanAnualTest comprueba el alta por HTTP con una fecha real admisible.
        byte[] aprobacion=pdf("Acta institucional de aprobación para el ejercicio");
        db.update("""
            insert into paa_aprobacion(vigencia,version,registro,referencia,fecha,usuario,rol,motivo,archivo,sha)
            values(?,1,1,'ACTA ENSAYO',make_date(?,1,3),?,'OAP','Cotejo de las líneas del ejercicio',?,?)
            """,Y,Y,oap.usuario(),aprobacion,Planeacion.sha(aprobacion));
    }

    private void comprobarBloqueo(RequestBuilder solicitud,String esperado)throws Exception {
        var respuesta=mvc.perform(solicitud).andExpect(status().isBadRequest()).andReturn().getResponse();
        assertEquals(esperado,json.readTree(respuesta.getContentAsByteArray()).path("mensaje").asText());
    }

    @Test void sinAprobacionDelPaaNoHabilitaBandejaNiDetalleAunqueTodoLoDemasEsteListo() throws Exception {
        conciliar("PAA-01");
        var ficha=previos.ficha();
        assertEquals("VALIDADO",ficha.path("decision").asText());
        assertTrue(ficha.at("/paa/incluido").asBoolean());
        assertFalse(ficha.at("/paa/aprobado").asBoolean(true));
        assertFalse(ficha.path("listo").asBoolean(true));
        assertEquals(1,ficha.path("pendientes").size());
        var bandeja=leer(area,RUTA);
        assertFalse(bandeja.path("habilitado").asBoolean(true));
        assertTrue(bandeja.path("filas").isEmpty());
        assertEquals(1,bandeja.path("alertas").size());
        String alerta=bandeja.at("/alertas/0").asText();
        assertTrue(alerta.contains("aprobación")&&alerta.contains("PAA"));
        comprobarBloqueo(get(ruta).session(area.sesion()),alerta);
        comprobarBloqueo(postJson(area,ruta,Map.of("revision",0)),alerta);
    }

    @Test void paaAprobadoConLineaNoAplicaNoAutorizaLaSolicitudDelContrato() throws Exception {
        conciliar("NO APLICA");
        aprobarPaa();
        var ficha=previos.ficha();
        assertEquals("VALIDADO",ficha.path("decision").asText());
        assertTrue(ficha.at("/paa/aprobado").asBoolean());
        assertFalse(ficha.at("/paa/incluido").asBoolean(true));
        assertTrue(ficha.at("/paa/lineas").isEmpty());
        assertFalse(ficha.path("listo").asBoolean(true));
        assertEquals(1,ficha.path("pendientes").size());
        String alerta=ficha.at("/pendientes/0").asText();
        assertTrue(alerta.contains("línea financiada"));
        var bandeja=leer(area,RUTA);
        var detalle=leer(area,ruta);
        assertTrue(detalle.path("distribucion").isEmpty());
        for(var fila:List.of(bandeja.at("/filas/0"),detalle)){
            assertEquals(id,fila.path("id").asLong());
            assertEquals(ficha.path("pendientes"),fila.path("controlesPendientes"));
            assertFalse(fila.path("puedeEditar").asBoolean(true));
            assertFalse(fila.path("puedeDescargar").asBoolean(true));
            assertTrue(fila.path("acciones").isEmpty());
        }
        comprobarBloqueo(postJson(area,ruta,detalle),alerta);
        assertEquals(0,db.queryForObject("select count(*) from cdp_version where estudio=?",Integer.class,id));
    }

    private String expedir() throws Exception {
        var huella=conciliar("PAA-01");
        aprobarPaa();
        assertTrue(previos.ficha().path("listo").asBoolean(),()->"Faltan controles del ejercicio");
        assertTrue(leer(dac,RUTA).path("habilitado").asBoolean());
        assertTrue(leer(oap,RUTA).path("filas").isEmpty());
        var datos=diligenciar(id);
        assertEquals(15519000,datos.path("distribucion").get(0).path("disponible").asInt());
        var borrador=recibir(postJson(area,ruta,datos));
        assertEquals("BORRADOR",borrador.path("estado").asText());
        assertTrue(archivo(dac,ruta+"/xlsx").length>5000);
        var revision=decidir(area,"ENVIAR",borrador);
        var segundo=estudio(Y,"ENSAYO-02",2581);
        var otros=new PreviosEnsayo(Y,segundo);
        assertFalse(otros.ficha().path("listo").asBoolean());
        otros.ordinario();
        var exceso=diligenciar(segundo);
        var partida=(ObjectNode)exceso.path("distribucion").get(0);
        assertEquals(2580,partida.path("disponible").asInt());
        partida.put("valor",2581);
        mvc.perform(postJson(area,RUTA+"/"+segundo,exceso)).andExpect(status().isBadRequest());
        var control=decidir(abogado,"REVISAR",revision);
        mvc.perform(get(ruta).session(oap.sesion())).andExpect(status().isForbidden());
        var firma=decidir(dac,"AVALAR",control);
        assertEquals("PARA_FIRMA",firma.path("estado").asText());
        var solicitud=pdf("Solicitud");
        mvc.perform(subir("SOLICITUD",firma,solicitud,false)).andExpect(status().isBadRequest());
        var radicada=recibir(subir("SOLICITUD",firma,solicitud,true));
        assertEquals("RADICADA",radicada.path("estado").asText());
        assertFalse(cdp.vigente(id,Y,huella));
        mvc.perform(subir("CDP",radicada,solicitud,true)).andExpect(status().isBadRequest());
        var soporte=pdf("Certificado");
        var expedida=recibir(subir("CDP",radicada,soporte,true));
        assertEquals("EXPEDIDA",expedida.path("estado").asText());
        assertEquals("CDP-ENSAYO-01",expedida.path("numeroCdp").asText());
        assertTrue(cdp.vigente(id,Y,huella));
        assertFalse(cdp.vigente(id,Y,"huella anterior"));
        assertArrayEquals(solicitud,archivo(abogado,ruta+"/archivo/SOLICITUD"));
        assertArrayEquals(soporte,archivo(abogado,ruta+"/archivo/CDP"));
        assertArrayEquals(soporte,archivo(abogado,BASE+"/soportes/"+id+"/archivo/07"));
        return huella;
    }

    @Test void sustituirMercadoSuspendeElCdpHastaNuevoCotejo()throws Exception{
        var huella=expedir();
        previos.adjuntar("PRE_MERCADO");
        assertFalse(previos.ficha().path("listo").asBoolean());
        assertFalse(cdp.vigente(id,Y,huella));
        var entrega=leer(abogado,previos.ruta+"/carpeta");
        assertFalse(entrega.path("lista").asBoolean());
        previos.validar();
        assertTrue(cdp.vigente(id,Y,huella));
    }

    @Test void exigeActosYAmbosAvalesReservaPorContratoYConservaDosSoportes() throws Exception {
        var huella=expedir();
        db.update("update necesidad set datos=jsonb_set(datos,'{objeto}','\"Objeto actualizado\"') where id=?",necesidad);
        assertFalse(cdp.vigente(id,Y,huella));
    }

    // El generador lee los PDF desde JDBC durante la respuesta. En esta prueba MVC usa el hilo
    // transaccional. Así puede leer archivos de ensayo aún sin confirmar y revertir todas las filas.
    @TestConfiguration(proxyBeanMethods=false)
    static class EjecutorZip implements WebMvcConfigurer {
        @Override public void configureAsyncSupport(AsyncSupportConfigurer c){
            c.setTaskExecutor(new TaskExecutorAdapter(Runnable::run));
        }
    }
    private RequestBuilder zip(Cuenta c,String carpeta,String sello){
        return get(carpeta+"/zip").session(c.sesion()).param("sello",sello);
    }
    private void cotejarZip(String carpeta,String sello,String huella,Map<String,byte[]> esperados) throws Exception {
        var primera=mvc.perform(zip(abogado,carpeta,sello))
                .andExpect(request().asyncStarted())
                .andReturn();
        var respuesta=mvc.perform(asyncDispatch(primera)).andExpect(status().isOk()).andReturn().getResponse();
        assertTrue(Objects.requireNonNull(respuesta.getContentType()).startsWith("application/zip"));
        assertTrue(Objects.requireNonNull(respuesta.getHeader("Content-Disposition")).contains("Carpeta-CPS-"+Y+"-"+id+".zip"));
        var piezas=new LinkedHashMap<String,byte[]>();
        var raiz="CPS-"+Y+"-"+id+"/";
        try(var archivo=new ZipInputStream(new ByteArrayInputStream(respuesta.getContentAsByteArray()))){
            for(var e=archivo.getNextEntry();e!=null;e=archivo.getNextEntry()){
                assertTrue(e.getName().startsWith(raiz));
                var nombre=e.getName().substring(raiz.length());
                assertFalse(nombre.contains("/")||nombre.contains("\\")||nombre.contains(".."));
                assertNull(piezas.put(nombre,archivo.readAllBytes()));
            }
        }
        assertEquals(esperados.size()+2,piezas.size());
        assertNotNull(piezas.remove("00-LEAME.txt"));
        var indice=json.readTree(piezas.remove("00-INDICE-INTERNO.json"));
        assertEquals(huella,indice.path("presupuesto").asText());
        assertEquals(sello,indice.path("sello").asText());
        assertEquals("ENSAYO-01",indice.path("contrato").asText());
        assertEquals(Y,indice.path("vigencia").asInt());
        var incluidos=new HashSet<String>();
        for(var i:indice.path("documentos")){
            String codigo=i.path("codigo").asText();
            if(!esperados.containsKey(codigo)){
                assertFalse(i.has("archivo"));continue;
            }
            assertTrue(incluidos.add(codigo));
            assertEquals("VALIDADO",i.path("estado").asText());
            if(Set.of("13","14").contains(codigo))assertTrue(i.path("firmaVerificada").asBoolean());
            var nombre=i.path("archivo").asText();
            assertTrue(nombre.startsWith(codigo+"-")&&nombre.endsWith(".pdf"));
            byte[] bytes=piezas.remove(nombre);
            assertArrayEquals(esperados.get(codigo),bytes,codigo);
            assertEquals(Planeacion.sha(bytes),i.path("sha256").asText());
        }
        assertEquals(esperados.keySet(),incluidos);
        assertTrue(piezas.isEmpty());
    }

    @Test void juridicaRecibeSoloUnaCarpetaValidadaConLosSoportesVigentes() throws Exception {
        var huella=expedir();
        var carpeta=BASE+"/soportes/"+id+"/carpeta";
        var sinPersona=leer(abogado,carpeta);
        assertFalse(sinPersona.path("lista").asBoolean());
        mvc.perform(zip(abogado,carpeta,sinPersona.path("sello").asText())).andExpect(status().isBadRequest());
        var ejercicio=new CarpetaEnsayo(Y);
        ejercicio.completar();
        var pendiente=leer(abogado,carpeta);
        assertFalse(pendiente.path("lista").asBoolean());
        assertEquals(1,pendiente.path("pendientes").size(),()->pendiente.path("pendientes").toString());
        assertTrue(pendiente.path("pendientes").get(0).asText().startsWith("14"));
        var previo=pendiente.path("sello").asText();
        mvc.perform(zip(abogado,carpeta,previo)).andExpect(status().isBadRequest());
        mvc.perform(postJson(abogado,carpeta+"/secop",Map.of("sello",previo,"proceso","ENSAYO")))
                .andExpect(status().isBadRequest());
        ejercicio.controlar(abogado,"14","VALIDADO");
        var lista=leer(abogado,carpeta);
        assertTrue(lista.path("lista").asBoolean(),()->lista.path("pendientes").toString());
        assertEquals(18+previos.anexos.size(),lista.path("cantidad").asInt());
        assertEquals(4,lista.path("noAplican").asInt());
        assertEquals(1,lista.path("revisionEstudio").asInt());
        var excluidos=new HashSet<String>();
        for(var d:lista.path("documentos"))if("NO_APLICA".equals(d.path("estado").asText())){
            excluidos.add(d.path("codigo").asText());
            assertFalse(d.path("nota").asText().isBlank());
            assertFalse(d.has("archivo"));
        }
        assertEquals(Set.of("01","02","03","OAJ_PROFESIONAL"),excluidos);
        String sello=lista.path("sello").asText();
        assertNotEquals(previo,sello);
        mvc.perform(zip(abogado,carpeta,previo)).andExpect(status().isConflict());
        for(var ajeno:List.of(area,dac,ejercicio.candidato,cuenta("OAJ"))){
            mvc.perform(get(carpeta).session(ajeno.sesion())).andExpect(status().isForbidden());
            mvc.perform(zip(ajeno,carpeta,sello)).andExpect(status().isForbidden());
        }
        ejercicio.originales.putAll(previos.anexos);
        cotejarZip(carpeta,sello,huella,ejercicio.originales);
        var registro=Map.of("sello",sello,"proceso","ENSAYO-SECOP-01","url","https://community.secop.gov.co/ensayo");
        mvc.perform(postJson(cuenta("JEFEOAJ"),carpeta+"/secop",registro)).andExpect(status().isForbidden());
        mvc.perform(postJson(abogado,carpeta+"/secop",Map.of("sello",sello,
                "proceso","ENSAYO-SECOP-01","url","https://ejemplo.invalid/ensayo"))).andExpect(status().isBadRequest());
        var registrado=recibir(postJson(abogado,carpeta+"/secop",registro));
        assertTrue(registrado.path("actual").asBoolean());
        assertEquals("ENSAYO-SECOP-01",registrado.path("proceso").asText());
        var repetido=recibir(postJson(abogado,carpeta+"/secop",registro));
        assertTrue(repetido.path("duplicado").asBoolean());
        assertEquals(registrado.path("registro"),repetido.path("registro"));
        assertEquals(2,repetido.path("historial").size());
        assertEquals("DESCARGA",repetido.at("/historial/1/accion").asText());
        var indice=carpeta+"/historial/"+repetido.at("/historial/1/id").asText();
        var jefe=cuenta("JEFEOAJ");
        var instantanea=leer(jefe,indice);
        assertEquals(lista.path("documentos"),instantanea.path("documentos"));
        assertEquals(sello,instantanea.path("sello").asText());
        mvc.perform(get(indice).session(ejercicio.candidato.sesion())).andExpect(status().isForbidden());
        mvc.perform(get(indice).session(cuenta("OAJ").sesion())).andExpect(status().isForbidden());
        mvc.perform(get(carpeta+"/historial/0").session(abogado.sesion())).andExpect(status().isForbidden());
        assertEquals(List.of("DESCARGA","SECOP"),db.queryForList(
                "select accion from entrega_juridica where estudio=? and sello=? order by id",String.class,id,sello));
        var ajuste=new HashMap<>(registro);
        ajuste.put("registroAnterior",registrado.path("registro").asText());
        ajuste.put("proceso","ENSAYO-SECOP-02");
        ajuste.put("motivo","Corrección de transcripción del número");
        var corregido=recibir(postJson(abogado,carpeta+"/secop",ajuste));
        assertEquals(sello,corregido.path("sello").asText());
        assertEquals(ajuste.get("motivo"),corregido.at("/historial/0/motivo").asText());
        assertEquals(3,corregido.path("historial").size());
        assertTrue(recibir(postJson(abogado,carpeta+"/secop",ajuste)).path("duplicado").asBoolean());
        var volver=new HashMap<>(registro);
        volver.put("registroAnterior",registrado.path("registro").asText());
        mvc.perform(postJson(abogado,carpeta+"/secop",volver)).andExpect(status().isConflict());
        volver.put("registroAnterior",corregido.path("registro").asText());
        volver.put("motivo","Se confirmó la primera referencia");
        var restaurado=recibir(postJson(abogado,carpeta+"/secop",volver));
        assertEquals(4,restaurado.path("historial").size());
        assertEquals("ENSAYO-SECOP-01",restaurado.path("proceso").asText());
        ejercicio.cargar(ejercicio.candidato,"13");
        var nueva=leer(abogado,carpeta);
        assertFalse(nueva.path("lista").asBoolean());
        assertFalse(nueva.path("actual").asBoolean());
        assertNotEquals(sello,nueva.path("sello").asText());
        mvc.perform(zip(abogado,carpeta,sello)).andExpect(status().isConflict());
        mvc.perform(postJson(abogado,carpeta+"/secop",registro)).andExpect(status().isConflict());
        assertEquals(instantanea,leer(abogado,indice));
        ejercicio.controlar(abogado,"13","VALIDADO");
        var vigente=leer(abogado,carpeta);
        assertTrue(vigente.path("lista").asBoolean());
        assertFalse(vigente.path("actual").asBoolean());
        volver.put("sello",vigente.path("sello").asText());
        volver.put("registroAnterior",vigente.path("registro").asText());
        var actualizado=recibir(postJson(abogado,carpeta+"/secop",volver));
        assertTrue(actualizado.path("actual").asBoolean());
        assertEquals(5,actualizado.path("historial").size());
        // Reasignar el expediente cambia los permisos, no la identidad de la documentación.
        var suplente=cuenta("OAJ");
        db.update("insert into reparto_juridico(vigencia,area,revisor,jefe) values(?,?,?,?)",
                Y,dependencia,suplente.usuario(),jefe.usuario());
        mvc.perform(get(indice).session(abogado.sesion())).andExpect(status().isForbidden());
        var reasignado=leer(suplente,carpeta);
        assertEquals(actualizado.path("sello"),reasignado.path("sello"));
        assertTrue(reasignado.path("actual").asBoolean());
        assertEquals(instantanea,leer(suplente,indice));
    }
}
