# Instalación y actualización del Gestor CNSC 0.16.0

Esta guía está dirigida a DTIC. El perfil de referencia usa Linux, un JDK 21 completo, una base PostgreSQL 16 en UTF8 y un proxy HTTPS de la entidad en el mismo servidor que la aplicación. El JAR de Spring Boot contiene el cliente Angular con PrimeNG, el controlador JDBC, las migraciones Flyway y el catálogo SNIES en `BOOT-INF/classes/snies/programas.tsv.gz`. Para ejecutar el servidor bastan el JDK y las herramientas habituales de Linux. Node.js solo interviene en la estación de empaquetado de la extensión. Python, Maven y servidores adicionales de frontend quedan fuera del arranque.

**Si ya existe una instalación 0.11, 0.12, 0.13, 0.14 o 0.15, haga primero la copia y el ensayo de actualización de esta guía.** El comando `iniciar` puede aplicar migraciones. Los comandos `paquete` y `verificar` permiten adelantar los controles sin iniciar la aplicación.

## 1. Verificar la entrega y preparar la versión

Trabaje con el ZIP completo de DTIC. Confirme la huella del ZIP contra la referencia obtenida por el canal institucional de entrega, antes de ejecutar cualquier script. Descomprímalo en una carpeta nueva, ajena a la raíz pública del servidor. Conserve una copia intacta del ZIP, su huella y el inventario.

Desde la raíz descomprimida, con Java 21 en el PATH o `JAVA_HOME` apuntando al JDK, ejecute los controles.

```sh
java -version
sha256sum --strict --quiet --check SHA256SUMS
sh dtic/gestor.sh paquete
```

El control local identifica el JAR ejecutable de la versión, comprueba recursos del cliente y del servidor y coteja los cinco originales de [fuentes.sha256](fuentes.sha256). Para 2026 espera ley, decreto con anexo, adopción y desagregación. Para 2027 solo se incluye el Decreto 1599. Los demás actos de 2027 siguen pendientes del trámite presupuestal. La existencia de un recurso y su concordancia con la entrega no certifican la vigencia jurídica del contenido.

DTIC prepara un usuario de servicio sin privilegios, por ejemplo `gestor-cnsc`, y un directorio de versiones administrado por el responsable del despliegue. El usuario de servicio debe tener acceso de lectura, sin escritura sobre esa carpeta. Elija una ubicación sin acceso público. Este ejemplo supone que ya existen el usuario y el grupo.

```sh
install -d -m 0750 -o root -g gestor-cnsc /opt/gestor-cnsc/versiones
sh dtic/instalar.sh /opt/gestor-cnsc/versiones
```

El instalador requiere las herramientas GNU habituales de Linux, incluidas `sha256sum`, `install`, `mktemp`, `awk` y JDK 21. Verifica el inventario de origen y el de la copia, prepara una carpeta temporal y deja en `0.16.0` únicamente los componentes de ejecución y su inventario reducido. Rechaza un destino ya existente y conserva las versiones previas. No cambia el servicio, el proxy ni la base. Si falla, revise la carpeta temporal que identifica el mensaje. La documentación y la extensión permanecen en el paquete de entrega.

## 2. Configurar el entorno

Use [gestor.env.ejemplo](gestor.env.ejemplo) para los valores no secretos. El script recibe las variables del supervisor del servicio o del entorno de la cuenta técnica. No interpreta el archivo como código. Sustituya los dominios ficticios por los autorizados y reserve un origen exclusivo para el Gestor.

| Parámetro | Configuración |
|---|---|
| `GESTOR_BD` | URL JDBC con servidor y nombre de la base dedicada. Para una instalación nueva, el esquema de destino debe estar vacío. |
| `GESTOR_USUARIO` y `GESTOR_CLAVE` | Rol de la aplicación y secreto inyectado fuera del paquete. El rol debe poder usar y crear objetos en su esquema, ser propietario de los objetos que migra y poder leer y escribir en las tablas de aplicación. |
| `GESTOR_ADMIN_INICIAL` | Solo al crear la primera cuenta de administración. Use un secreto aleatorio de al menos 12 caracteres y máximo 72 bytes UTF-8. |
| `GESTOR_DIRECCION` y `GESTOR_PUERTO` | El perfil espera `127.0.0.1` y por defecto usa `8080`. El puerto debe estar libre al arrancar. |
| `GESTOR_HTTPS` | Mantenga `true`. Activa la cookie segura. El certificado HTTPS se instala en el proxy. |
| `GESTOR_ORIGEN` | Origen HTTPS de la aplicación para la prueba externa y para preparar la extensión, por ejemplo `https://gestion.entidad.test`. |
| `GESTOR_FUENTES` y `GESTOR_JAR` | Por defecto, carpeta `fuentes` y archivo `gestor.jar` de la versión instalada. Para una verificación aislada pueden indicarse rutas absolutas. |

