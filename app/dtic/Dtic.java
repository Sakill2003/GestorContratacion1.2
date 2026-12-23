import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.time.Duration;
import java.util.*;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

/** Control local ejecutado desde el fuente con un JDK 21. No inicia Spring ni ejecuta migraciones. */
public class Dtic {
    static final String VERSION="0.16.0";
    static final String CLASES="BOOT-INF/classes/";
    static final Pattern TOKEN=Pattern.compile("\\s*\\{\\s*\"token\"\\s*:\\s*\"[A-Za-z0-9_+/=-]{16,512}\"\\s*}\\s*");
    static class Requisito extends RuntimeException {Requisito(String mensaje){super(mensaje);}}
    static void exigir(boolean si,String mensaje){if(!si)throw new Requisito(mensaje);}
    static String variable(String clave,String alternativa){
        var dato=System.getenv(clave);
        return dato==null||dato.isBlank()?alternativa:dato;
    }
    static String obligatoria(String clave){
        var valor=variable(clave,"");
        exigir(!valor.isBlank(),"Falta "+clave+".");return valor;
    }
    static int puerto(){
        var s=variable("GESTOR_PUERTO","8080");
        exigir(s.matches("[1-9][0-9]{0,4}")&&Integer.parseInt(s)<=65535,"Revise GESTOR_PUERTO.");
        return Integer.parseInt(s);
    }
    static URI origen(String s){
        var u=URI.create(s);
        exigir("https".equals(u.getScheme())&&u.getHost()!=null&&u.getHost().matches("[a-z0-9.-]+[.][a-z]{2,63}")
                &&u.getRawUserInfo()==null&&u.getRawQuery()==null&&u.getRawFragment()==null
                &&Set.of("","/").contains(u.getRawPath())&&u.getPort()!=0&&u.getPort()<=65535
                &&!u.getRawAuthority().endsWith(":"),"GESTOR_ORIGEN debe ser el origen HTTPS exacto de la entidad.");
        return u;
    }

    static String huella(Path ruta)throws Exception{
        var md=MessageDigest.getInstance("SHA-256");
        try(var in=Files.newInputStream(ruta)){
            byte[] b=new byte[65536];
            for(int n;(n=in.read(b))!=-1;)md.update(b,0,n);
        }
        return HexFormat.of().formatHex(md.digest());
    }
    static void fuentes()throws Exception{
        Path base=Path.of(variable("GESTOR_FUENTES","fuentes"));
        var nombres=new HashSet<String>();
        for(String r:Files.readAllLines(Path.of("dtic/fuentes.sha256"))){
            var campos=r.split("  ",2);
            exigir(campos.length==2&&campos[0].matches("[a-f0-9]{64}")&&campos[1].matches("202[67]/[A-Za-z0-9]+[.]pdf")
                &&nombres.add(campos[1]),"Inventario de fuentes inválido.");
            Path pdf=base.resolve(campos[1]);
            exigir(Files.isRegularFile(pdf,LinkOption.NOFOLLOW_LINKS)&&Files.isReadable(pdf),"Falta la fuente "+campos[1]+".");
            exigir(campos[0].equals(huella(pdf)),"La huella de la fuente "+campos[1]+" no coincide.");
        }
        exigir(nombres.size()==5,"El inventario debe declarar los cinco originales.");
        System.out.println("Fuentes verificadas · cuatro originales de 2026 y uno de 2027.");
    }
    static String paquete(JarFile jar)throws Exception{
        var m=jar.getManifest().getMainAttributes();
        exigir(VERSION.equals(m.getValue("Implementation-Version"))&&"co.gov.cnsc.gestor.Gestor".equals(m.getValue("Start-Class"))
                &&"org.springframework.boot.loader.launch.JarLauncher".equals(m.getValue("Main-Class")),
                "Se requiere el JAR ejecutable del Gestor "+VERSION+".");
        for(var nombre:List.of("co/gov/cnsc/gestor/Gestor.class","static/index.html","application.properties",
                "snies/programas.tsv.gz","presupuesto2026.json","presupuesto2027.json","db/migration/V1__planeacion.sql","db/migration/V12__paa.sql","db/migration/V13__solicitudes_soportes.sql","db/migration/V14__controles_previos.sql","co/gov/cnsc/gestor/PlanAnual.class","co/gov/cnsc/gestor/Disponibilidad.class","co/gov/cnsc/gestor/Entrega.class","co/gov/cnsc/gestor/MotorCps.class","co/gov/cnsc/gestor/Sigep.class","co/gov/cnsc/gestor/IaEstudio.class","estudios/P-GC-004-V7.pdf","estudios/formatos.zip")){
            var recurso=jar.getEntry(CLASES+nombre);
            exigir(recurso!=null&&recurso.getSize()>0,"Falta el recurso empaquetado "+nombre+".");
        }
        exigir(jar.stream().anyMatch(e->e.getName().matches(CLASES+"static/main[^/]*[.]js")&&e.getSize()>0),
                "Falta la compilación del cliente Angular.");
        var pg=jar.stream().map(e->e.getName()).filter(n->n.matches("BOOT-INF/lib/postgresql-[0-9][^/]*[.]jar")).toList();
        exigir(pg.size()==1,"No se identificó un único controlador JDBC de PostgreSQL.");
        System.out.println("Gestor "+VERSION+" · interfaz Angular, SNIES, migraciones y controlador JDBC incluidos.");
        fuentes();
        return pg.getFirst();
    }

