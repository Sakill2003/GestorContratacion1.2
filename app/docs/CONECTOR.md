# Verificación de la extensión de SIGEP II

La consulta usa la sesión institucional que el operador de Talento Humano abre directamente en el portal. El Gestor no solicita credenciales de SIGEP II. La extensión necesita que el operador habilite la pestaña. Los ensayos que se describen aquí usan exclusivamente páginas y documentos ficticios.

**Consultar al habilitar** permite esperar durante cinco minutos a que el funcionario habilite la pestaña. La comprobación de disponibilidad no contiene el documento de identidad. Se cancela desde la vista o al abandonar el expediente. La autorización habilita una única búsqueda pendiente. En el ensayo de Chromium se comprueba que la consulta de disponibilidad no pulsa el botón de búsqueda y que al cerrar la pestaña deja de estar disponible.

## Pruebas de Node.js

Desde la raíz del proyecto, ejecute las pruebas del conector y del [preparador de la DTIC](../dtic/README.md). La verificación local se realizó con Node.js 24.14.0. Estas pruebas usan exclusivamente módulos incluidos en Node.js.

```sh
node --test pruebas/portal.test.cjs pruebas/sigep.test.cjs dtic/probar-sigep.mjs
```

Se verificaron **35 pruebas**. Las 14 de `portal.test.cjs` revisan los controles y la extracción. Las 17 de `sigep.test.cjs` prueban la comunicación completa del conector. Ambas utilizan `portal-ficticio.cjs`. Otras cuatro pruebas revisan la preparación de la extensión para un origen HTTPS exacto, con y sin puerto explícito, y el rechazo de orígenes ambiguos.

## Ensayo de la extensión instalada en un navegador

En la estación de ensayo se utilizó Chrome 159.0.8154.113 sin ventanas y `playwright-core` 1.66.1. Para repetir la prueba desde la raíz del proyecto, indique la carpeta de módulos de la estación y la ruta del ejecutable de Chromium o Chrome que admita las operaciones de depuración de extensiones. No debe proporcionar un perfil de usuario.

```sh
export NODE_PATH="/ruta/de/ensayo/node_modules"
export SIGEP_CHROMIUM="/ruta/al/ejecutable/de/Chrome"
node --test pruebas/sigep-chromium.cjs
```

El proceso crea y retira un perfil temporal por escenario. Bloquea la resolución de nombres y sirve todas las páginas desde la memoria del ensayo. Usa el protocolo de depuración del navegador para cargar la extensión y activar su icono. La extensión conserva el manifiesto y los permisos de distribución. El ensayo comprueba el flujo real de `activeTab`, `chrome.scripting`, `chrome.storage.session` y la mensajería entre el script de contenido y el trabajador de la extensión. No se sustituye el trabajador ni se le escribe una autorización artificial.

Los **tres escenarios** pasaron con la consulta habilitada. En cada caso se comprobó el rechazo antes de habilitar la pestaña y después de cerrarla, y la ausencia de respuesta en otro puerto.

| Copia cargada | Vista ficticia verificada |
|---|---|
| Copia local de `sigep/` | Formulario de consulta y dos apartados con carga diferida. El puerto local se obtiene de `origen.js`. |
| Preparador DTIC para `https://gestion.entidad.test` | Columnas ocultas al comienzo de la tabla y pestaña que contiene un botón con el mismo rótulo. |
| Preparador DTIC para `https://gestion.entidad.test:9443` | Rótulos «N.º de identificación», «Tipo de identificación» y opción «C.C.». |

El ensayo del navegador se ejecuta de forma explícita y requiere las herramientas indicadas. Las pruebas de Node.js se pueden repetir independientemente.

## Cobertura del simulador de Node.js

El simulador lee el manifiesto de la extensión y ejecuta los scripts originales en ámbitos separados de Node.js. Sustituye las API del navegador, el reloj y los controles de la página. La función que consulta la hoja de vida se copia al ámbito de la pestaña simulada para comprobar que funciona sin variables del operador.

