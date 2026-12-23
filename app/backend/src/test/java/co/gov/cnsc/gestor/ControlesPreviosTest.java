package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfSystemProperty(named="ensayo.pg",matches="si")
class ControlesPreviosTest extends EnsayoCps {
    private static final int Y=2096;
    private final String JUSTIFICAR="El expediente del ensayo fundamenta la excepción por falta de comparables.";
    private PreviosEnsayo c;
    private Cuenta admin;
    @BeforeEach void base()throws Exception{
        preparar(Y);
        admin=cuenta("ADMIN");c=new PreviosEnsayo(Y,id);
    }
    @Test void salaPorObjetoOCuantiaSinRedondear(){
        var salario=BigDecimal.valueOf(1700001);
        var tope=BigDecimal.valueOf(2550001500L);
        assertFalse(ControlesPrevios.requiereSala(tope,salario,"ORDINARIO"));
        assertFalse(ControlesPrevios.requiereSala(tope.subtract(BigDecimal.ONE),salario,"ORDINARIO"));
        assertTrue(ControlesPrevios.requiereSala(tope.add(BigDecimal.ONE),salario,"ORDINARIO"));
        for(String tipo:List.of("SELECCION","INTERADMINISTRATIVO","PERFIL_DIFERENTE","OTRO"))
            assertTrue(ControlesPrevios.requiereSala(BigDecimal.ONE,salario,tipo),tipo);
    }

    @Test void salarioAnualAdministradoConRevision()throws Exception{
        mvc.perform(c.salario(area,0,100)).andExpect(status().isForbidden());
        mvc.perform(c.salario(admin,0,0)).andExpect(status().isBadRequest());
        recibir(c.salario(admin,0,1700001));
        mvc.perform(c.salario(admin,0,100)).andExpect(status().isConflict());
        assertEquals(2550001500L,c.ficha().at("/sala/tope").asLong());
        c.ordinario();
        assertEquals("VALIDADO",c.ficha().path("decision").asText());
        recibir(c.salario(admin,1,10000));
        assertTrue(c.ficha().at("/sala/requiere").asBoolean());
        assertNotEquals("VALIDADO",c.ficha().path("decision").asText());
        mvc.perform(c.revisar(abogado,"VALIDADO","")).andExpect(status().isBadRequest());
    }

    @Test void excepcionMotivadaNoSustituyeMercado()throws Exception{
        recibir(c.salario(admin,0,1700001));
        for(String metodo:List.of("EXCEPCION","HISTORICOS"))
            mvc.perform(c.declarar(area,metodo," ","ORDINARIO","")).andExpect(status().isBadRequest());
        mvc.perform(c.declarar(area,"FALSO",JUSTIFICAR,"ORDINARIO","")).andExpect(status().isBadRequest());
        mvc.perform(c.declarar(area,"EXCEPCION",JUSTIFICAR,"OTRO","")).andExpect(status().isBadRequest());
        recibir(c.declarar(area,"EXCEPCION",JUSTIFICAR,"ORDINARIO",""));
        mvc.perform(c.revisar(abogado,"VALIDADO","")).andExpect(status().isBadRequest());
        mvc.perform(c.archivoPrevio(area,"PRE_COTIZACIONES",pdf("improcedente"))).andExpect(status().isBadRequest());
        mvc.perform(c.archivoPrevio(area,"PRE_MERCADO",new byte[19])).andExpect(status().isBadRequest());
        c.adjuntar("PRE_MERCADO");
        c.validar();
        assertEquals("VALIDADO",c.ficha().path("decision").asText());
        assertFalse(c.ficha().path("listo").asBoolean());
        assertFalse(c.ficha().at("/paa/aprobado").asBoolean());
    }