    static void urlBase(String jdbc){
        exigir(jdbc.startsWith("jdbc:postgresql://"),"Revise GESTOR_BD.");
        var uri=URI.create(jdbc.substring(5));
        exigir(uri.getHost()!=null&&uri.getRawUserInfo()==null&&uri.getRawFragment()==null
                &&uri.getRawPath().matches("/[a-zA-Z0-9_-]+")&&uri.getPort()!=0&&uri.getPort()<=65535,
                "Indique servidor y base de datos en GESTOR_BD, sin credenciales.");
        var parametros=new HashMap<String,String>();
        if(uri.getRawQuery()!=null)for(var parte:uri.getRawQuery().split("&",-1)){
            var kv=parte.split("=",2);
            exigir(kv.length==2&&Set.of("sslmode","sslrootcert","currentSchema").contains(kv[0])
                    &&!kv[1].isBlank()&&parametros.put(kv[0],kv[1])==null,
                    "Se admiten sslmode, sslrootcert y currentSchema en GESTOR_BD.");
        }
        boolean local=Set.of("127.0.0.1","localhost","[::1]").contains(uri.getHost());
        exigir(local||"verify-full".equals(parametros.get("sslmode")),
                "Para PostgreSQL remoto use sslmode=verify-full y la CA de la entidad.");
    }

