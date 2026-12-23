# Proyecto de evaluación de experiencia del área · F-GC-007

La dependencia solicitante prepara la evaluación de experiencia de cada contrato. El enlace del área y el Grupo de Talento Humano pueden descargar una copia editable desde el expediente. El archivo indica **PROYECTO SIN FIRMA** en el encabezado y en el cuerpo. Descargarlo deja pendiente la entrega y revisión del documento definitivo.

## Origen de los datos

| Apartado | Información que recibe el proyecto | Información que falta comprobar |
| --- | --- | --- |
| Identificación | Nombre y documento del candidato, referencia y vigencia del contrato. La jefatura se muestra cuando hay un dato validado. | Identidad, atribución de quien firma y cargo. |
| Formación | Texto de formación validado en el expediente, cuando existe. | Títulos, fechas de grado y soportes. Se agregan filas conforme al perfil. |
| Contrato | Objeto, perfil y experiencia requerida de la ficha y la tarifa de referencia. | Correspondencia de la ficha con el estudio vigente, alternativas y equivalencias autorizadas. |
| Experiencia | Intervalos cotejados, clasificación y texto de soporte de Talento Humano. | Entidad, cargo, objeto, funciones y obligaciones efectivamente certificados. |
| Concepto | Advertencias de cotejo, de tiempo insuficiente y de simultaneidad, cuando corresponda. | Habilitación legal, duración por vínculo, totales por tipo, motivación y conclusión del área. |
| Firma | Espacios editables para nombre, cargo, lugar, fecha, firma, elaboración y revisión. | Identificación de los responsables y firmas reales. |

Se puede generar la primera copia al asignar el candidato, antes de la revisión completa de la hoja de vida. Los campos aún sin información quedan marcados. Regenerar la copia toma los datos del expediente en ese momento. Los ajustes locales de Word permanecen en la copia de quien los hizo.

## Cómo se incorporan los períodos

El proyecto usa la clasificación del expediente vigente y la misma matriz de compatibilidad del [cotejo de mínimos](MINIMOS.md). Una fila requiere cotejo confirmado, soporte con motivación, fechas válidas y una categoría compatible con al menos uno de los componentes de experiencia. Se omiten las exclusiones, las filas pendientes, los intervalos fuera de la ventana aplicable y los períodos profesionales cuyo hito sigue sin determinarse. Si no se ha establecido un mínimo verificable, la tabla queda disponible para diligenciamiento manual.

La columna de fechas conserva los extremos del período recibido. Si el hito profesional o el corte limitan la parte que se evalúa, la segunda columna indica también el intervalo que debe cotejarse. El soporte se transcribe como tal. Corresponde al área identificar la entidad y las funciones en el certificado. El sistema no atribuye a una empresa o institución el texto libre de la motivación.

En las casillas del modelo, **P** identifica profesional, **R** relacionada y **L** laboral. Un período profesional relacionado lleva P y R en la misma fila. Se cuenta una sola vez. Para experiencia general se escribe el tipo en la segunda columna y se mantienen vacías las tres casillas, porque el documento no incluye una casilla G. Los días simultáneos se deben revisar una sola vez aunque procedan de certificados distintos. La duración exacta y los totales se dejan para validación del área. Los umbrales orientativos del aplicativo no se copian como tiempo certificado.

Antes de firmar, la dependencia debe completar el documento y cotejar su texto definitivo con el formato vigente del SIG. El proyecto sustituye las afirmaciones de habilitación y cumplimiento del modelo por instrucciones de verificación. También deja el nombre del revisor por completar. La identificación previa de la jefatura no constituye una firma. La evaluación y el [certificado de idoneidad](CERTIFICADO.md) son documentos distintos.

## Plantilla y comprobación

El recurso institucional se conserva íntegro dentro de [formatos.zip](../backend/src/main/resources/estudios/formatos.zip), en `precontractual/f-gc-007_evaluacion_de_experiencia_v6_20210510_este_si.docx`. El encabezado interno indica **F-GC-007, versión 6.0, fecha 30/11/2021**. La huella SHA-256 del DOCX es `5d5bc56448e91b5679406cfa13c46e1c4c106ae1124e84a14332026aba4d5f27`.

La generación trabaja en memoria. Conserva las tres tablas del modelo, la imagen institucional, los estilos y la numeración. Amplía las filas de experiencia cuando hace falta y repite los títulos de columna. El número total de páginas del encabezado se actualiza con el campo de Word `NUMPAGES`. Los datos de autoría histórica del modelo se omiten en la copia.

`FormatoExperienciaTest` contiene cinco pruebas con datos ficticios. Desde el directorio `backend`, el comando `mvn -Dtest=FormatoExperienciaTest -Dejemplo.fgc007=ejemplo-evaluacion.docx test` escribe una muestra en una ruta nueva. Se verifican el original, los datos parciales, el crecimiento de la tabla, los solapamientos, la pertinencia de los períodos, el hito y la distinción entre experiencia general y laboral.
