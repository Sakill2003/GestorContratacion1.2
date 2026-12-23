# Gestor Integral de Contratación CNSC
## Entrega 0.16.0 para aceptación de la DTIC · 22 de diciembre de 2026

La aplicación cubre la etapa precontractual de prestación de servicios desde el registro de las necesidades hasta la entrega del expediente al Grupo de Gestión Contractual y el registro de la referencia de SECOP II. Las decisiones de aprobación, expedición, firma y publicación corresponden a sus responsables. La ejecución y los pagos de la aplicación histórica quedan fuera de esta instalación.

**Contenido de la entrega.** El ZIP contiene el servidor ejecutable con la interfaz integrada, fuentes de Angular con PrimeNG y Spring Boot, catorce migraciones Flyway para PostgreSQL 16, los formatos, cinco originales presupuestales, dos extensiones independientes de navegador y las pruebas. La carpeta de aceptación no incluye la base ni las cuentas del piloto. DTIC crea sus propios accesos.

[Vea las cuatro pantallas del contratista](docs/Mis-documentos.pdf) y la [guía de solicitudes, correcciones y validación](docs/MIS-DOCUMENTOS.md). Las imágenes proceden de una prueba con datos ficticios.

Consulte [qué instalar por puesto](docs/ARQUITECTURA-TERMINALES.md), la [guía de controles](docs/CONTROLES-UI.md) y las [pantallas de ensayo](docs/Controles-0.16.0.pdf). El motor de VRM para contratos corre en Spring Boot. La extensión de redacción es opcional y se distribuye por separado de la de SIGEP II.

## Primera instalación

1. Confirme por un canal de confianza la huella SHA-256 del ZIP completo. Descomprima en un directorio nuevo y entre en `Gestor-CNSC-0.16.0`.
2. Desde esa carpeta ejecute los controles siguientes con JDK 21 y herramientas de sistema.

```sh
sha256sum --strict --quiet --check SHA256SUMS
sh dtic/gestor.sh paquete
```

3. Prepare un esquema dedicado en PostgreSQL 16 con UTF8 y un usuario de servicio de sistema sin privilegios. Siga la [guía de instalación](dtic/README.md) para desplegar en un directorio nuevo, configurar la conexión, entregar secretos al servicio y verificar el proxy HTTPS.
4. Cambie la clave temporal de administración y retire el secreto inicial. En **Accesos**, cree cuentas individuales por perfil. Registre un enlace activo por dependencia. La jefatura jurídica distribuye la revisión por área. El área crea el usuario de cada candidato desde **Documentos**.
5. Antes de actualizar una instalación existente, ejecute la [copia con ensayo de restauración](docs/RESPALDO.md) en otra base vacía. Verifique inventarios y conserve la versión anterior para reversión.

## Recorrido de aceptación con información ficticia

