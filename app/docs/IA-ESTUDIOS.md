# Asistencia con IA para los estudios previos

## Qué hace el enlace de la dependencia

El servicio propone el objeto y las obligaciones específicas del numeral 4 del F-GC-003 V14 por contrato. El formato de contratación directa entregado en el ZIP pide un objeto preciso, obligaciones con verbo en infinitivo y separación de las obligaciones comunes.

1. Registre la necesidad, el alcance y los productos verificables. Si hay antecedente, copie el objeto anterior, incluya las obligaciones disponibles y explique con hechos qué cambia en el alcance o en el resultado. Si es una necesidad nueva, documente la consulta que sustentó esa conclusión.
2. Guarde el borrador. Retire nombres, identificaciones, contactos, datos personales, claves y contenido reservado de los campos de la consulta. Después de revisar los datos, elija **Proponer con IA** si la DTIC configuró el servicio central o pulse **Preparar consulta** para usar la IA del equipo o el intercambio manual.
3. Contraste la propuesta con los documentos fuente. Verifique qué producto cubría el contrato anterior y qué producto se exige ahora. Si sigue existiendo la misma necesidad, expóngala a Jurídica. Una variación de vocabulario o del año no explica un cambio de fondo.
4. Compruebe que cada obligación sea específica, verificable, comience por un infinitivo y corresponda al objeto. Revise las alertas y la forma real en que se ejecutaría la contratación. El análisis de la IA es un insumo para la dependencia y la Oficina Asesora Jurídica.

