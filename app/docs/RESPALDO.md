# Respaldo y restauración de ensayo del Gestor CNSC

DTIC ejecuta este procedimiento **antes de una actualización** y lo repite con la periodicidad institucional. Su finalidad es comprobar que un corte lógico de PostgreSQL 16 puede reconstruirse en una base nueva y aislada. Los scripts no detienen servicios, aplican migraciones ni cambian el destino del Gestor.

## Preparar el corte

1. Trabaje desde la raíz de la entrega de DTIC después de cotejar su inventario. Use una cuenta técnica de acceso restringido con `psql`, `pg_dump` y `pg_restore` de PostgreSQL 16 en el PATH. Se requieren `sh`, `awk`, `cmp`, `grep`, `date` y `sha256sum` o `shasum`, disponibles en Linux y macOS. Use rutas absolutas para los clientes y para los archivos de conexión si modifica el entorno.
2. Prepare dos servicios de libpq en un archivo externo y privado. El [ejemplo de pg_service.conf](../dtic/pg_service.conf.ejemplo) contiene nombres ficticios. El origen requiere lectura completa de todas las tablas y secuencias y acceso a los metadatos. El rol de ensayo debe poder crear los objetos en el destino. Use la autenticación aprobada por DTIC y entregue cualquier secreto por el mecanismo institucional. Si se usa `PGPASSFILE`, protéjalo con modo 0600. No use contraseñas en argumentos, URL ni historial. Los scripts no aceptan una cadena de conexión como nombre de servicio y descartan `PGPASSWORD`.
3. Confirme que el origen es una base dedicada en UTF8 con las migraciones del Gestor desde V10, un único esquema de aplicación y sin otras extensiones que PL/pgSQL. Configure el servicio con un solo servidor directo para que las dos conexiones vean la misma instantánea. La instalación habitual usa `public`. Si la instalación usa un esquema propio, indíquelo como tercer argumento del respaldo.
4. Reserve almacenamiento privado y cifrado para el corte y la evidencia. El volcado es de formato personalizado **sin compresión** para admitir clientes 16 sin zlib. Prevea espacio para los adjuntos, la copia, los temporales de ordenación, la base restaurada y su WAL. Restrinja estos archivos al personal autorizado, fuera del servidor web y del paquete distribuible.
5. En la ventana aprobada, cierre la entrada de escrituras y espere el fin de los procesos que modifican la base. Mantenga suspendidos los cambios de estructura y el avance de las secuencias hasta completar el corte. Los valores de secuencias no participan en la instantánea transaccional. Conserve por separado la versión activa, sus huellas, el historial de despliegue, las unidades y la configuración protegida, los permisos y roles del clúster. Registre responsable, hora y versión de origen.

## Crear la copia

Los directorios padre deben existir. Los nombres finales de los ejemplos se sustituyen por rutas **nuevas** para cada intento. El script reserva cada directorio con permisos 0700 y no reutiliza uno existente.

```sh
export PGSERVICEFILE=/etc/gestor-cnsc/pg_service.conf
export PGPASSFILE=/etc/gestor-cnsc/pgpass
corte=/respaldos/gestor/corte-016-001
sh dtic/respaldo.sh gestor_origen "$corte" public
```

La sesión de lectura abre una transacción de solo lectura con aislamiento repetible. Exporta su instantánea, calcula el inventario y mantiene viva la misma instantánea hasta que termina `pg_dump`. Se comprueban PostgreSQL 16, UTF8, las tablas requeridas y el historial de Flyway. El archivo `SHA256SUMS` solo se genera después del control de adjuntos y de la lectura del índice de la copia. El operador debe conservar el manifiesto por un canal independiente y verificar su autenticidad antes de restaurar. Quien pudiera cambiar tanto los datos como el manifiesto local podría sustituir ambos.

| Archivo del corte | Uso |
| --- | --- |
| `gestor.dump` | Copia lógica personalizada de la base dedicada, con los datos y adjuntos. Contiene información reservada. |
| `contenido.toc` | Índice de objetos de la copia. Consérvelo con las mismas restricciones. |
| `inventario.tsv` | Historial de versiones y sumas de Flyway, recuentos y huellas por tabla, secuencias, conteos y bytes de adjuntos y discrepancias de huella. |
| `corte.utc`, `esquema`, `origen.sha256` | Hora del corte, esquema y huella del nombre de la base para rechazar su reutilización en el ensayo. |
| `SHA256SUMS` | Huellas de los seis archivos anteriores. |
| `control.log`, `volcado.ok` | Marcas operativas de la lectura y del volcado. No sustituyen la comprobación del manifiesto. |