    @Test void fuentesMixtasYControlDeDuplicados()throws Exception{
        recibir(c.salario(admin,0,1700001));
        recibir(c.declarar(area,"AMBOS","","ORDINARIO",""));
        c.adjuntar("PRE_MERCADO");
        var obsoleto=c.archivoPrevio(area,"PRE_HISTORICOS",pdf("Previo"));
        c.adjuntar("PRE_COTIZACIONES");
        mvc.perform(obsoleto).andExpect(status().isConflict());
        mvc.perform(c.archivoPrevio(area,"PRE_HISTORICOS",c.anexos.get("PRE_COTIZACIONES"))).andExpect(status().isBadRequest());
        mvc.perform(c.revisar(abogado,"VALIDADO","")).andExpect(status().isBadRequest());
        c.adjuntar("PRE_HISTORICOS");
        c.validar();
        assertEquals("VALIDADO",c.ficha().path("decision").asText());
    }

    @Test void salaExigeFichaCertificacionYMemorandoAprobado()throws Exception{
        recibir(c.salario(admin,0,1700001));
        var persona=new CarpetaEnsayo(Y);
        persona.controlar(area,"03","NO_APLICA");
        recibir(c.declarar(area,"HISTORICOS",JUSTIFICAR,"SELECCION",""));
        c.adjuntar("PRE_HISTORICOS");
        c.adjuntar("PRE_MERCADO");
        c.adjuntar("PRE_FICHA");
        mvc.perform(c.revisar(abogado,"VALIDADO","")).andExpect(status().isBadRequest());
        c.adjuntar("PRE_RELATORIA");
        mvc.perform(c.revisar(abogado,"VALIDADO","")).andExpect(status().isBadRequest());
        persona.cargar(area,"03");
        mvc.perform(c.revisar(abogado,"VALIDADO","")).andExpect(status().isBadRequest());
        persona.controlar(abogado,"03","VALIDADO");
        c.validar();
        assertEquals("VALIDADO",c.ficha().path("decision").asText());
        persona.cargar(area,"03");
        assertNotEquals("VALIDADO",c.ficha().path("decision").asText());
    }

    @Test void noExponeSoportesAlCandidatoYControlaRoles()throws Exception{
        var persona=new CarpetaEnsayo(Y);
        recibir(c.salario(admin,0,1700001));
        mvc.perform(c.declarar(abogado,"COTIZACIONES","","ORDINARIO","")).andExpect(status().isForbidden());
        recibir(c.declarar(area,"COTIZACIONES","","ORDINARIO",""));
        c.adjuntar("PRE_MERCADO");
        var ver=db.queryForObject("select max(id) from control_previo where estudio=? and codigo='PRE_MERCADO'",Long.class,id);
        var url=c.ruta+"/controles/archivo/PRE_MERCADO?version="+ver;
        for(var otro:List.of(persona.candidato,persona.th,cuenta("OAJ"))){
            mvc.perform(get(url).session(otro.sesion())).andExpect(status().isForbidden());
        }
        assertFalse(leer(persona.candidato,c.ruta).has("controles"));
        assertArrayEquals(c.anexos.get("PRE_MERCADO"),archivo(abogado,url));
        mvc.perform(c.revisar(area,"VALIDADO","")).andExpect(status().isForbidden());
        mvc.perform(c.revisar(abogado,"OBSERVADO","")).andExpect(status().isBadRequest());
        recibir(c.revisar(abogado,"OBSERVADO","Revisar el alcance del mercado"));
        assertEquals("OBSERVADO",c.ficha().path("decision").asText());
        c.adjuntar("PRE_COTIZACIONES");
        c.validar();
        c.adjuntar("PRE_MERCADO");
        assertArrayEquals(c.anexos.get("PRE_MERCADO"),archivo(area,c.ruta+"/controles/archivo/PRE_MERCADO?version="+
            db.queryForObject("select max(id) from control_previo where estudio=? and codigo='PRE_MERCADO'",Long.class,id)));
        assertNotEquals("VALIDADO",c.ficha().path("decision").asText());
        assertNotEquals(Planeacion.sha(c.anexos.get("PRE_MERCADO")),Planeacion.sha(archivo(abogado,url)));
    }
}
