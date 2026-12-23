package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Solo sobre una base de ensayo PostgreSQL 16. Las inserciones de la prueba se revierten. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfSystemProperty(named="ensayo.pg", matches="si")
class FlujoEstudioTest {
    private static final String RUTA = "/api/2027/estudios";
    private static final String AREA = "9898";
    private static final String DOCUMENTO = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String OBJETO = "Desarrollar un modelo de clasificación para el archivo electrónico.";
    private static final String OBLIGACIONES = "Definir criterios de clasificación.\nEntregar la matriz de clasificación.";
    private static final String AJUSTE = "Entregar la matriz de clasificación con una muestra de validación.";
    private static final String NOTA = "Precisar que se entregará la muestra de validación junto con la matriz.";


    // Doble local para probar el trayecto conectado del controlador. Las propiedades de prueba
    // prevalecen sobre cualquier proveedor, modelo o secreto del entorno.
    private static HttpServer doble;
    private static final AtomicInteger peticiones=new AtomicInteger();
    private static volatile String ultimoCuerpo;
    private static volatile boolean recibioCredencial;

    @DynamicPropertySource static void proveedorLocal(DynamicPropertyRegistry propiedades) throws Exception {
        var mapper=new ObjectMapper();
        doble=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        doble.createContext("/v1/chat/completions",peticion->{
            try(peticion){
                peticiones.incrementAndGet();
                ultimoCuerpo=new String(peticion.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);
                recibioCredencial=peticion.getRequestHeaders().getFirst("Authorization")!=null;
                var solicitud=mapper.readTree(ultimoCuerpo);
                var ficha=mapper.readTree(solicitud.at("/messages/1/content").asText());
                if(!"POST".equals(peticion.getRequestMethod()) || !"doble-local".equals(solicitud.path("model").asText())
                        ||!"json_object".equals(solicitud.at("/response_format/type").asText())
                        ||!"Matriz de clasificación".equals(ficha.path("entregables").asText())){
                    peticion.sendResponseHeaders(400,-1);return;
                }
                var propuesta=Map.of("objeto",OBJETO,"obligaciones",OBLIGACIONES,
                        "analisis","Se requiere diseñar criterios de clasificación en lugar del inventario físico.",
                        "alertas","Verificar los entregables con la dependencia.",
                        "diferenciaSustancial",!ficha.path("objetoAnterior").asText().isBlank());
                var bytes=mapper.writeValueAsBytes(Map.of("choices",List.of(Map.of("finish_reason","stop",
                        "message",Map.of("role","assistant","content",mapper.writeValueAsString(propuesta))))));
                peticion.getResponseHeaders().set("Content-Type","application/json");
                peticion.sendResponseHeaders(200,bytes.length);
                peticion.getResponseBody().write(bytes);
            }
        });
        doble.start();
        propiedades.add("GESTOR_IA_URL",()->"http://127.0.0.1:"+doble.getAddress().getPort()+"/v1/chat/completions");
        propiedades.add("GESTOR_IA_MODELO",()->"doble-local");
        propiedades.add("GESTOR_IA_CLAVE",()->"");
    }
    @AfterAll static void cerrarProveedor(){if(doble!=null)doble.stop(0);}

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    private record Cuenta(String usuario, MockHttpSession sesion, String csrf) {}

    private JsonNode recibir(RequestBuilder peticion) throws Exception {
        byte[] datos = mvc.perform(peticion).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return json.readTree(datos);
    }

