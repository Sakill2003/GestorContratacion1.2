# Gestor Integral de Contratación CNSC · Piloto 0.16.0

**Etapa precontractual y conciliación presupuestal** | 22 de diciembre de 2026 | Entrega para aceptación técnica

Permite preparar el Plan Anual de Adquisiciones desde la identificación de necesidades. El reporte de cada área, la priorización de fichas, la conciliación OAP y DAC y la aprobación del PAA son decisiones distintas. El Gestor guarda una versión consolidada al completar los dos avales y permite registrar por separado el PDF que acredita la aprobación institucional. En paralelo, cada contrato tiene estudios previos, soportes, evaluación y certificado de idoneidad. Para tramitar la solicitud del CDP se requiere el PAA aprobado con la necesidad financiada y el visto bueno vigente de los controles previos. Jurídica recibe la carpeta completa para crear el proceso en SECOP II y puede registrar su referencia. El Gestor prepara proyectos para revisión y conserva los archivos firmados que se aporten.

## Novedades de esta versión

- [Cuatro controles por contrato](docs/CONTROLES-UI.md) sobre PAA, precios, mercado y autorización de Sala Plena. La migración V14 conserva el salario mínimo de cada vigencia y el historial de las evidencias.
- [Guía por puesto de trabajo](docs/ARQUITECTURA-TERMINALES.md) para separar la consulta automática de SIGEP II, el cálculo VRM en Java y la IA opcional del equipo de redacción. El paquete se entrega sin modelo ni proveedor de IA configurado.
- [Pantallas del ensayo](docs/Controles-0.16.0.pdf) con contratos ficticios.

## Otras funciones disponibles

- [Mis documentos](docs/MIS-DOCUMENTOS.md) reúne solicitudes y correcciones por contrato. El área y Jurídica pueden indicar qué debe ajustarse. Cada respuesta se conserva con su versión.

- [Ingreso y recuperación](docs/OPERACION.md) con revocación de sesiones previas y selección de la vigencia del candidato.
- [Carpeta de Jurídica](docs/ENTREGA.md) con índice histórico, documentos no aplicables y corrección de referencias de SECOP II.
- [Copia y recuperación](docs/RESPALDO.md) en una base de ensayo y [control de aceptación para DTIC](LEAME-DTIC.md).


- [F-GF-004 por dependencia](docs/EXPORTACION.md) con importes, fórmulas y hoja de control.
- [Cierre y versiones del PAA](docs/PAA.md) con soporte documental, vigencias futuras por línea y archivo de las revisiones anteriores.
- [Verificaciones del numeral 4](docs/IA-ESTUDIOS.md) y [prueba del puente de consulta](docs/CONECTOR.md).

## Componentes

- Angular 21.2 y PrimeNG 21.1.10 en `frontend`. La compilación se integra al servidor en el JAR.
- Java 21, Spring Boot 3.5.16, Spring Security, JDBC, Flyway y Apache POI en `backend`. PostgreSQL 16 conserva las fichas, valores, usuarios, versiones, actos PDF, conformidades y cierres.
- [Estudio previo por contrato](docs/FORMATO-EP.md), [asistencia con IA](docs/IA-ESTUDIOS.md), [soportes y firmas](docs/SOPORTES.md), [verificación con el motor VRM y SIGEP II](docs/INTEGRACION-VRM.md), [evaluación de experiencia](docs/FORMATO-EVALUACION.md), [certificado](docs/CERTIFICADO.md) y [disponibilidad presupuestal](docs/CDP.md).
- [Operación](docs/OPERACION.md), [cotejo 2026](docs/COTEJO.md), [honorarios](docs/HONORARIOS.md), [generación de proyectos](docs/PROYECTOS.md) y [pruebas](docs/PRUEBAS.md).
- El [motor de verificación](docs/INTEGRACION-VRM.md) está integrado en Java y usa los [mínimos por tipo de experiencia](docs/MINIMOS.md). Los registros de revisión se conservan en PostgreSQL.
- La interfaz de contratación y pagos de la versión 0.9.1 sigue disponible por separado. El intercambio opcional de la propuesta de PAA en JSON es unidireccional. Los módulos del cliente anterior no se instalan en el servidor de la DTIC.

## Primer arranque para la DTIC

**Consulte la [guía de instalación, actualización y reversión](dtic/README.md)**. Se distribuyen el JAR con interfaz Angular compilada, el catálogo público de programas SNIES, las migraciones de PostgreSQL y un conjunto de cinco fuentes presupuestales. Para ejecutar el servicio bastan JDK 21 y PostgreSQL 16. El perfil de instalación de ejemplo utiliza Linux y un proxy de la entidad. La compilación de fuentes y la preparación de la extensión requieren Node.js en la estación de construcción.

