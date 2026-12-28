package co.gov.cnsc.gestor;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import jakarta.servlet.http.HttpSession;
import org.springframework.transaction.annotation.Transactional;

@SpringBootApplication
@RestController
public class Gestor {
 public static void main(String[] args){SpringApplication.run(Gestor.class,args);}
 private final JdbcTemplate db;
 final BCryptPasswordEncoder encoder=new BCryptPasswordEncoder(12);
 Gestor(JdbcTemplate db){this.db=db;}
 static void validar(boolean si,String mensaje){if(!si)throw new IllegalArgumentException(mensaje);}
 static String texto(Map<String,?> m,String k){return Objects.toString(m.get(k),"").strip();}
 static void permiso(boolean ok){if(!ok)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Acción no permitida para su cuenta.");}
 static void clave(String s){
  validar(s!=null && s.length()>=12 && s.getBytes(StandardCharsets.UTF_8).length<=72 && !s.isBlank(),
    "La contraseña requiere al menos 12 caracteres y hasta 72 bytes.");
 }
 @Bean ApplicationRunner inicio(){return args->{
   if(db.queryForObject("select count(*) from cuenta where rol='ADMIN'",Integer.class)==0){
    String p=System.getenv("GESTOR_ADMIN_INICIAL");clave(p);
    db.update("insert into cuenta(usuario,nombre,hash,rol) values ('admin','Administrador del gestor',?,'ADMIN') on conflict do nothing",encoder.encode(p));
   }
 };}
 static final class Acceso extends User {
  final long marca;
  Acceso(String login,String hash,String rol,boolean activa,boolean cerrada,long marca){
   super(login,hash,activa,true,true,!cerrada,List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_"+rol)));
   this.marca=marca;
  }
 }
 @Bean UserDetailsService usuarios(){
  return username->db.query("select usuario,hash,rol,activa,coalesce(bloqueada>now(),false),marca from cuenta where usuario=?",
   (rs,n)->new Acceso(rs.getString(1),rs.getString(2),rs.getString(3),rs.getBoolean(4),rs.getBoolean(5),rs.getLong(6)),username)
    .stream().findFirst().orElseThrow(()->new UsernameNotFoundException("Cuenta no disponible"));
 }
 @Bean BCryptPasswordEncoder claves(){return encoder;}
 @Bean SecurityFilterChain seguridad(HttpSecurity http)throws Exception{
  return http.authorizeHttpRequests(a->a.requestMatchers("/api/csrf","/api/ingreso","/api/pruebas/**","/api/portal","/api/portal/**","/api/snies","/api/snies/**").permitAll()
   .requestMatchers("/api/**").authenticated().anyRequest().permitAll())
   .requestCache(c->c.disable())
   .headers(h->h.contentSecurityPolicy(c->c.policyDirectives("default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; object-src 'none'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'")))
   .formLogin(f->f.loginProcessingUrl("/api/ingreso").successHandler((q,r,a)->{
     long marca=((Acceso)a.getPrincipal()).marca;
     if(db.update("update cuenta set intentos=0,bloqueada=null where usuario=? and activa and marca=? and (bloqueada is null or bloqueada<now())",a.getName(),marca)!=1){
       q.getSession().invalidate();r.setStatus(401);return;
     }
     q.getSession().setAttribute("marca",marca);
     r.setStatus(204);
    }).failureHandler((q,r,e)->{
     db.update("update cuenta set intentos=case when intentos>=5 then 0 else intentos+1 end,bloqueada=case when intentos>=5 then now()+interval '5 minutes' end where usuario=? and (bloqueada is null or bloqueada<now())",q.getParameter("username"));
     r.setStatus(401);
    }))
   .logout(l->l.logoutUrl("/api/salir").logoutSuccessHandler((q,r,a)->r.setStatus(204)))
   .exceptionHandling(e->e.authenticationEntryPoint((q,r,x)->r.setStatus(401)).accessDeniedHandler((q,r,x)->r.setStatus(403)))
   .build();
 }
 @GetMapping("/api/csrf") Map<String,String> csrf(CsrfToken token){return Map.of("token",token.getToken());}
 record Actor(String usuario,String nombre,String rol,String area,boolean temporal){
  boolean enlace(){return rol.equals("ENLACE");}
  void admin(){permiso(rol.equals("ADMIN"));}
  boolean concilia(){return rol.equals("OAP")||rol.equals("DAC");}
  void coordina(){permiso(concilia()||rol.equals("CONSOLIDADOR"));}
  void areaPropia(String a){permiso(enlace() && a.equals(area));}
 }
 Actor actual(Principal p){
  var req=((org.springframework.web.context.request.ServletRequestAttributes)org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes()).getRequest();
  var u=db.query("select usuario,nombre,rol,area,temporal from cuenta where usuario=? and activa and marca=?",
    (rs,n)->new Actor(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getBoolean(5)),p.getName(),req.getSession().getAttribute("marca"));
  permiso(u.size()==1);return u.getFirst();
 }
 Actor actor(Principal p){var u=actual(p);permiso(!u.temporal());return u;}
 @GetMapping("/api/yo") Actor yo(Principal p){return actual(p);}
 @PostMapping("/api/clave") @Transactional
 void cambiar(Principal p,@RequestBody Map<String,String> d,HttpSession session){
  Actor u=actual(p);String nueva=d.get("nueva");clave(nueva);
  validar(encoder.matches(d.getOrDefault("anterior",""),db.queryForObject("select hash from cuenta where usuario=? for update",String.class,u.usuario())),"La contraseña actual no coincide.");
  validar(!nueva.equals(d.get("anterior")),"Use una contraseña nueva.");
  db.update("update cuenta set marca=marca+1,temporal=false,hash=? where usuario=?",encoder.encode(nueva),u.usuario());
  registrar(u,"CAMBIO_CLAVE",u.usuario());session.invalidate();
 }
 void registrar(Actor u,String accion,String ref){db.update("insert into bitacora(usuario,accion,referencia) values (?,?,?)",u.usuario(),accion,ref);}
 @GetMapping("/api/cuentas") List<Map<String,Object>> cuentas(Principal p){
  actor(p).admin();return db.queryForList("select u.usuario,u.nombre,u.rol,u.area,u.activa,u.temporal,u.marca,coalesce(u.bloqueada>now(),false) bloqueada,   (u.rol<>'ADMIN' and (u.rol<>'CANDIDATO' or exists(select 1 from candidatura c join estudio e on e.id=c.estudio join necesidad n on n.id=e.necesidad where c.usuario=u.usuario and c.activa and n.estado<>'ARCHIVADA'))) recuperable   from cuenta u order by u.activa desc,u.area,u.usuario");
 }
 @PostMapping("/api/cuentas") @Transactional void alta(Principal p,@RequestBody Map<String,String> d){
  Actor admin=actor(p);admin.admin();
  String nombre=texto(d,"nombre"), login=texto(d,"usuario"), rol=texto(d,"rol"), area=texto(d,"area");
  validar(login.matches("[a-z0-9][a-z0-9._@-]{2,59}")&&nombre.length()>=3&&nombre.length()<=120,"Revise el nombre y el usuario. Use minúsculas y un mínimo de tres caracteres.");
  validar(Set.of("CONSOLIDADOR","ENLACE","OAP","DAC","OAJ","JEFEOAJ","TH","SG","SUPERVISOR").contains(rol),"Rol no admitido.");
  if(rol.equals("ENLACE"))validar(db.queryForObject("select count(*) from area where codigo=?",Integer.class,area)==1,"Indique la dependencia.");
  clave(d.get("clave"));
  db.update("insert into cuenta(usuario,nombre,hash,rol,area) values (?,?,?,?,?)",login,nombre,encoder.encode(d.get("clave")),rol,rol.equals("ENLACE")?area:null);
  registrar(admin,"ALTA_"+rol,login+" "+area);
 }
 @GetMapping("/api/vigencia-candidato")
 Map<String,Object> vigenciaCandidato(Principal p){
  Actor u=actor(p);permiso(u.rol().equals("CANDIDATO"));
  var y=db.queryForList("select e.vigencia from candidatura c join estudio e on e.id=c.estudio join necesidad n on n.id=e.necesidad where c.usuario=? and c.activa and n.estado<>'ARCHIVADA'",Integer.class,u.usuario());
  return y.isEmpty()?Map.of():Map.of("vigencia",y.getFirst());
 }
 @PostMapping("/api/cuentas/recuperar") @Transactional
 void recuperar(Principal p,@RequestBody Map<String,String> d){
  var u=actor(p);u.admin();
  String login=texto(d,"usuario"),nueva=d.get("clave"),ref=texto(d,"referencia");
  clave(nueva);
  validar(ref.matches("[a-zA-Z0-9][a-zA-Z0-9_. /-]{2,99}"),"Indique el número o la referencia de la solicitud de acceso.");
  var filas=db.queryForList("select hash,rol,activa,marca from cuenta where usuario=? and rol<>'ADMIN' for update",login);
  validar(filas.size()==1,"Seleccione una cuenta de usuario.");
  var actual=filas.getFirst();
  if(!texto(d,"marca").equals(actual.get("marca").toString()))throw new ResponseStatusException(HttpStatus.CONFLICT);
  if("CANDIDATO".equals(actual.get("rol"))){
   validar(Boolean.TRUE.equals(db.queryForObject("""
    select exists(select 1 from candidatura c join estudio e on e.id=c.estudio
    join necesidad n on n.id=e.necesidad where c.usuario=? and c.activa and n.estado<>'ARCHIVADA')
    """,Boolean.class,login)),"Esta candidatura fue sustituida o archivada.");
  }
  validar(!encoder.matches(nueva,(String)actual.get("hash")),"Use una contraseña temporal diferente.");
  db.update("update cuenta set activa=true,temporal=true,marca=marca+1,hash=?,intentos=0,bloqueada=null where usuario=?",encoder.encode(nueva),login);
  registrar(u,Boolean.TRUE.equals(actual.get("activa"))?"RESTABLECER_CLAVE":"REACTIVAR_CUENTA",login+" · "+ref);
 }
 @PostMapping("/api/baja") @Transactional void baja(Principal p,@RequestBody Map<String,String> d){
  var u=actor(p);u.admin();String login=texto(d,"usuario");
  validar(db.update("update cuenta set activa=false,marca=marca+1 where activa and usuario=? and rol<>'ADMIN'",login)==1,"No se puede desactivar esa cuenta.");
  registrar(u,"BAJA",login);
 }
 @ExceptionHandler(IllegalArgumentException.class) @ResponseStatus(HttpStatus.BAD_REQUEST)
 Map<String,String> error(IllegalArgumentException e){return Map.of("mensaje",Objects.toString(e.getMessage(),"Dato no válido."));}
}

@RestControllerAdvice
class Errores {
 @ExceptionHandler(IllegalArgumentException.class) @ResponseStatus(HttpStatus.BAD_REQUEST)
 Map<String,String> dato(IllegalArgumentException e){return Map.of("mensaje",Objects.toString(e.getMessage(),"Revise los datos."));}
 @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class) @ResponseStatus(HttpStatus.CONFLICT)
 Map<String,String> duplicado(){return Map.of("mensaje","Registro repetido o incompatible. Revise el usuario, el enlace activo o las filas ya importadas. No se guardaron cambios.");}
 @ExceptionHandler(MaxUploadSizeExceededException.class) @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
 Map<String,String> limite(){return Map.of("mensaje","El PDF supera el máximo de 140 MB.");}
}