La comparación anual responde a la regla de negocio solicitada para el piloto. El texto del objeto por sí solo no establece ni descarta un contrato realidad. Deben examinarse la ejecución, la autonomía y los posibles indicios de subordinación según la [Circular Externa 03 de 2023 de la ANDJE, apartados III y IV](https://www.cancilleria.gov.co/sites/default/files/Normograma/docs/circular_andje_0003_2023.htm). El cotejo de contratos vigentes con el mismo objeto y los formatos F-GC-008 y F-GC-010 se tramitan por separado.

## Elegir la vía de trabajo del numeral 4

La versión 0.16.0 permite instalar el Gestor en una red sin proveedor de IA. La DTIC habilita por separado cada vía autorizada. El enlace necesita una propuesta de IA validada para pasar a revisión formal. Puede preparar y guardar borradores antes de disponer de ese servicio.

| Vía | Qué habilita la DTIC | Qué hace el enlace |
|---|---|---|
| Equipo del enlace | Extensión independiente y un servicio local autorizado en el equipo que redacta el estudio | Revisa la consulta, da permiso para una sola generación y examina la propuesta antes de incorporarla. |
| Herramienta externa | Acceso a una herramienta aprobada, sin necesidad de extensión | Copia la consulta y pega el JSON de respuesta en el Gestor. |
| Servicio central opcional | Configuración de `GESTOR_IA_*` en Spring Boot | Usa **Proponer con IA** después de revisar el contenido del borrador. |

La aplicación no instala modelos, inicia sesiones de terceros ni elige una IA personal. Talento Humano puede operar el [motor de VRM y la consulta de SIGEP II](INTEGRACION-VRM.md) independientemente de esta extensión. El acceso a SIGEP II, la verificación de requisitos, los controles presupuestales y las decisiones de aprobación quedan fuera del conector de redacción.

## IA en el equipo del enlace

### Instalación por la DTIC

1. En un equipo aprobado para redacción, prepare un servicio local compatible con Chat Completions. El conector utiliza únicamente `http://127.0.0.1:11434/v1/chat/completions`. El modelo debe estar instalado y disponible localmente. El servicio debe escuchar únicamente en la interfaz de bucle local. Impida la salida a proveedores externos, la descarga automática y el registro de los textos según la política institucional. Compruebe el modo de operación real del modelo antes de usar datos de trabajo. La dirección local identifica el primer destino, pero por sí sola no garantiza dónde procesa los textos el servicio.
2. Compruebe las huellas de la distribución. En la estación de preparación, use Node.js 24 desde la raíz de la distribución. Sustituya el dominio y el identificador de ejemplo por el origen exacto del Gestor y el modelo aprobado. Use una carpeta de salida nueva.

```sh
node dtic/preparar-ia.mjs https://gestor.entidad.test modelo-local:1b ./extension-ia-dtic
```

3. Instale el contenido de la nueva carpeta de acuerdo con las políticas de extensiones del navegador administrado. La carpeta original `ia-terminal/` carece de permisos y de origen asociado. La salida de preparación fija un solo dominio, esquema y puerto. Para el piloto aislado se admite únicamente `http://127.0.0.1:18763` como excepción a HTTPS. La ruta, las credenciales en la dirección y los comodines se rechazan.
4. Revise la configuración del servicio. Si aplica una restricción de orígenes, admita solo el identificador de la extensión administrada. No desactive controles del navegador. El servicio local debe admitir el cuerpo JSON indicado más abajo sin claves del usuario, redirecciones ni herramientas. Para un servicio que exija autenticación institucional, utilice la configuración central aprobada en vez de almacenar secretos en la extensión.
5. Fije el icono **CNSC · IA de este equipo** en la barra del navegador y recargue la pestaña del Gestor. Ensaye con datos ficticios. Para retirar esta conexión, deshabilite la extensión y recargue la pestaña. El servicio local se administra de forma independiente.

### Flujo del enlace

1. Con el borrador guardado abra **Objeto y obligaciones** y pulse **Preparar consulta**. El registro en Spring Boot identifica al enlace y a la revisión. Preparar el texto no lo envía al modelo.
2. Abra el icono **CNSC · IA de este equipo**. El panel mostrará el modelo y el contenido que se transmitirá. Si encuentra información personal, reservada o ajena al contrato, cierre el panel y corrija la ficha antes de continuar.
3. Marque la autorización y pulse **Generar propuesta**. Mantenga abierto el panel. Cada consulta requiere una autorización nueva. **Cancelar** interrumpe la espera. Si ya se transmitió el texto, el procesamiento iniciado depende del servicio local.
4. Cierre el panel una vez que informe que la propuesta está disponible. Revise la vista previa en la ficha, contraste los cambios con el antecedente y compruebe las alertas. Si está conforme, confirme la declaración y pulse **Incorporar propuesta**. La versión guardada solo cambia cuando el servidor acepta la operación.
5. Una ficha modificada, un cambio de revisión o una respuesta escrita en el intervalo impiden sustituir el trabajo por la propuesta recibida. Si hubo un error, conserve el borrador y vuelva a preparar la consulta cuando corresponda. No hay reenvíos automáticos.

### Datos y controles

El panel consulta el campo de trabajo del numeral 4 en la pestaña activa. El enlace entre la extensión y la ficha comprueba la ventana principal, el origen exacto, el identificador del complemento y la página de autorización. La integración no lee el portapapeles, los documentos adjuntos, las credenciales, otras pestañas ni los datos de SIGEP. No tiene acceso general de lectura del historial del navegador. El permiso de red cubre el host local. La política del complemento restringe la conexión al puerto 11434 y el código fija la ruta.

El cuerpo HTTP contiene el modelo, las reglas del numeral 4, los once campos filtrados de la ficha, `stream=false` y `response_format.type=json_object`. La respuesta debe indicar exactamente el modelo configurado, una sola opción de asistente y `finish_reason=stop`. Su contenido es el objeto de cinco propiedades especificado para el servicio central. El panel limita la espera a 45 segundos y el cuerpo HTTP a 128 KiB. Descarta llamadas a herramientas y claves de contenido duplicadas o adicionales.

El sello de revisión permanece en el navegador. El adaptador lo incorpora al resultado de la consulta aprobada junto con el rótulo `Equipo / nombre-del-modelo`. Envía esa propuesta al campo de trabajo de la misma ficha. El control de procedencia se registra como **Declarado** y se aplican las comprobaciones del intercambio manual. El rótulo identifica el modelo que el enlace declara haber usado. No constituye una certificación digital del proveedor.

La extensión tiene una única finalidad habilitada. Una futura asistencia para otra parte del flujo debe definir los campos admitidos, la revisión del expediente, el perfil autorizado y un validador propio del servidor. No habilite un lector general de pantallas ni pase al modelo la historia laboral, los PDF del candidato o decisiones sobre la idoneidad.

### Pruebas de la extensión

Desde la raíz de la distribución ejecute las pruebas con Node.js 24.

```sh
node --test pruebas/ia-terminal.test.cjs
```

Para el ensayo opcional del panel, use una estación con `playwright-core`, un ejecutable Chromium compatible con la carga de extensiones por CDP y un perfil temporal. Ejecute lo siguiente con la ruta local correspondiente.

```sh
IA_CHROMIUM="/ruta/al/navegador" node --test pruebas/ia-terminal-chromium.cjs
```

El ensayo del panel usa la extensión generada, una página ficticia y una respuesta interceptada en memoria. Comprueba el rechazo de otro puerto, la ausencia de generación antes de autorizar, el envío de la ficha filtrada y la llegada de la propuesta al formulario sin marcar la declaración. La integración con el modelo real, los equipos y las políticas de la entidad requiere un ensayo de aceptación independiente.

## Intercambio manual con una herramienta autorizada

Esta vía funciona sin instalar un modelo en el equipo y sin configurar una conexión de la aplicación con un proveedor. La aplicación prepara texto y valida una respuesta en el servidor de la entidad. El enlace decide qué herramienta autorizada utiliza y realiza la transferencia.

1. Prepare la consulta sobre la ficha guardada del contrato. Revise el texto completo antes de copiarlo. Si contiene información que deba retirarse, corrija la ficha, guarde la nueva revisión y prepare otra consulta.
2. Copie el texto en la herramienta autorizada. Mantenga la consulta y la respuesta en el expediente de trabajo correspondiente. No adjunte el documento íntegro ni las evidencias de otros contratos.
3. Compruebe que el nombre del modelo corresponde al que muestra la herramienta. Pegue únicamente un objeto JSON, sin títulos, comillas externas ni bloques de código. Debe tener exactamente siete propiedades. Las primeras seis son textos, llamados `sello`, `modelo`, `objeto`, `obligaciones`, `analisis` y `alertas`. La séptima, `diferenciaSustancial`, es un booleano. Las obligaciones se separan con `\n` dentro de la cadena. Si existe un antecedente se requiere que el análisis sustente una diferencia de fondo y que el booleano sea `true`.
4. Confirme la declaración de procedencia y pulse **Incorporar propuesta**. El servidor exige que el mismo enlace haya preparado la consulta sobre esa revisión y envíe `declarada: true` con la respuesta. Confronte la propuesta con la ficha y el contrato anterior. El sistema rechaza un sello de otra revisión y aplica los mismos filtros de textos y cotejo que al servicio conectado. Si cambió la ficha, prepare una nueva consulta. No sustituya el sello en una respuesta antigua.

El identificador **Declarado · nombre del modelo** indica que el enlace declaró la procedencia de la respuesta. El sello solo vincula el texto con el contrato y la revisión de la ficha. Por sí solo no demuestra que el proveedor o la IA hayan emitido la respuesta, ni certifica su contenido.

## Lectura del cotejo local

El servidor compara los textos sin enviarlos al proveedor. Normaliza mayúsculas, tildes, puntuación, espacios y años. También contrasta conjuntos de palabras distintas, excluyendo conectores y expresiones frecuentes como «prestar servicios profesionales». Así señala como repetido un cambio limitado al año, al orden de los términos o a algunas fórmulas genéricas. Cuando falta un objeto, el detalle advierte que el cotejo está pendiente.

El porcentaje se calcula como el doble del número de términos comunes dividido por la suma de los tamaños de ambos conjuntos, expresado en porcentaje entero. El 80 % activa una alerta orientativa de semejanza. Ese umbral es técnico y puede producir falsos positivos o pasar por alto paráfrasis. Una coincidencia baja también exige examen humano. La comparación de las obligaciones ayuda a detectar continuidad aunque cambie el objeto.

Si el modelo advierte que carece de fundamento para distinguir los objetos, o propone un texto que el cotejo identifica como repetido, el servicio detiene esa propuesta. El área debe revisar los hechos. La IA carece de autoridad para dar un visto bueno.

## Qué ocurre al corregir el estudio o cargar un Word

Un borrador puede incluir una transcripción manual o un Word de trabajo. Para generar el Word desde el Gestor, enviar a Jurídica y registrar el visto bueno, el servidor verifica la propuesta de IA contra el historial del contrato. Ignora los indicadores de uso de IA enviados al guardar la ficha. El cambio de la necesidad vinculada, el perfil, los antecedentes, el alcance, la justificación o los entregables exige preparar otra propuesta. Cada nueva propuesta deja el adjunto anterior en el historial de su versión.

El enlace puede corregir el texto de la propuesta y adjuntar el F-GC-003 del contrato. El sistema relee el objeto y las obligaciones específicas del Word. Si sustituyen el texto guardado, identifica los campos que cambiaron y muestra los valores anteriores. Conserva por separado la propuesta inicial, su modelo y el análisis original. Para advertir cambios entre revisiones ignora el espaciado y conserva las cifras, los años y la puntuación. El porcentaje de similitud anual se calcula por separado.

- Si cambia el numeral 4 frente a la propuesta, el enlace explica la corrección antes de enviar. Jurídica contrasta el Word, los antecedentes y la explicación del área y documenta su análisis para dar el visto bueno. Si la nueva redacción corresponde a otro alcance, debe corregirse el insumo y repetirse la asistencia de IA.
- El objeto que reproduce el antecedente declarado bloquea el envío y el visto bueno aunque haya una nota. Tanto al enviar como al aprobar se comprueba la huella del Word y se vuelve a extraer el numeral 4 para cotejarlo con la versión registrada.
- El sistema busca también similitudes altas en los estudios con visto bueno vigente del año anterior de la misma dependencia, incluso si el enlace marcó **Sin contrato anterior**. Si encuentra una coincidencia adicional o detecta una transcripción diferente para la referencia seleccionada, el área y Jurídica deben explicar su comprobación. El estudio previo puede diferir del contrato firmado. Confirme la referencia, el contenido definitivo y las diferencias reales en los documentos fuente.
- Jurídica registra su análisis si el objeto declarado o las obligaciones finales muestran similitud alta frente al antecedente. Puede devolver el documento con observaciones sin otorgar el visto bueno. El control local no consulta SECOP II ni identifica automáticamente contratos ausentes del Gestor.

## Configuración del servicio central opcional

Por defecto el proveedor queda desactivado. El servicio lee la configuración al iniciar Spring Boot. La disponibilidad indica que se configuró un destino admisible. La conectividad se comprueba al solicitar una propuesta.

| Variable del servidor | Valor |
|---|---|
| GESTOR_IA_URL | URL completa del servicio compatible con Chat Completions. Se admite HTTPS y, solo para 127.0.0.1, localhost o [::1], HTTP. Se excluyen credenciales en la URL, parámetros de consulta, fragmentos y redirecciones. |
| GESTOR_IA_MODELO | Identificador del modelo autorizado que admita español y respuesta JSON. |
| GESTOR_IA_CLAVE | Secreto Bearer administrado en el servidor. Puede omitirse si el modelo se ejecuta en la misma máquina. |

El proveedor recibe una consulta sin herramientas ni archivos. Los campos admitidos son vigencia, necesidadTexto, alcance, justificacion, entregables, perfil, objetoAnterior, obligacionesAnteriores, cambio, objeto y obligaciones. El servidor omite los campos independientes de persona contratista, credenciales de acceso, número del contrato, usuario y supervisión. Los filtros locales detectan algunos identificadores, contactos, secretos, instrucciones ajenas y enlaces. El texto libre puede seguir conteniendo nombres o información sensible. La dependencia debe revisarlo antes de consultar. La DTIC debe verificar previamente el destino autorizado, el tratamiento y retención de los datos y la protección de las credenciales.

Se envía una solicitud POST con model, messages de sistema y usuario, stream en false y response_format de tipo json_object. El contenido de choices[0].message.content debe ser una cadena JSON que incluya objeto, obligaciones separadas por saltos de línea, analisis y alertas como textos. También debe incluir el booleano `diferenciaSustancial`. Si hay antecedente, se exige `true` para admitir un borrador. La salida conserva el modelo configurado. El control inicial de infinitivos verifica terminaciones habituales y requiere revisión lingüística.

El límite de la ficha es de 32.000 caracteres en total. La respuesta HTTP admite hasta 128 KiB y cada texto de salida hasta 12.000 caracteres. El tiempo de espera de conexión es de 8 segundos y el de la solicitud de 45 segundos, con un límite global de espera de 48 segundos. La aplicación informa de fallas sin reproducir mensajes privados del proveedor. Ante un fallo, revise el borrador y la configuración antes de volver a solicitar una propuesta.

## Ensayo reproducible de ida y vuelta

Desde la carpeta `backend`, con Java 21 y las dependencias de prueba disponibles, ejecute el ensayo autónomo.

```sh
mvn -Dtest=IaEstudioTest#idaYVueltaLocalSinCredenciales test
```

La prueba usa datos ficticios y un proveedor de prueba Java enlazado a un puerto efímero de `127.0.0.1`. No utiliza credenciales de proveedor ni necesita PostgreSQL. Comprueba que la solicitud contiene el antecedente y omite usuario, contratista y referencia interna. Recibe una propuesta predeterminada, genera un Word F-GC-003 y relee el objeto y las obligaciones. El resultado esperado es una sola consulta HTTP local y el mismo numeral 4 antes y después de la descarga simulada. No se evalúa la calidad de un modelo real.

Para ejecutar todas las comprobaciones del servicio use `mvn -Dtest=IaEstudioTest test`. Cubren los filtros de datos, el cotejo, booleanos, respuestas inválidas, redirecciones, límites, campos duplicados y sellos de otra revisión. Las pruebas del intercambio manual verifican que esa vía nunca llama al proveedor conectado.

Para probar el controlador con MockMvc configure exclusivamente una base desechable PostgreSQL 16 de ensayo, el usuario y los secretos de prueba de arranque según la guía de instalación. Ejecute el siguiente comando desde `backend`.

```sh
mvn -Densayo.pg=si -Dtest=FlujoEstudioTest test
```

La suite sustituye las tres propiedades del proveedor con valores locales antes de crear el contexto Spring. Prueba ambas vías de asistencia y los perfiles de enlace y Jurídica. Comprueba que una marca de IA escrita a mano no habilita el trámite, que una consulta no registrada no acepta respuesta, que el cambio de año por sí solo mantiene el bloqueo y que una edición del Word exige revisar la propuesta anterior. También simula un antecedente local coincidente mientras el área declara una necesidad nueva. El servidor de prueba se libera al finalizar la clase.

El ensayo con el modelo que autorice la entidad debe comprobar por separado la calidad de los textos, la suficiencia del análisis y el tratamiento de los datos.