El paquete completo incluye `gestor.jar`, `fuentes`, código, pruebas, documentos y un inventario SHA-256. Excluye cuentas, secretos, bases del Mac y datos de necesidades. El ZIP reducido de código requiere compilar y disponer de los PDF antes de iniciar por primera vez. Los archivos de prueba son ficticios. Conserve la carpeta `fuentes` fuera de la raíz pública del servidor.

1. Verifique el inventario desde la raíz del paquete completo con `shasum -a 256 -c SHA256SUMS` o su equivalente. Prepare una base UTF-8 dedicada en PostgreSQL 16. El usuario debe poder crear y modificar las tablas, índices, funciones y disparadores de la aplicación en su esquema. Las migraciones de Flyway se ejecutan al iniciar. No reutilice la base del piloto anterior.
2. Configure las variables de entorno del servicio. Entregue los secretos por el administrador de secretos de la entidad. Para ensayar fuera de producción utilice una base aislada y datos ficticios.
3. Ejecute `java -Xmx1024m -jar gestor.jar` desde la raíz de la distribución, con una carpeta temporal privada y espacio suficiente para los PDF. En la primera apertura verifique los cuatro actos de 2026 y el de 2027. La carga inicial verifica la huella de cada PDF y lo almacena en PostgreSQL. Si faltan originales durante esa apertura, el expediente quedará pendiente de adjuntar y cotejar los documentos en la aplicación.
4. Ingrese como `admin`, cambie la clave temporal y retire el secreto de arranque. Cree cuentas personales para las dependencias y perfiles separados para OAP y DAC. Solo el entorno de demostración de la Mac trae identidades ficticias.
5. En un despliegue institucional, servir por HTTPS con un proxy de la entidad, proteger los secretos y las copias, limitar y revisar adjuntos, verificar la política de bloqueo y la caducidad de sesiones. Antes del uso con datos reales, probar la restauración, concurrencia, cargas PDF grandes, accesibilidad, gestión de incidentes y controles de la DTIC. El servidor recibe hasta 140 MB por PDF presupuestal, 15 MiB por soporte de contrato y 5 MB por avance XLSX. La verificación de cabecera, cierre y huella de PDF requiere complementarse con los controles institucionales de archivos.

| Variable | Uso |
|---|---|
| GESTOR_IA_URL, GESTOR_IA_MODELO, GESTOR_IA_CLAVE | Servicio autorizado de asistencia al estudio. Sin configurar en el piloto local. |
| GESTOR_BD | URL JDBC de PostgreSQL. Por defecto `jdbc:postgresql://127.0.0.1:5432/gestor` |
| GESTOR_USUARIO, GESTOR_CLAVE | Credenciales de la aplicación en la base de datos |
| GESTOR_ADMIN_INICIAL | Secreto temporal aleatorio de 12 caracteres como mínimo y 72 bytes como máximo. Solo se emplea si aún falta el administrador |
| GESTOR_FUENTES | Ruta absoluta a la carpeta de originales por vigencia. El valor predeterminado es `./fuentes` |
| GESTOR_DIRECCION, GESTOR_PUERTO | Por defecto 127.0.0.1 y 8080 |
| GESTOR_HTTPS | Deje `true` para cookies seguras. El valor `false` se reserva al ensayo HTTP en la interfaz local |

## Compilación reproducible desde las fuentes

Use JDK 21, Maven 3.9 y Node.js 24 con npm. Desde la raíz del proyecto ejecute en este orden los siguientes comandos.

```sh
(cd frontend && npm ci && npm run build)
(cd backend && mvn -Dplantilla.fgf004="$PWD/../pruebas/F-GF-004-V4.xlsx" clean package)
java -Xmx1024m -jar backend/target/gestor-0.16.0.jar
```

Configure las variables antes del último comando. Los nombres y las huellas de los PDF se pueden consultar en `backend/src/main/resources/presupuesto2026.json` y `presupuesto2027.json`. Para desarrollo la interfaz dispone de `npm start` y un proxy local. El historial de ajustes debe conservarse. Haga un respaldo de la base y las fuentes antes de actualizar una instalación.

## Corte y alcance financiero

El expediente de 2026 reconstruye el presupuesto inicial de la sección 3801 al 2 de enero. Las correcciones y los movimientos posteriores exigen revisión con SIIF Nación. Para 2027 se incluye el [Decreto 1599 de 2026, pp. 8 y 48](https://www.minhacienda.gov.co/documents/1122143/3621988/DECRETO%2BNo.%2B1599%2BDEL%2B22%2BDE%2BOCTUBRE%2BDE%2B2026.pdf/02d53966-8401-2516-d1b5-66261d94441c?download=true&t=1792769936527&version=1.0#page=48) por $179.469.072.766. Están pendientes el decreto de liquidación con anexo y las dos resoluciones de la entidad. La aplicación permite continuar la planeación mientras esos documentos llegan. Las partidas de nuevas vigencias se transcriben y cotejan con los PDF. El sistema calcula los cruces y los saldos a partir de ese registro. No hay conexión con SIIF, SECOP ni un servicio de publicación.
