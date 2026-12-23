# Registro de pruebas del Gestor 0.16.0

**22 de diciembre de 2026 · Entorno aislado de desarrollo y aceptación técnica**

Pasaron 213 pruebas del servidor en 24 clases, 45 pruebas de Node.js y 4 pruebas con extensiones instaladas en Chrome. Las tres ejecuciones suman 262 casos sin fallos ni omisiones. Las verificaciones adicionales de navegador, instalación, actualización y recuperación se registran aparte.

| Comprobación | Resultado y evidencia |
|---|---|
| Spring Boot y PostgreSQL 16.16 | [213 pruebas con JDK 21](verificacion/java.txt), incluidas las transacciones de CDP y la carpeta del contrato. |
| Dos extensiones | [45 casos de Node.js](verificacion/extension.txt) con mensajes, permisos, preparación del origen, extracción y controles de la consulta de IA. |
| Chrome 159 | [Cuatro pruebas de extensión](verificacion/navegador-extension.txt). Tres orígenes de ensayo de SIGEP II y un modelo de IA simulado. La comprobación de disponibilidad no ejecuta una búsqueda. |
| Angular y PrimeNG | [Recorrido de diez cuentas](verificacion/recorrido.txt) con expedientes ficticios, incluidos el [contratista](Mis-documentos.pdf) y los [controles previos](Controles-0.16.0.pdf). También se revisó la presentación a 390 píxeles. |
| Primera instalación | [Arranque en una base vacía](verificacion/primer-arranque.txt) con 14 migraciones, una cuenta de administración, 12 dependencias, 5 originales, cero necesidades y cero salarios preasignados. El proxy local de ensayo usó un certificado temporal. Se verificaron HTTPS y atributos de sesión. |
| Actualización | [Copia aislada de 0.15.0](verificacion/migracion.txt). Las huellas de las 25 tablas anteriores coincidieron al pasar de V13 a V14. Se excluyó el historial de migraciones de la comparación. Se crearon las dos tablas de controles y salarios. |
| Restauración | [Resultados de copia y recuperación](verificacion/restauracion.txt) en PostgreSQL 16.16. Coincidieron el inventario de 28 tablas, las secuencias y seis clases de adjuntos. El segundo intento sobre la base ocupada fue rechazado. |

## Qué se verificó en el flujo

- Sin aprobación institucional del PAA, o con una necesidad excluida de su distribución, se bloquean el detalle y la solicitud del CDP. Con fondos se ejercitaron la reserva por contrato, el límite de saldo, la solicitud firmada y el registro del certificado expedido.
- Se exigieron evidencias por fuente de precios y un estudio de mercado incluso con excepción justificada. Se probó la devolución motivada y la pérdida de vigencia de una validación al sustituir el estudio. Se ejercitó el bloqueo de entrega y su efecto sobre la disponibilidad del CDP.
- Se probaron el umbral de Sala Plena, la modificación de la norma salarial, la causal especial, la ficha, la certificación y la validación del memorando 03.
- El candidato recibió una solicitud, presentó un PDF de ensayo vencido, vio la observación y entregó la versión corregida. Jurídica pudo revisar el historial y validar la respuesta.
- La consulta individual de SIGEP II permitió cancelar la espera y ejecutar una sola búsqueda al habilitar la pestaña. Se usaron pantallas y registros simulados. El motor Java se ejercitó con el perfil 3D y el formato F-GC-007.
- El intercambio de IA local se probó con una aplicación y una respuesta de modelo simuladas. El expediente y sus anexos no se enviaron a servicios externos.

## Cómo repetir las pruebas

Compile primero [Angular y el servidor](../README.md). Configure en la estación de ensayo una base exclusiva y desechable de PostgreSQL 16, con las variables de conexión, el secreto temporal de arranque, la carpeta de fuentes y la conexión de prueba descritos en la [guía técnica](../dtic/README.md). Con las dependencias disponibles, ejecute los comandos desde la raíz del paquete. Para las pruebas de navegador se requieren Playwright Core y un Chrome de ensayo, según las guías de [SIGEP II](CONECTOR.md) e [IA local](IA-ESTUDIOS.md).

```sh
(cd frontend && npm ci && npm run build)
(cd backend && mvn -Dplantilla.fgf004="$PWD/../pruebas/F-GF-004-V4.xlsx" -Densayo.pg=si clean package)
node --test pruebas/*.test.cjs dtic/probar-sigep.mjs
node --test --test-concurrency=1 pruebas/sigep-chromium.cjs pruebas/ia-terminal-chromium.cjs
```

Para el ensayo por rol use el [recorrido de aceptación](../LEAME-DTIC.md). Para la recuperación use una [base vacía e independiente](RESPALDO.md).

## Pendiente de aceptación institucional

La compatibilidad con el portal de SIGEP II bajo el rol institucional, el proveedor de IA que elija la DTIC, la revisión de perfiles por Talento Humano y la validación del servidor institucional requieren ensayos de la entidad. Las pantallas ficticias no acreditan una consulta real ni una decisión sobre la idoneidad de una persona. La vigencia 2027 sigue en planeación hasta completar y conciliar los actos presupuestales y registrar la aprobación del PAA.

## Desglose del servidor

| Clase | Casos |
|---|---:|
| AccesosTest | 3 |
| CalculoTest | 17 |
| CdpTest | 6 |
| CertificadoTest | 6 |
| ClasificadorCpsTest | 7 |
| ControlesPreviosTest | 6 |
| CorreccionesTest | 6 |
| CuadreTest | 33 |
| DisponibilidadTest | 2 |
| ExportacionNecesidadesTest | 2 |
| FlujoCdpTest | 5 |
| FlujoEstudioTest | 3 |
| FlujoSoportesTest | 7 |
| FormatoCdpTest | 6 |
| FormatoEstudioTest | 10 |
| FormatoExperienciaTest | 5 |
| FormatoNecesidadesTest | 4 |
| IaEstudioTest | 34 |
| LibroTest | 8 |
| ListaSoportesTest | 19 |
| MotorCpsTest | 4 |
| PlanAnualTest | 5 |
| ProyectosTest | 8 |
| VrmSigepTest | 7 |
