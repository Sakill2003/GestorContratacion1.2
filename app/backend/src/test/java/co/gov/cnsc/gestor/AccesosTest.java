package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@SpringBootTest @AutoConfigureMockMvc @Transactional
@EnabledIfSystemProperty(named="ensayo.pg",matches="si")
class AccesosTest extends EnsayoCps {
    static final String URL="/api/cuentas/recuperar";
    private Map<String,String> cambio(Cuenta c) {
        return Map.of("usuario",c.usuario(),"clave",UUID.randomUUID().toString(),"referencia","DTIC-999","marca","1");
    }

    @Test void recuperarConControlDeVersionYRevocacion() throws Exception {
        var admin=cuenta("ADMIN");var oaj=cuenta("OAJ");
        var d=cambio(oaj);
        mvc.perform(postJson(oaj,URL,d)).andExpect(status().isForbidden());
        mvc.perform(postJson(admin,URL,cambio(admin))).andExpect(status().isBadRequest());
        mvc.perform(postJson(admin,URL,d)).andExpect(status().isOk());
        mvc.perform(postJson(admin,URL,d)).andExpect(status().isConflict());
        mvc.perform(get("/api/yo").session(oaj.sesion())).andExpect(status().isForbidden());
        var provisional=sesion("OAJ",oaj.usuario(),2);
        assertTrue(recibir(get("/api/yo").session(provisional.sesion())).path("temporal").asBoolean());
        mvc.perform(get("/api/2027/contexto").session(provisional.sesion())).andExpect(status().isForbidden());
        var ref=db.queryForObject("select referencia from bitacora where usuario=? and accion='RESTABLECER_CLAVE'",String.class,admin.usuario());
        assertEquals(oaj.usuario()+" · DTIC-999",ref);
        mvc.perform(postJson(provisional,"/api/clave",Map.of("anterior",d.get("clave"),"nueva",UUID.randomUUID().toString()))).andExpect(status().isOk());
        assertFalse(recibir(get("/api/yo").session(sesion("OAJ",oaj.usuario(),3).sesion())).path("temporal").asBoolean());
    }
    @Test void noDesplazaAlEnlaceActual() throws Exception {
        preparar(2027);
        var admin=cuenta("ADMIN");
        mvc.perform(postJson(admin,"/api/baja",Map.of("usuario",area.usuario()))).andExpect(status().isOk());
        mvc.perform(get("/api/yo").session(area.sesion())).andExpect(status().isForbidden());
        var otro=cuenta("ENLACE");
        var d=new HashMap<>(cambio(area));d.put("marca","2");
        mvc.perform(postJson(admin,URL,d)).andExpect(status().isConflict());
    }
    @Test void vigenciaYRecuperacionSoloParaCandidaturaActiva() throws Exception {
        preparar(2027);
        var admin=cuenta("ADMIN");var titular=cuenta("CANDIDATO");var otro=cuenta("CANDIDATO");
        db.update("insert into candidatura(estudio,usuario,documento,asigno) values (?,?,?,?)",id,titular.usuario(),"00000001",area.usuario());
        assertEquals(2027,recibir(get("/api/vigencia-candidato").session(titular.sesion())).path("vigencia").asInt());
        assertTrue(recibir(get("/api/vigencia-candidato").session(otro.sesion())).isEmpty());
        mvc.perform(get("/api/vigencia-candidato").session(area.sesion())).andExpect(status().isForbidden());
        db.update("update candidatura set activa=false where usuario=?",titular.usuario());
        mvc.perform(postJson(admin,URL,cambio(titular))).andExpect(status().isBadRequest());
    }
}
