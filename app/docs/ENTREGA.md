# Entrega de la carpeta de cada contrato

En **Documentos**, pulse **Abrir expediente** en la fila del contrato y despliegue **Carpeta para Gestión Contractual**. Pueden consultarla el abogado de la OAJ asignado al área y la jefatura de la OAJ. Solo el abogado asignado registra o corrige la referencia de SECOP II. Al cambiar el reparto, el nuevo responsable recibe acceso al historial y el anterior deja de tenerlo.

## Preparación y revisión

El panel muestra la versión del estudio, el identificador de la carpeta, el número de PDF en el índice y los puntos que no aplican. La carpeta completa muestra el total de PDF validados. **Actualizar estado** vuelve a verificar el expediente. Si faltan documentos o decisiones, el panel enumera los pendientes. Para autorizar la descarga o guardar una referencia, el servidor vuelve a comprobar la versión y los siguientes controles.

* El contrato tiene candidato, estudio previo con visto bueno vigente y certificado actualizado de Secretaría General.
* El presupuesto está conciliado entre Planeación y Apoyo Corporativo. La solicitud firmada y el CDP expedido corresponden a la revisión vigente. Planeación o Apoyo Corporativo registró la aprobación del [PAA vigente](PAA.md) y la necesidad figura en una línea financiada de esa versión.
* En [Controles previos](CONTROLES-UI.md) constan la inclusión en el PAA, el sustento de los precios, el estudio de mercado y el resultado de la evaluación de Sala Plena. Jurídica debe haber validado las evidencias vigentes. Si se requiere autorización de Sala, verifique la ficha técnica, la certificación de Relatoría y el memorando 03 validado.
* Cada soporte aplicable está validado. Cuando corresponde la firma del candidato, consta su verificación. Los anexos opcionales ausentes no bloquean la entrega. Si se aportan, se verifica su estado.
* Los puntos condicionales que se excluyen conservan la justificación y la cuenta responsable. La justificación y la autorización de los puntos 01 y 02 deben corresponder al mismo supuesto. Los documentos excluidos se muestran en el índice sin agregar un PDF ficticio.

## Descarga y consulta del historial

El ZIP es de uso interno y contiene datos personales. Antes de publicar, seleccione y revise cada documento en función de su contenido. Conserve el archivo en un espacio de acceso restringido.

El ZIP incluye los PDF validados, `00-LEAME.txt` y `00-INDICE-INTERNO.json`. Cada PDF se coteja con la huella SHA-256 de su versión al generar la descarga. El índice identifica contrato, área, vigencia, revisión del estudio, presupuesto y soportes. También documenta la versión del plan, la referencia y la huella de su aprobación, las líneas de la necesidad, los criterios de mercado, el cálculo de Sala Plena y la decisión de Jurídica. El PDF de aprobación anual se consulta en **Proyecto de PAA**. Los archivos del área identificados con `PRE_` corresponden solo a las evidencias exigidas para ese contrato. El memorando de autorización conserva el código 03.

La reasignación de un abogado conserva el identificador de la carpeta cuando el índice sigue igual.

**Historial de entregas y referencias** permite consultar por evento la cuenta, la fecha y hora, la versión de la carpeta y el índice conservado. Una solicitud de descarga queda registrada al autorizar el ZIP. Ese evento no acredita la recepción completa en el navegador.

## Registro manual en SECOP II

Gestión Contractual crea el proceso directamente en SECOP II. El gestor no transmite archivos ni consulta ese portal. Registre el número del proceso y, si está disponible, su enlace oficial. Puede dejar una nota al corregir la referencia. Las correcciones se agregan al historial y conservan los registros anteriores.

Si otra persona cambió la carpeta o la referencia mientras editaba, actualice el estado y coteje el expediente antes de intentar de nuevo. Si reemplazan un soporte, la referencia anterior permanece visible. Tras la nueva validación puede asociar el mismo proceso a la versión actual.

El servidor compara el `sello` vigente y el identificador `registroAnterior` de la última referencia consultada. Repetir el mismo número y enlace en la misma versión devuelve `duplicado=true` sin agregar otro evento. Una nota por sí sola no constituye otra referencia. Es posible restablecer un número anterior después de una corrección.