| Etapa | Comprobación |
|---|---|
| Habilitar la pestaña | El operador abre Gestionar hoja de vida y pulsa el icono. La sesión de la extensión conserva el identificador de la pestaña, el origen y el vencimiento. Todavía no hay búsqueda. |
| Solicitud del Gestor | Solo la ventana principal del origen configurado inicia consultas. El operador verifica el remitente, la ventana y los parámetros. Rechaza una segunda consulta simultánea. |
| Buscar y abrir el detalle | La búsqueda conserva los ceros iniciales de la cédula. La extensión exige una coincidencia única con el tipo de documento correcto y comprueba nuevamente la identidad en el detalle. |
| Leer la hoja de vida | Valida las tablas visibles de formación y experiencia, incluidas las que aparecen después de pulsar un apartado. Comprueba el código SNIES, los indicadores de verificación y las funciones. |
| Devolver el resultado | El mensaje vuelve al origen configurado con la referencia de la solicitud. Los errores se comunican mediante códigos breves, sin incluir los datos de la persona. |

## Fallos que ahora cubren las pruebas

- Una demora de 1.550 milisegundos en la carga de los apartados superaba la espera fija anterior. El operador comprueba cada apartado solicitado hasta 22 veces, con intervalos de 450 milisegundos. Si se agota la espera, descarta el resultado incompleto. Una tabla con el indicador explícito de ausencia de registros puede quedar vacía.
- La habilitación de 15 minutos se vuelve a comprobar antes de cada paso y al devolver el resultado. El ensayo adelanta el reloj hasta el instante exacto del vencimiento y también durante una consulta. Simula una habilitación retirada, una pestaña cerrada y un cambio de origen entre la verificación y la ejecución.
- La prueba rechaza una lista de coincidencias con otras páginas disponibles. También distingue paginadores activos, inactivos y ocultos en las tablas de detalle.
- La extensión evita pulsar controles deshabilitados o que anuncian otra ventana. El ensayo comprueba que los controles de edición quedan intactos y que una desconexión no produce una lectura.
- La lectura alinea las columnas visibles aunque la página oculte campos internos. Una pestaña y su enlace se cuentan como una sola acción. Dos enlaces distintos con el mismo rótulo se consideran ambiguos.

## Homologación pendiente con la CNSC

Los ensayos cubren la extensión y su interfaz de mensajes. Las páginas de ensayo sustituyen al Gestor y al portal. La autenticación institucional, el navegador administrado de la entidad, la vista real, Angular, Spring Boot y PostgreSQL quedan fuera de estos ensayos.

1. **DTIC** prepara una copia para el origen HTTPS exacto del Gestor de ensayo y comprueba el esquema, el dominio y el puerto. Instala la copia autorizada en Chrome o Edge conforme a la política de la entidad. Registra la versión de la extensión y del navegador.
2. **Talento Humano** selecciona un expediente de prueba autorizado con su hoja de vida vigente. Inicia sesión únicamente en el portal oficial, abre **Gestionar hoja de vida**, pulsa el icono y verifica la marca **OK**. Mantiene la pestaña abierta y vuelve a **Documentos → TH_SIGEP → Consultar en SIGEP II**.
3. **El operador** contrasta la coincidencia única de cédula, el nombre, la cantidad de filas visibles, los títulos, los códigos SNIES, los períodos y las funciones con la fuente. Comprueba que la revisión se asocie al contrato correcto. Sigue la [guía de integración con el motor VRM](INTEGRACION-VRM.md) para cotejar los soportes y registrar la constancia.
4. **DTIC y Talento Humano** prueban el vencimiento de los 15 minutos, el cierre de la pestaña, una identidad discordante, resultados ambiguos y paginación pendiente. Verifican que el sistema preserve el cotejo pendiente ante una lectura incompleta o fallida.
5. **DTIC** documenta resultado, fecha, entorno y diferencias de rótulos o tiempos de carga sin incluir cédulas, credenciales, cookies ni capturas de datos personales. Si se detecta una diferencia, debe reproducirse en la página ficticia y volver a comprobarse antes de habilitar ese flujo.
