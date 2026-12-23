package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfSystemProperty(named = "ensayo.pg", matches = "si")
class IngresoPruebasTest extends EnsayoCps {
    @Test
    void apagadoNoListaNiDejaEntrar() throws Exception {
        var oap = cuenta("OAP");
        assertEquals(0, leer(oap, "/api/pruebas/perfiles").size());
        mvc.perform(postJson(oap, "/api/pruebas/ingreso", java.util.Map.of("usuario", "prueba.area")))
                .andExpect(status().isForbidden());
    }
}