    static void comprobar(Connection c)throws Exception{
        c.setReadOnly(true);c.setAutoCommit(false);
        try(var st=c.createStatement()){
            st.setQueryTimeout(10);
            try(var rs=st.executeQuery("""
                select current_setting('server_version_num')::int / 10000, current_setting('server_encoding'),
                    has_schema_privilege(current_schema(),'USAGE') and has_schema_privilege(current_schema(),'CREATE'),
                    to_regclass('cuenta') is not null, to_regclass('flyway_schema_history') is not null,
                    pg_is_in_recovery(), current_setting('transaction_read_only')
                """)){
                exigir(rs.next()&&rs.getInt(1)==16&&"UTF8".equals(rs.getString(2)),
                        "La base debe ser PostgreSQL 16 con codificación UTF8.");
                exigir(rs.getBoolean(3),"Faltan privilegios USAGE y CREATE en el esquema de la aplicación.");
                exigir(!rs.getBoolean(6)&&"on".equals(rs.getString(7)),"Revise el servidor primario y el modo de comprobación.");
                exigir(rs.getBoolean(4)==rs.getBoolean(5),"Esquema parcialmente inicializado. Revise el historial de Flyway.");
                boolean instalada=rs.getBoolean(4);
                rs.close();
                boolean admin=false;
                if(instalada){
                    try(var h=st.executeQuery("select exists(select from flyway_schema_history where not success), exists(select from cuenta where rol='ADMIN')")){
                        h.next();exigir(!h.getBoolean(1),"Hay migraciones fallidas. Revise el historial de Flyway.");
                        admin=h.getBoolean(2);
                    }
                }else{
                    try(var tablas=st.executeQuery("select exists(select from pg_tables where schemaname=current_schema())")){
                        tablas.next();exigir(!tablas.getBoolean(1),"La instalación nueva requiere un esquema dedicado y vacío.");
                    }
                }
                if(!admin){
                    var temporal=obligatoria("GESTOR_ADMIN_INICIAL");
                    exigir(temporal.length()>=12&&temporal.getBytes(StandardCharsets.UTF_8).length<=72,
                            "Revise la longitud del secreto temporal del administrador.");
                }else if(!variable("GESTOR_ADMIN_INICIAL","").isBlank()){
                    System.out.println("Ya hay administrador. Retire GESTOR_ADMIN_INICIAL del entorno de servicio.");
                }
                System.out.println("PostgreSQL 16 · UTF8 · "+(instalada?"esquema del Gestor existente.":"esquema vacío para primera instalación."));
            }
        }finally{c.rollback();}
    }

    static void validarIA(){
        String url=variable("GESTOR_IA_URL","").strip(),modelo=variable("GESTOR_IA_MODELO","").strip();
        String clave=variable("GESTOR_IA_CLAVE","").strip();
        if(url.isEmpty()&&modelo.isEmpty()&&clave.isEmpty()){
            System.out.println("IA sin proveedor automático. Queda disponible el intercambio manual supervisado.");
            return;
        }
        var u=URI.create(url);
        exigir(modelo.matches("[A-Za-z0-9_./:@+-]{1,160}")&&clave.matches("[!-~]{0,4096}"),
                "Compruebe modelo y credencial de IA.");
        exigir(u.getHost()!=null&&u.getUserInfo()==null&&u.getQuery()==null&&u.getFragment()==null&&
                u.getPath().length()>=2&&u.getPort()!=0&&u.getPort()<=65535,
                "Configure la ruta completa del servicio de IA, sin credenciales ni parámetros en la URL.");
        boolean local=Set.of("localhost","127.0.0.1","[::1]").contains(u.getHost().toLowerCase(Locale.ROOT));
        exigir(("https".equalsIgnoreCase(u.getScheme())&&(local||!clave.isBlank()))||
                (local&&"http".equalsIgnoreCase(u.getScheme())),
                "Se requieren HTTPS y credencial para el proveedor externo de IA.");
        System.out.println("Configuración de IA completa. No se ha enviado contenido ni comprobado la conexión al proveedor.");
    }

    static void base(JarFile jar,String nombre)throws Exception{
        validarIA();
        puerto();
        exigir("true".equals(variable("GESTOR_HTTPS","true")),"Conserve GESTOR_HTTPS=true para las cookies seguras.");
        exigir("127.0.0.1".equals(variable("GESTOR_DIRECCION","127.0.0.1")),
                "Este perfil usa un proxy HTTPS en el mismo servidor y escucha en 127.0.0.1.");
        var url=obligatoria("GESTOR_BD");urlBase(url);
        var opciones=new Properties();
        opciones.setProperty("user",obligatoria("GESTOR_USUARIO"));opciones.setProperty("password",obligatoria("GESTOR_CLAVE"));
        opciones.setProperty("connectTimeout","8");opciones.setProperty("socketTimeout","15");opciones.setProperty("loginTimeout","12");
        // JDBC se toma del propio JAR de Spring Boot. Solo el proceso de comprobación usa esta copia privada.
        var dir=Files.createTempDirectory("gestor-jdbc-");
        var driver=dir.resolve("postgresql.jar");
        try{
            try(var in=jar.getInputStream(jar.getEntry(nombre))){Files.copy(in,driver);}
            try(var loader=new URLClassLoader(new URL[]{driver.toUri().toURL()},ClassLoader.getPlatformClassLoader())){
                var pg=(Driver)loader.loadClass("org.postgresql.Driver").getConstructor().newInstance();
                try(var c=pg.connect(url,opciones)){comprobar(c);}
            }
        }finally{
            Files.deleteIfExists(driver);Files.deleteIfExists(dir);
        }
    }