    private Cuenta cuenta(String rol) throws Exception {
        String nombre = "ensayo." + UUID.randomUUID();
        db.update("""
                insert into cuenta(usuario,nombre,rol,area,hash,temporal,activa,marca)
                values (?,?,?,?,'sin acceso con contraseña',false,true,1)
                """,nombre,"Ficticio "+rol,rol,"ENLACE".equals(rol) ? AREA : null);
        var sesion = new MockHttpSession();
        var autenticado = UsernamePasswordAuthenticationToken.authenticated(
                nombre, null, List.of(new SimpleGrantedAuthority("ROLE_"+rol)));
        sesion.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(autenticado));
        sesion.setAttribute("marca",1L);
        String token = recibir(get("/api/csrf").session(sesion)).path("token").asText();
        assertFalse(token.isBlank());
        return new Cuenta(nombre,sesion,token);
    }

    private JsonNode enviar(Cuenta c, String ruta, Object datos) throws Exception {
        return recibir(post(RUTA+ruta).session(c.sesion()).header("X-CSRF-TOKEN",c.csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(datos)));
    }

    private byte[] descargar(Cuenta c, String ruta) throws Exception {
        var r = mvc.perform(get(RUTA+ruta).session(c.sesion())).andExpect(status().isOk()).andReturn().getResponse();
        assertTrue(Objects.requireNonNull(r.getContentType()).startsWith(DOCUMENTO));
        assertTrue(Objects.requireNonNull(r.getHeader("Content-Disposition")).contains("attachment"));
        return r.getContentAsByteArray();
    }

    private JsonNode adjuntar(Cuenta c, String ruta, int revision, byte[] contenido) throws Exception {
        var word = new MockMultipartFile("archivo","F-GC-003.docx",DOCUMENTO,contenido);
        return recibir(multipart(RUTA+ruta+"/archivo").file(word).param("revision",String.valueOf(revision))
                .session(c.sesion()).header("X-CSRF-TOKEN",c.csrf()));
    }

    private JsonNode decidir(Cuenta c, String ruta, JsonNode f, String accion, String nota) throws Exception {
        return enviar(c,ruta+"/accion",Map.of("revision",f.path("revision").asInt(),"accion",accion,"nota",nota));
    }

    @Test void elAreaPreparaWordYElEnlaceJuridicoObservaYRevisaLaCorreccion() throws Exception {
        db.update("insert into area(codigo,nombre,sigla,legado) values (?, 'Área ficticia','PRUEBA_EP','Ensayo de estudios')",AREA);
        var area = cuenta("ENLACE");
        var jefe = cuenta("JEFEOAJ");
        var abogado = cuenta("OAJ");
        var otro = cuenta("OAJ");
        Long necesidad = db.queryForObject("""
                insert into necesidad(area,vigencia,datos) values (?,2027,
                '{"objeto":"Clasificación del archivo electrónico","tipo":"PERSONAL","duracion":3,"perfil":"3A",
                  "base":2027,"actual":15519000,"futura":0,"total":15519000}'::jsonb) returning id
                """,Long.class,AREA);
        var reparto = enviar(jefe,"/asignar",Map.of("area",AREA,"usuario",abogado.usuario()));
        assertTrue(reparto.path("asignaciones").findValuesAsText("usuario").contains(abogado.usuario()));

        var ficha = new LinkedHashMap<String,Object>();
        ficha.put("necesidad",necesidad);
        ficha.put("contrato","ENSAYO-EP-2027");
        ficha.put("antecedente","EXISTE");
        ficha.put("referenciaAnterior","ENSAYO-EP-2026");
        ficha.put("objetoAnterior","Elaborar el inventario documental de expedientes en soporte físico.");
        ficha.put("obligacionesAnteriores","Enumerar las unidades documentales del archivo físico.");
        ficha.put("cambio","Pasar del inventario físico al diseño de criterios de clasificación de archivos electrónicos.");
        ficha.put("necesidadTexto","Definir criterios para organizar el archivo electrónico.");
        ficha.put("alcance","Documentos electrónicos del archivo de gestión.");
        ficha.put("entregables","Matriz de clasificación y muestra de validación.");
        ficha.put("perfil","3A");
        ficha.put("plazo","tres meses");
        ficha.put("valor","15516420");
        var inicial = enviar(area,"",ficha);
        assertEquals("BORRADOR",inicial.path("estado").asText());
        assertEquals(1,inicial.path("revision").asInt());
        long id = inicial.path("id").asLong();
        String ruta = "/"+id;
        mvc.perform(get(RUTA+ruta).session(abogado.sesion())).andExpect(status().isForbidden());

        var consulta = enviar(area,ruta+"/consulta",Map.of("revision",1));
        String sello = consulta.path("sello").asText();
        assertFalse(sello.isBlank());
        assertTrue(consulta.path("consulta").asText().contains(sello));
        // La prueba aporta una respuesta ficticia. El controlador debe marcar la procedencia como declarada.
        var respuesta = Map.of("sello",sello,"modelo","Modelo de prueba 1.0","objeto",OBJETO,
                "obligaciones",OBLIGACIONES,"analisis","El nuevo producto es la matriz para el archivo electrónico.",
                "alertas","Verificar el alcance frente al inventario físico.","diferenciaSustancial",true);
        var sinDeclarar=Map.of("revision",1,"respuesta",json.writeValueAsString(respuesta));
        mvc.perform(post(RUTA+ruta+"/respuesta").session(area.sesion()).header("X-CSRF-TOKEN",area.csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(sinDeclarar)))
                .andExpect(status().isBadRequest());
        var ia = enviar(area,ruta+"/respuesta",Map.of("revision",1,"declarada",true,"respuesta",json.writeValueAsString(respuesta)));
        assertTrue(ia.path("iaUsada").asBoolean());
        assertTrue(ia.path("iaDeclarada").asBoolean());
        assertEquals("Declarado · Modelo de prueba 1.0",ia.path("modelo").asText());
        assertEquals(OBJETO,ia.path("objeto").asText());
        assertFalse(ia.path("comparacion").path("igual").asBoolean());

        byte[] primerWord = descargar(area,ruta+"/word");
        assertEquals(OBLIGACIONES,FormatoEstudio.leer(primerWord).get("obligaciones"));
        var primero = adjuntar(area,ruta,ia.path("revision").asInt(),primerWord);
        assertTrue(primero.path("archivo").asBoolean());
        var enviado = decidir(area,ruta,primero,"ENVIAR","");
        assertEquals("EN_REVISION",enviado.path("estado").asText());
        mvc.perform(get(RUTA+ruta).session(otro.sesion())).andExpect(status().isForbidden());
        assertArrayEquals(primerWord,descargar(abogado,ruta+"/archivo"));
        var devuelto = decidir(abogado,ruta,enviado,"DEVOLVER",NOTA);
        assertEquals("DEVUELTO",devuelto.path("estado").asText());
        assertEquals(NOTA,devuelto.path("nota").asText());

        ficha.put("id",id);
        ficha.put("revision",devuelto.path("revision").asInt());
        ficha.put("objeto",OBJETO);
        ficha.put("obligaciones","Definir criterios de clasificación.\n"+AJUSTE);
        var edicion = enviar(area,"",ficha);
        assertFalse(edicion.path("archivo").asBoolean());
        assertEquals(OBLIGACIONES,edicion.path("obligacionesIA").asText());
        byte[] segundoWord = descargar(area,ruta+"/word");
        assertFalse(Arrays.equals(primerWord,segundoWord));
        var corregido = adjuntar(area,ruta,edicion.path("revision").asInt(),segundoWord);
        assertTrue(corregido.path("obligaciones").asText().contains(AJUSTE));
        var reenviado = decidir(area,ruta,corregido,"ENVIAR","Se precisó la entrega de la muestra.");
        assertEquals("EN_REVISION",reenviado.path("estado").asText());
        assertArrayEquals(segundoWord,descargar(abogado,ruta+"/archivo"));
        assertArrayEquals(primerWord,descargar(abogado,ruta+"/archivo?revision="+primero.path("revision").asInt()));
        var revisado = decidir(abogado,ruta,reenviado,"REVISAR","Verificada la diferencia de alcance y la entrega de la muestra.");
        assertEquals("REVISADO",revisado.path("estado").asText());
        assertEquals(abogado.usuario(),revisado.path("autor").asText());
        assertEquals(List.of("REVISAR","ENVIAR","CARGAR_WORD","EDITAR","DEVOLVER","ENVIAR","CARGAR_WORD",
                        "IA_DECLARADA","CREAR"), revisado.path("historial").findValuesAsText("accion"));
        assertEquals("BORRADOR",db.queryForObject("select estado from necesidad where id=?",String.class,necesidad));
    }

    private void rechazado(Cuenta c,String ruta,Map<String,?> datos,String mensaje)throws Exception{
        var r=mvc.perform(post(RUTA+ruta).session(c.sesion()).header("X-CSRF-TOKEN",c.csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(datos)))
                .andExpect(status().isBadRequest()).andReturn().getResponse();
        var aviso=json.readTree(r.getContentAsByteArray()).path("mensaje").asText();
        assertTrue(aviso.contains(mensaje),aviso);
    }
    private Map<String,Object> crearEscenario(Cuenta abogado) throws Exception{
        enviar(cuenta("JEFEOAJ"),"/asignar",Map.of("area",AREA,"usuario",abogado.usuario()));
        long n=db.queryForObject("""
                insert into necesidad(area,vigencia,datos) values (?,2027,
                '{"objeto":"Clasificación documental","tipo":"PERSONAL","duracion":3,"perfil":"3A","base":2027}'::jsonb)
                returning id
                """,Long.class,AREA);
        var f=new LinkedHashMap<String,Object>();
        f.put("necesidad",n);f.put("contrato","ENSAYO-CONECTADO-27");f.put("antecedente","EXISTE");
        f.put("referenciaAnterior","ANTERIOR-26");f.put("objetoAnterior","Inventariar el archivo físico de gestión en 2026.");
        f.put("cambio","La nueva entrega establece categorías para documentos electrónicos.");
        f.put("necesidadTexto","Definir los criterios de clasificación.");f.put("alcance","Archivo digital.");
        f.put("entregables","Matriz de clasificación");f.put("supervision","DATO-INTERNO-DE-PRUEBA");
        f.put("objeto",OBJETO);f.put("obligaciones",OBLIGACIONES);
        return f;
    }
    private byte[] wordEditado(String objeto,String obligaciones){
        return FormatoEstudio.generar(Map.of("contrato","ENSAYO-CONECTADO-27","vigencia",2027,
                "objeto",objeto,"obligaciones",obligaciones));
    }

    @Test void recorridoConectadoRevalidaElWordYDocumentaLosCambios() throws Exception {
        db.update("insert into area(codigo,nombre,sigla,legado) values (?, 'Área ficticia','PRUEBA_EP','Ensayo de estudios')",AREA);
        var area=cuenta("ENLACE");var abogado=cuenta("OAJ");
        var f=crearEscenario(abogado);
        f.put("iaUsada",true);f.put("modelo","No procede de un proveedor");f.put("objetoIA",OBJETO);
        var nueva=enviar(area,"",f);
        assertFalse(nueva.path("iaUsada").asBoolean());
        assertFalse(nueva.has("modelo"));
        String ruta="/"+nueva.path("id").asLong();
        mvc.perform(get(RUTA+ruta+"/word").session(area.sesion())).andExpect(status().isBadRequest());
        rechazado(area,ruta+"/respuesta",Map.of("revision",1,"declarada",true,"respuesta","{}"),"Prepare primero");
        var externo=adjuntar(area,ruta,1,wordEditado(OBJETO,OBLIGACIONES));
        rechazado(area,ruta+"/accion",Map.of("revision",externo.path("revision"),"accion","ENVIAR"),"con IA");

        int antes=peticiones.get();
        var propuesta=enviar(area,ruta+"/ia",Map.of("revision",externo.path("revision")));
        assertEquals(antes+1,peticiones.get());
        assertFalse(recibioCredencial);
        assertFalse(ultimoCuerpo.contains("DATO-INTERNO-DE-PRUEBA")||ultimoCuerpo.contains("ENSAYO-CONECTADO-27"));
        var cuerpo=json.readTree(json.readTree(ultimoCuerpo).at("/messages/1/content").asText());
        assertEquals(f.get("objetoAnterior"),cuerpo.path("objetoAnterior").asText());
        assertEquals("doble-local",propuesta.path("modelo").asText());
        assertTrue(propuesta.path("iaUsada").asBoolean());
        assertFalse(propuesta.path("iaDeclarada").asBoolean());
        assertFalse(propuesta.path("archivo").asBoolean());
        assertEquals(OBJETO,FormatoEstudio.leer(descargar(area,ruta+"/word")).get("objeto"));

        var repetido=adjuntar(area,ruta,propuesta.path("revision").asInt(),
                wordEditado("Inventariar el archivo físico de gestión en 2027.",OBLIGACIONES));
        assertTrue(repetido.at("/comparacion/igual").asBoolean());
        rechazado(area,ruta+"/accion",Map.of("revision",repetido.path("revision"),"accion","ENVIAR",
                "nota","Intento de justificar un cambio de año."),"Se repite el objeto");
        var modificado=OBJETO.replace("archivo electrónico","archivo electrónico de gestión");
        var adjunto=wordEditado(modificado,OBLIGACIONES);
        var diferente=adjuntar(area,ruta,repetido.path("revision").asInt(),adjunto);
        assertEquals(OBJETO,diferente.path("objetoIA").asText());
        assertEquals(modificado,diferente.path("objeto").asText());
        assertTrue(diferente.path("objetoEditado").asBoolean());
        assertTrue(diferente.path("requiereNotaArea").asBoolean());
        assertTrue(diferente.path("requiereNotaJuridica").asBoolean());
        assertFalse(diferente.path("avisosRevision").isEmpty());
        rechazado(area,ruta+"/accion",Map.of("revision",diferente.path("revision"),"accion","ENVIAR"),"Explique");
        var enviado=decidir(area,ruta,diferente,"ENVIAR","El objeto precisa el archivo de gestión.");
        assertArrayEquals(adjunto,descargar(abogado,ruta+"/archivo"));
        rechazado(abogado,ruta+"/accion",Map.of("revision",enviado.path("revision"),"accion","REVISAR"),"Documente");
        var visto=decidir(abogado,ruta,enviado,"REVISAR","Se verificó la clasificación frente al inventario físico anterior.");
        assertEquals("REVISADO",visto.path("estado").asText());
        assertEquals(antes+1,peticiones.get());
    }

    @Test void declararNuevoNoOmiteElCotejoDelAreaYElCambioDeAlcanceExigeNuevaPropuesta() throws Exception {
        db.update("insert into area(codigo,nombre,sigla,legado) values (?, 'Área ficticia','PRUEBA_EP','Ensayo de estudios')",AREA);
        var area=cuenta("ENLACE");var abogado=cuenta("OAJ");
        var f=crearEscenario(abogado);
        long n=db.queryForObject("insert into necesidad(area,vigencia,datos) values (?,2026,'{}'::jsonb) returning id",Long.class,AREA);
        long e=db.queryForObject("insert into estudio(necesidad,contrato,vigencia,area) values (?,'COINCIDENTE-26',2026,?) returning id",
                Long.class,n,AREA);
        db.update("""
            insert into estudio_version(estudio,revision,estado,datos,base,accion,autor,nota)
            select ?,1,'REVISADO',?::jsonb,base_estudio(datos),'REVISAR',?,'Ensayo' from necesidad where id=?
            """,e,json.writeValueAsString(Map.of("objeto",OBJETO)),abogado.usuario(),n);
        f.put("antecedente","NUEVO");f.put("soporteNuevo","Verificación preliminar de los contratos del área.");
        var nueva=enviar(area,"",f);
        String ruta="/"+nueva.path("id").asLong();
        var propuesta=enviar(area,ruta+"/ia",Map.of("revision",1));
        assertTrue(propuesta.path("avisosRevision").toString().contains("COINCIDENTE-26"));
        assertTrue(propuesta.path("requiereNotaJuridica").asBoolean());
        assertTrue(propuesta.path("requiereNotaArea").asBoolean());
        f.put("id",nueva.path("id").asLong());f.put("revision",propuesta.path("revision").asInt());
        f.put("alcance","Nuevo alcance centrado en imágenes de archivo.");
        var guardada=enviar(area,"",f);
        assertFalse(guardada.path("iaUsada").asBoolean());
        assertFalse(guardada.has("objetoIA"));
        mvc.perform(get(RUTA+ruta+"/word").session(area.sesion())).andExpect(status().isBadRequest());
    }
}