Para una base remota utilice un DNS válido y [validación completa de certificado y nombre de host en pgJDBC](https://jdbc.postgresql.org/documentation/ssl/). Un ejemplo ficticio es `jdbc:postgresql://bd.entidad.test:5432/gestor?sslmode=verify-full&sslrootcert=/etc/gestor-cnsc/ca-bd.crt`. El comprobador acepta los parámetros `sslmode`, `sslrootcert` y `currentSchema`. La ubicación de la CA debe poder leerse desde el servicio. Evite credenciales en la URL, argumentos de Java e historial de la consola.

Para la opción central, el proveedor de IA se configura mediante `GESTOR_IA_URL` y `GESTOR_IA_MODELO`. Para un servicio externo use HTTPS y entregue la clave a systemd con `LoadCredential=gestor_ia:/etc/gestor-cnsc/clave-ia`. El lanzador la pasa como `GESTOR_IA_CLAVE`. El control de arranque rechaza una configuración incompleta. Si se omiten las tres variables, la aplicación permite el intercambio manual trazable. El control local no llama al proveedor. Antes de usar datos de contratación, compruebe el servicio aprobado con un estudio ficticio y siga la [guía del numeral 4](../docs/IA-ESTUDIOS.md).

 El catálogo SNIES integrado en esta versión se consulta desde el JAR. Retire del entorno nuevo las antiguas variables `GESTOR_VRM` y `GESTOR_VRM_PYTHON`. Conserve la configuración anterior en el respaldo restringido de 0.11, 0.12, 0.13, 0.14 o 0.15.

## 3. Comprobar y arrancar

Durante la carga de originales y la preparación del administrador las peticiones reciben HTTP 503 y `Retry-After: 2`. La orden de salud reintenta hasta 45 veces durante esta fase. Espere al HTTP 200 de `salud-local` y al control de `salud` a través del proxy antes de habilitar el tráfico. La apertura del puerto o el mensaje de inicio de Spring no acreditan por sí solos la disponibilidad.

Desde la cuenta de servicio con las variables y secretos inyectados, compruebe la instalación.

```sh
cd /opt/gestor-cnsc/versiones/0.16.0
sha256sum --strict --quiet --check SHA256SUMS
sh dtic/gestor.sh verificar
```

La verificación extrae temporalmente el controlador JDBC del JAR en una carpeta privada, abre una transacción de solo lectura y la revierte. Comprueba versión, codificación, esquema, privilegios básicos, presencia de cuentas e historial de migraciones. El resultado distingue un esquema vacío de uno ya instalado. Si se esperaba actualizar y aparece un esquema vacío, deténgase y compruebe servidor, base y esquema. Flyway verifica sus propias sumas al arrancar. La comprobación previa no sustituye el ensayo de migración.

Con el entorno ya configurado y en una ventana autorizada se puede arrancar en primer plano.

```sh
sh dtic/gestor.sh iniciar
```

El arranque repite los controles y ejecuta el JAR con un máximo de 1024 MiB de heap. Prevea además memoria nativa, disco temporal privado y capacidad para PDF y copias. Obtenga el dimensionamiento final con pruebas de carga. En la primera instalación, verifique que los cinco PDF iniciales quedaron en PostgreSQL, ingrese como `admin`, cambie la contraseña temporal y retire el secreto inicial. Mantenga una sola instancia en la ventana de migración.

### Opción de servicio Linux

La [unidad de ejemplo](gestor-cnsc.service) usa [credenciales de systemd](https://www.freedesktop.org/software/systemd/man/latest/systemd.exec.html#Credentials). Ajuste rutas y usuario a la infraestructura. Instale la unidad en `/etc/systemd/system/gestor-cnsc.service` y la configuración en `/etc/gestor-cnsc/gestor.env`. El responsable de secretos entrega `/etc/gestor-cnsc/clave-bd` como archivo privado de una línea, accesible al gestor del servicio. El lanzador traduce la credencial `gestor_bd` a `GESTOR_CLAVE` para el proceso Java.

Solo en la primera instalación use una configuración temporal de systemd en `/etc/systemd/system/gestor-cnsc.service.d/inicial.conf` con el secreto independiente ya provisionado.

```ini
[Service]
LoadCredential=gestor_inicial:/etc/gestor-cnsc/clave-inicial
```

Compruebe la unidad con `systemd-analyze verify /etc/systemd/system/gestor-cnsc.service` y recargue la configuración con `systemctl daemon-reload`. Use `systemctl start gestor-cnsc.service` en lugar del arranque en primer plano. Tras el cambio de contraseña retire la configuración temporal y el secreto de acuerdo con la custodia institucional, recargue la configuración y reinicie durante la ventana para liberar el valor heredado. Restrinja el acceso al entorno del proceso y a los registros. No registre secretos, tokens, hojas de vida ni contenido de adjuntos.

## 4. HTTPS y verificación posterior

Configure el proxy institucional con el certificado de la entidad y cadena completa. Sirva la aplicación y `/api/` en la raíz del mismo origen HTTPS, con destino interno `http://127.0.0.1:8080` si usa los valores de ejemplo. Restrinja el nombre público, redirija HTTP a HTTPS en el borde y mantenga el puerto interno fuera de la red. Conserve Host, cookies y cabecera `X-CSRF-TOKEN`. Sustituya las cabeceras de reenvío que lleguen del cliente. Excluya `/api/` de caché, reescrituras al HTML de Angular y registros de cuerpos. El servidor admite archivos presupuestales de hasta 140 MiB y solicitudes multipart de hasta 141 MiB. Ajuste en el proxy los límites y tiempos correspondientes.

Con la configuración correcta del entorno, compruebe ambas rutas desde el servidor. El dominio de ejemplo es ficticio y se debe sustituir antes de la verificación externa.

```sh
GESTOR_PUERTO=8080 sh dtic/gestor.sh salud-local
GESTOR_ORIGEN=https://gestion.entidad.test sh dtic/gestor.sh salud
```

Las dos pruebas hacen GET a `/api/csrf`, rechazan redirecciones, exigen HTTP 200 y comprueban el token JSON sin mostrarlo. La prueba externa usa la confianza TLS del JDK y verifica en `CNSC_SESION` los atributos Secure, HttpOnly y SameSite=Strict. Esta señal acredita la respuesta del controlador y de la sesión. Para aceptar la puesta en servicio compruebe además el inicio de sesión, acceso por dependencia, los PDF de 2026 y 2027, una consulta autorizada de las funciones de Talento Humano y un expediente de prueba en el entorno de ensayo. Desde SQL, revise el historial sin modificarlo.

```sql
SELECT installed_rank, version, description, success
FROM flyway_schema_history ORDER BY installed_rank;

SELECT vigencia, tipo, sha256 FROM pdf_presupuestal ORDER BY vigencia, tipo, sha256;
```

## 5. Actualización desde 0.11, 0.12, 0.13, 0.14 o 0.15 y reversión

Para el ejercicio completo siga la [guía de copia y restauración](../docs/RESPALDO.md). El ejemplo de comandos de esta sección sirve de referencia adicional. Flyway aplica las migraciones pendientes hasta V14. La nueva versión agrega salario_vigencia y control_previo. En expedientes anteriores la migración conserva la información y deja los controles pendientes de acreditación. Antes de reanudar los trámites, registre el salario y la norma por año, revise los soportes y coteje la aprobación institucional del PAA. Compruebe los [cuatro controles](../docs/CONTROLES-UI.md) y los efectos sobre CDP y entrega.

1. Registre la versión activa, las huellas del JAR, la extensión, las fuentes, el origen HTTPS y el historial de Flyway. Resguarde la unidad anterior, la configuración protegida y la instalación completa 0.11, 0.12, 0.13, 0.14 o 0.15. Antes de la ventana, ensaye el cambio en una restauración aislada.
2. Programe la ventana, cierre la entrada de nuevas escrituras y detenga ordenadamente la versión anterior cuando el responsable autorice el cambio. Mantenga cerrada la entrada hasta terminar las comprobaciones. Obtenga una copia consistente de la base, identifique su hora de corte y verifique que pueda restaurarse. Conserve aparte los roles y permisos del clúster.
3. Prepare la versión 0.16.0 en un directorio independiente. Apunte al esquema existente de la copia de ensayo. Compruebe `verificar`, el arranque, las migraciones V11 de clasificación VRM, V12 del PAA, V13 de solicitudes y retiros y V14 de controles previos y el nuevo inventario. Compare cuentas, estudios, candidaturas, soportes, versiones de CDP, conciliaciones, PDF y entregas frente al corte. Repita el procedimiento aprobado en la base institucional con la versión anterior detenida. No se necesita un nuevo administrador.
4. Antes de reabrir el acceso confirme la salud local y HTTPS, los permisos por perfil, el catálogo y la extensión. Registre hora, versión, evidencia y responsable. La primera lectura de las fuentes solo inicializa vigencias nuevas. Si un expediente anterior quedó incompleto, incorpore los faltantes mediante el trámite de presupuesto.

Ejemplo de verificación de restauración en una **base nueva y aislada**, con las herramientas cliente de PostgreSQL 16. Use nombres de servicio de conexión y destinos privados de la entidad. Los nombres del ejemplo son ficticios. Reserve un archivo nuevo para cada corte.

```sh
set -eu
umask 077
copia=/respaldos/gestor/antes-016-corte-unico.dump
test ! -e "$copia" || exit 1
pg_dump --format=custom --file="$copia" --dbname="service=gestor_origen"
sha256sum "$copia" > "$copia.sha256"
pg_restore --list "$copia" > "$copia.inventario"
pg_restore --exit-on-error --single-transaction --dbname="service=gestor_ensayo_vacio" "$copia"
```

La copia debe ser de procedencia verificada. Revise los resultados de [pg_dump](https://www.postgresql.org/docs/16/app-pgdump.html) y [pg_restore](https://www.postgresql.org/docs/16/app-pgrestore.html). Comprobar el inventario de la copia no demuestra que se haya restaurado correctamente.

**Si hay que revertir**, mantenga el acceso restringido, detenga 0.16 y preserve la base migrada y sus registros. Si el esquema aún no cambió, verifique el historial antes de reactivar la unidad de 0.11, 0.12, 0.13, 0.14 o 0.15. Si ya hubo cambios de esquema, restaure la copia previa en otra base vacía, verifique los totales del corte, conecte la versión 0.11, 0.12, 0.13, 0.14 o 0.15 y su configuración anterior a esa restauración y valide el servicio antes de cambiar el tráfico. Si 0.16 recibió escrituras, identifique y concilie esas operaciones antes de decidir el retorno. Una copia previa no incluye esos cambios. Evite restablecer la base, eliminar tablas, editar manualmente el historial de migraciones o ejecutar ambas versiones sobre la base migrada.

## 6. Extensión SIGEP II para Chrome y Edge

Trabaje en una estación de empaquetado con Node.js 24, desde la raíz descomprimida y cotejada. Las [fuentes originales](../sigep) están parametrizadas para el piloto local. Use una carpeta de salida nueva. El siguiente dominio ficticio permite verificar el procedimiento sin consultar el portal.

```sh
node --test dtic/probar-sigep.mjs
node dtic/preparar-sigep.mjs https://gestion.entidad.test ../sigep-ensayo-016
```

Para la copia institucional sustituya el dominio por el mismo `GESTOR_ORIGEN` que tenga el Gestor. Utilice un DNS exacto, en minúsculas, con HTTPS, sin credenciales, comodines, ruta, consulta ni fragmento. Puede indicar el puerto si es distinto de 443. La herramienta verifica la lista de permisos y scripts del manifiesto antes de generar una copia. Preserva la pestaña principal y los controles de origen de los mensajes. No cambia los dominios de consulta de SIGEP II ni publica la extensión.

En el ejemplo, `manifest.json` debe tener un único patrón `https://gestion.entidad.test:443/*` y `origen.js` debe contener `https://gestion.entidad.test`. El navegador normaliza el puerto predeterminado del origen. Un puerto alternativo como 9443 permanece explícito en ambos archivos. Los [patrones de Chrome](https://developer.chrome.com/docs/extensions/develop/concepts/match-patterns) admiten puerto explícito. El asterisco final cubre las rutas del Gestor dentro de ese host.

Valide localmente la carpeta generada en las versiones administradas de Chrome y Edge. Compruebe que solo se activa en la ventana principal del origen previsto y que otro dominio, subdominio o puerto queda excluido. Con una cuenta de ensayo autorizada, Talento Humano habilita la pestaña de consulta del portal y coteja una sola persona. La prueba automatizada usa datos ficticios y una ventana simulada. La compatibilidad con las políticas del navegador y el portal de la entidad requiere el ensayo institucional. Para distribuir la extensión utilice el mecanismo de administración de navegadores de DTIC.

## 7. Asistencia opcional en el equipo de redacción

La instalación del servidor no requiere un modelo. Mantenga sin configurar las variables de IA si solo se usará la extensión local o el intercambio manual. Instale la extensión de redacción únicamente en los equipos habilitados. Se prepara desde la raíz del paquete, en una estación de construcción con Node.js 24. Sustituya el nombre y el origen de ejemplo por el modelo local autorizado y el origen HTTPS institucional.

```sh
node --test pruebas/ia-terminal.test.cjs
node dtic/preparar-ia.mjs https://gestion.entidad.test modelo-local ./extension-ia-016
```

La extensión original está deshabilitada. Distribuya la carpeta preparada por el mecanismo autorizado de la entidad. Compruebe primero con datos ficticios el servicio en la interfaz local, la vista previa, la autorización y la recepción de la respuesta. La [guía del numeral 4](../docs/IA-ESTUDIOS.md) detalla el procedimiento. La [guía de puestos de trabajo](../docs/ARQUITECTURA-TERMINALES.md) distingue esta instalación de la consulta en SIGEP II y la ejecución del motor VRM.
