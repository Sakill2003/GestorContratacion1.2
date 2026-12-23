package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfSystemProperty(named="ensayo.pg", matches="si")
class ExportacionNecesidadesTest extends EnsayoCps {
    private static final int Y=2091;
    private static final String URL="/api/"+Y+"/necesidades/exportar";
    private String otra;

    private void insertar(String codigo,int y,int prioridad,String objeto,String estado)throws Exception{
        var datos=Map.of("objeto",objeto,"prioridad",prioridad,"tipo","FINANCIERA",
            "actual",1000,"futura",0,"total",1000,"directo",1000,"diferencia",0);
        db.update("insert into necesidad(area,vigencia,datos,estado) values (?,?,?::jsonb,?)",
            codigo,y,json.writeValueAsString(datos),estado);
    }

    @BeforeEach void contexto()throws Exception{
        var areas=db.queryForList("""
            select codigo from area a where not exists
                (select 1 from cuenta c where c.area=a.codigo and c.rol='ENLACE' and c.activa)
            and not exists (select 1 from necesidad n where n.area=a.codigo and n.vigencia in (?,?))
            order by codigo limit 2
            """,String.class,Y,Y+1);
        dependencia=areas.getFirst();otra=areas.get(1);area=cuenta("ENLACE");
        insertar(dependencia,Y,2,"Segunda ficha","ENVIADA");
        insertar(dependencia,Y,1,"Primera ficha","BORRADOR");
        insertar(dependencia,Y,1,"Excluida por archivo","ARCHIVADA");
        insertar(dependencia,Y+1,1,"Otra vigencia","DEVUELTA");
        insertar(otra,Y,1,"Otra dependencia","PRIORIZADA");
    }

    @Test void enlaceSoloDescargaSuDependenciaEnLaVigenciaElegida()throws Exception{
        var libro=Libro.leer(archivo(area,URL));
        var filas=Cuadre.filas(libro,"filas");
        assertEquals(List.of("Primera ficha","Segunda ficha"),filas.stream().map(f->f.get("objeto")).toList());
        assertEquals(db.queryForObject("select nombre from area where codigo=?",String.class,dependencia),libro.get("dependencia"));
        assertEquals(1,db.queryForObject("select count(*) from bitacora where accion='EXPORTAR_FGF004' and usuario=?",
            Integer.class,area.usuario()));
        mvc.perform(get(URL).param("area",otra).session(area.sesion())).andExpect(status().isForbidden());
        mvc.perform(get("/api/2025/necesidades/exportar").session(area.sesion())).andExpect(status().isBadRequest());
        var siguiente=Libro.leer(archivo(area,"/api/"+(Y+1)+"/necesidades/exportar?area="+dependencia));
        assertEquals("Otra vigencia",Cuadre.filas(siguiente,"filas").getFirst().get("objeto"));
    }

    @Test void coordinadoresEligenUnaDependenciaYLosDemasRolesQuedanFuera()throws Exception{
        for(String rol:List.of("CONSOLIDADOR","DAC","OAP")){
            var coordinador=cuenta(rol);
            var libro=Libro.leer(archivo(coordinador,URL+"?area="+otra));
            var filas=Cuadre.filas(libro,"filas");
            assertEquals(1,filas.size());
            assertEquals("Otra dependencia",filas.getFirst().get("objeto"));
        }
        var oap=cuenta("OAP");
        mvc.perform(get(URL).session(oap.sesion())).andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("area","0000").session(oap.sesion())).andExpect(status().isBadRequest());
        for(String rol:List.of("CANDIDATO","OAJ","JEFEOAJ","TH","SG","ADMIN")){
            var externo=cuenta(rol);
            mvc.perform(get(URL).param("area",dependencia).session(externo.sesion())).andExpect(status().isForbidden());
        }
    }
}