| Responsables | Acción | Evidencia esperada |
|---|---|---|
| Administración y área | Crear una cuenta individual, cambiar y recuperar la clave, comprobar el acceso a otra dependencia. | La sesión anterior pierde acceso y las fichas ajenas permanecen protegidas. |
| Enlace | Registrar una necesidad de personal, una financiera y una tecnológica. Hacer una carga excepcional con [archivo de prueba](pruebas/avance.xlsx). | Vista previa, control de duplicados y exportación del [F-GF-004](docs/EXPORTACION.md) con fórmulas y hoja de control. |
| Administración | Registrar la norma y el salario mínimo de la vigencia en Honorarios. | El contrato muestra el umbral y la versión utilizada. |
| Área y OAJ | Adjuntar precios o justificar la excepción, aportar estudio de mercado y verificar la causal de Sala Plena. | Cuando aplica se exigen ficha, certificación de Relatoría y memorando 03 validado. Sustituir el estudio de mercado obliga a repetir la validación. |
| Área y OAJ | Preparar un [estudio previo](docs/FORMATO-EP.md), comparar el objeto con el período anterior y solicitar revisión. | La devolución permite corregir. El visto bueno queda vinculado a la revisión del Word. |
| Candidato y área | Abrir la cuenta del candidato y aportar los PDF uno a uno. | Solo aparecen sus requisitos. Los documentos que lo exigen pasan por control de firma. |
| Área, candidato y OAJ | [Solicitar un documento, observarlo y corregirlo](docs/MIS-DOCUMENTOS.md). | Se rechaza el mismo PDF observado. Quedan las versiones, motivos y respuestas. La entrega se bloquea hasta que Jurídica valide el soporte adicional. |
| Talento Humano y Secretaría General | Cotejar [VRM y SIGEP II](docs/INTEGRACION-VRM.md), revisar experiencia y tramitar idoneidad. | Evidencia de la revisión y proyecto para la firma del secretario general. Un nuevo soporte exige revisar la vigencia de los controles correspondientes. |
| Planeación y Apoyo Corporativo | Cerrar las doce dependencias, ajustar las imputaciones y comprobar los cuatro actos de la vigencia. | Una diferencia de un peso impide conciliar. Los dos avales generan el [corte técnico del PAA](docs/PAA.md). Debe registrarse el soporte de aprobación de la versión vigente. Sin ese registro o sin línea financiada para la necesidad se bloquean el CDP y la entrega. |
| Área, OAJ, OAP y DAC | Comparar el escenario de 2027 incompleto con el ejercicio histórico de 2026. | [CDP](docs/CDP.md) bloqueado mientras falten actos o conformidades. Tras los controles se genera la solicitud y se adjuntan los documentos expedidos. |
| Grupo de Gestión Contractual | Consultar los faltantes, completar la carpeta y descargarla. Registrar una referencia ficticia y corregirla. | [Índice y versiones](docs/ENTREGA.md) conservados. No se publica en SECOP II desde la aplicación. |
| DTIC | Ejecutar la [batería de pruebas](docs/PRUEBAS.md), ensayar la reversión y confirmar permisos del servidor. | Inventarios coincidentes, sesiones seguras y trazabilidad de la instalación. |

## Condiciones para habilitar el uso institucional

- **DTIC** comprueba la instalación de destino, el proxy HTTPS, los perfiles, el control de archivos aportados, el respaldo protegido y la capacidad con la concurrencia prevista. Defina la retención y el control de acceso a los expedientes. Los usuarios institucionales deben recibir claves individuales por canal privado.
- **DTIC y Talento Humano** prueban la [extensión](docs/CONECTOR.md) en el navegador administrado con un operador autorizado. En los ensayos locales se usaron pantallas ficticias. La consulta requiere una sesión institucional activa. El servidor no recibe la contraseña de SIGEP II. Validar los criterios de experiencia de los perfiles 2B y 3D y los hitos profesionales antes de su uso decisorio.
- **DTIC y OAJ** validan el servicio autorizado de [IA para los estudios](docs/IA-ESTUDIOS.md) con un caso ficticio. Si no se configura un servicio automático se admite el intercambio manual declarado y supervisado. El cambio de redacción del objeto requiere sustento de fondo y revisión jurídica.
- **OAP y DAC** revisan las partidas frente a los documentos y los saldos vigentes. Los originales de 2026 describen un corte inicial histórico. Para 2027 se ha incorporado el acto nacional inicial. Quedan por cargar y cotejar el decreto de liquidación con su anexo y las resoluciones de adopción y desagregación de la entidad. El sistema permite planear durante esa espera.

## Material para la recepción

[Guía funcional](docs/OPERACION.md) · [Evidencias](docs/PRUEBAS.md) · [Componentes Java y npm](dtic/COMPONENTES.tsv) · [Inventario de originales](dtic/fuentes.sha256) · [Configuración de referencia](dtic/gestor.env.ejemplo)

Los informes de ensayo corresponden a equipos de desarrollo. La conformidad de producción se registra por la entidad tras la validación de su infraestructura. No se incluyen usuarios, contraseñas, archivos de configuración privada ni el registro de los candidatos de prueba.


## Observación sobre el entorno de compilación

Al reconstruir Angular, npm emitió un aviso de obsolescencia para `glob@13.0.7`, dependencia indirecta de Angular CLI mediante `pacote`. Está registrada en el archivo de bloqueo de la estación de construcción. El instalador del servidor no instala Node.js ni la carpeta `node_modules`. Revise la actualización compatible de la cadena de Angular CLI en el control de dependencias de DTIC. El inventario suministrado permite identificar versiones y huellas.
