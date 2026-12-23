package co.gov.cnsc.gestor;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;

class DisponibilidadTest {
    @Test void noPermiteIngresoDuranteLaCargaDeOriginales() throws Exception {
        var f=new Disponibilidad();
        for(String ruta:new String[]{"/api/ingreso","/api/csrf","/"}){
            var respuesta=new MockHttpServletResponse();
            var siguiente=new MockFilterChain();
            f.doFilter(new MockHttpServletRequest(ruta.endsWith("ingreso")?"POST":"GET",ruta),respuesta,siguiente);
            assertNull(siguiente.getRequest());
            assertEquals(503,respuesta.getStatus());
            assertEquals("2",respuesta.getHeader("Retry-After"));
            assertEquals("no-store",respuesta.getHeader("Cache-Control"));
            assertFalse(respuesta.getContentAsString().contains("token"));
        }
    }
    @Test void permiteConsultarDespuesDelArranque() throws Exception {
        var f=new Disponibilidad();
        var siguiente=new MockFilterChain();
        var solicitud=new MockHttpServletRequest("GET","/api/csrf");
        f.habilitar();
        f.doFilter(solicitud,new MockHttpServletResponse(),siguiente);
        assertSame(solicitud,siguiente.getRequest());
    }
}
