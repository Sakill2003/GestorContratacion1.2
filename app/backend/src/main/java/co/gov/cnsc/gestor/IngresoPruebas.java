package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.permiso;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;

/**
 * Ingreso sin contraseña para ensayar los perfiles. Solo funciona con gestor.pruebas=true, desde este mismo
 * equipo y con las cuentas cuyo usuario empieza por «prueba.». Apáguelo antes de usar datos reales.
 */
@RestController
@RequestMapping("/api/pruebas")
class IngresoPruebas {
    private final boolean activo;
    private final JdbcTemplate db;
    private final UserDetailsService usuarios;

    IngresoPruebas(@Value("${gestor.pruebas:false}") boolean activo, JdbcTemplate db, UserDetailsService usuarios) {
        this.activo = activo;
        this.db = db;
        this.usuarios = usuarios;
    }

    private boolean permitido(HttpServletRequest q) {
        return activo && List.of("127.0.0.1", "0:0:0:0:0:0:0:1", "::1").contains(q.getRemoteAddr())
                && List.of("localhost", "127.0.0.1").contains(q.getServerName());
    }

    @GetMapping("/perfiles")
    List<Map<String, Object>> perfiles(HttpServletRequest q) {
        if (!permitido(q)) return List.of();
        return db.queryForList("""
            select usuario, nombre from cuenta where usuario like 'prueba.%' and activa and not temporal order by nombre
            """);
    }

    @PostMapping("/ingreso")
    void ingresar(HttpServletRequest q, HttpServletResponse r, @RequestBody Map<String, String> d) {
        permiso(permitido(q));
        String usuario = String.valueOf(d.get("usuario"));
        permiso(perfiles(q).stream().anyMatch(p -> p.get("usuario").equals(usuario)));
        var cuenta = (Gestor.Acceso) usuarios.loadUserByUsername(usuario);
        q.getSession();
        q.changeSessionId();
        var contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(cuenta, null, cuenta.getAuthorities()));
        new HttpSessionSecurityContextRepository().saveContext(contexto, q, r);
        q.getSession().setAttribute("marca", cuenta.marca);
        r.setStatus(204);
    }
}