## Restaurar únicamente en una base de ensayo

El DBA prepara en un entorno de ensayo sin tráfico una **base nueva y vacía** en PostgreSQL 16 UTF8, preferiblemente desde `template0`, con nombre distinto del origen. El nombre que figura en el servicio debe coincidir exactamente con el tercer argumento. Use un rol dedicado sin permisos sobre producción. Impida conexiones de la aplicación y de otros usuarios hasta terminar la revisión. Para un esquema de aplicación personalizado, permita que la restauración lo cree.

```sh
evidencia=/respaldos/gestor/ensayo-016-001
sh dtic/restaurar-ensayo.sh gestor_ensayo "$corte" gestor_ensayo_016 "$evidencia"
```

La restauración verifica primero las huellas de un conjunto fijo de archivos. Usa `pg_restore` para transmitir el SQL a una única sesión de `psql` sin escribir una segunda copia en texto plano. Dentro de la transacción comprueba el nombre de destino, su diferencia con el origen y la ausencia de objetos de usuario, bases reservadas, sesiones de clientes concurrentes, transacciones preparadas y objetos grandes. No utiliza comandos de borrado ni de creación de base. Los objetos se restauran bajo el rol de ensayo, sin reproducir propietarios, permisos ni tablespaces del origen.

**El ensayo se confirma cuando aparece la marca ENSAYO_OK y el script termina con código cero.** El inventario se vuelve a calcular y se exige igualdad byte a byte con el corte antes del COMMIT. Si el productor del SQL se interrumpe, no envía la confirmación. Si hay errores o una diferencia, la conexión se cierra sin confirmar la carga. Ante una pérdida de conexión durante la confirmación, mantenga aislado el destino y verifique su estado. Nunca reutilice una base parcialmente restaurada. El procedimiento deja `control.log`, `inventario.tsv`, `corte.sha256`, `ensayo.utc` y `SHA256SUMS` en el directorio de evidencia del ensayo correcto.

## Qué comprueba el inventario

El [control SQL](../dtic/inventario-respaldo.sql) compara el contenido de cada tabla ordinaria del esquema, incluidas cuentas, bitácora, estudios, candidaturas, conciliaciones, entregas, solicitudes CDP, controles de SIGEP II y las tablas del PAA, controles previos y salario mínimo presentes según la versión. Las filas se representan en el orden de sus columnas, con fechas normalizadas a UTC y valores binarios sustituidos por su SHA-256. La huella de tabla resume el conjunto ordenado de huellas de filas. Así se detectan modificaciones incluso cuando coincide el número de registros. Las secuencias se cotejan por nombre, último valor e indicador de uso. El inventario no imprime filas individuales ni archivos.

Además se recalcula la huella de cada PDF presupuestal, Word de estudio, soporte, documento de CDP, acto de aprobación del PAA y PDF de controles previos cuando existan las respectivas tablas. Para cada clase se informa cantidad, bytes y número de discrepancias frente a la huella almacenada. Cualquier discrepancia impide validar la copia. Una nueva columna binaria requiere ampliar el mapa de adjuntos del control SQL.

## Incidencias y continuación

- Si el destino ya tiene una tabla, aunque esté vacía, el control rechaza el ensayo. Verifique esta protección intentando repetir el ensayo en la base ya restaurada con otra ruta de evidencia. La marca esperada es `DESTINO_RECHAZADO`. No use este ensayo negativo contra producción.
- Un directorio incompleto o una huella distinta detienen el procedimiento. Preserve el corte original y verifique el medio de almacenamiento. Los mensajes de consola omiten el contenido del volcado y los detalles personales de errores SQL. Revise los controles de conexión y permisos con el DBA en el entorno restringido.
- Tras un ensayo satisfactorio, registre responsable, duración, volumen y resultado. Solo entonces continúe con el ensayo de actualización de la [guía DTIC](../dtic/README.md). Valide las migraciones, el arranque, los permisos, el acceso por área y los documentos con datos de prueba. La comparación del corte se realiza antes de migrar, porque una migración puede introducir tablas y datos nuevos.
- Para una reversión autorizada, preserve el estado actual, prepare otro destino vacío y concilie las operaciones posteriores al corte. Verifique por separado los propietarios, roles y permisos antes de habilitar el tráfico. La copia lógica no cubre recuperación continua a un punto en el tiempo, configuración del clúster, bases externas ni el contenido del paquete de la aplicación.
