package co.gov.cnsc.gestor;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** No hay ingreso ni señal de salud hasta terminar las dos cargas de arranque. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
final class Disponibilidad extends OncePerRequestFilter {
    private volatile boolean listo;

    @EventListener(ApplicationReadyEvent.class)
    public void habilitar() { listo=true; }

    @Override protected void doFilterInternal(HttpServletRequest peticion,HttpServletResponse respuesta,
                                              FilterChain siguiente) throws ServletException,IOException {
        if (listo) { siguiente.doFilter(peticion,respuesta);return; }
        respuesta.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        respuesta.setHeader("Cache-Control","no-store");
        respuesta.setHeader("Retry-After","2");
        respuesta.setContentType("application/json;charset=UTF-8");
        respuesta.getWriter().write("{\"mensaje\":\"El Gestor está preparando la base y los documentos de la vigencia. Intente de nuevo en unos segundos.\"}");
    }
}