    static boolean sesionSegura(String cabecera){
        var partes=Arrays.stream(cabecera.toLowerCase(Locale.ROOT).split(";")).map(String::strip).toList();
        return !partes.isEmpty()&&partes.getFirst().startsWith("cnsc_sesion=")
                &&partes.containsAll(List.of("secure","httponly","samesite=strict"));
    }
    static void salud(boolean local)throws Exception{
        var host=local?URI.create("http://127.0.0.1:"+puerto()):origen(obligatoria("GESTOR_ORIGEN"));
        var req=HttpRequest.newBuilder(host.resolve("/api/csrf")).GET().timeout(Duration.ofSeconds(12))
                .header("Accept","application/json").header("Cache-Control","no-cache").build();
        try(var cliente=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(5)).build()){
            var r=cliente.send(req,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            for(int n=0;n<45&&r.statusCode()==503&&r.headers().firstValue("Retry-After").orElse("").equals("2");n++){
                if(n==0)System.out.println("HTTP 503 · carga inicial en curso. Se repetirá la comprobación.");
                Thread.sleep(2000);
                r=cliente.send(req,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            }
            exigir(r.statusCode()==200,"La ruta /api/csrf devolvió HTTP "+r.statusCode()+".");
            exigir(r.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT).startsWith("application/json")
                    &&TOKEN.matcher(r.body()).matches(),"La respuesta no contiene el token CSRF del Gestor.");
            if(!local)exigir(r.headers().allValues("Set-Cookie").stream().anyMatch(Dtic::sesionSegura),
                    "Falta CNSC_SESION con Secure, HttpOnly y SameSite=Strict.");
            System.out.println("HTTP 200 · /api/csrf · "+(local?"servicio local operativo.":"origen HTTPS y atributos de sesión verificados."));
        }
    }
    public static void main(String[] args){
        try{
            exigir(Runtime.version().feature()==21,"Use JDK 21.");
            exigir(args.length==1,"Indique la operación.");
            switch(args[0]){
                case "salud","salud-local" -> salud(args[0].equals("salud-local"));
                case "paquete","verificar" -> {
                    Path ruta=Path.of(variable("GESTOR_JAR","gestor.jar"));
                    exigir(Files.isRegularFile(ruta)&&Files.isReadable(ruta),"Falta el JAR ejecutable. Use la distribución completa de DTIC.");
                    try(var jar=new JarFile(ruta.toFile())){
                        var jdbc=paquete(jar);
                        if(args[0].equals("verificar"))base(jar,jdbc);
                    }
                }
                default -> throw new Requisito("Operación desconocida.");
            }
        }catch(Exception e){
            // No imprimir URL JDBC, respuestas HTTP, mensajes internos del controlador ni credenciales.
            String motivo=switch(e){
                case Requisito r -> r.getMessage();
                case SQLException s -> "Revise la conexión y los permisos de PostgreSQL. SQLSTATE "+s.getSQLState()+".";
                case IllegalArgumentException a -> "Revise la sintaxis de las direcciones y puertos del entorno.";
                default -> "Falló el control "+(args.length==1?args[0]:"")+" ("+e.getClass().getSimpleName()+").";
            };
            System.err.println(motivo);System.exit(1);
        }
    }
}
