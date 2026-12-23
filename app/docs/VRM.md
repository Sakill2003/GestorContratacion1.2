# Revisión preliminar de formación y experiencia en SIGEP II

La dependencia solicitante prepara la evaluación de experiencia del F-GC-007. El Grupo de Talento Humano coteja la hoja de vida, los soportes registrados en SIGEP II y los requisitos del estudio previo. El Secretario General firma el certificado cuando procede. Véanse el procedimiento P-GC-004 V7, páginas 6, 7 y 11, y [el proyecto de certificado](CERTIFICADO.md).

**Uso del resultado.** La persona que revisa debe confirmar que la hoja corresponde al expediente, que se consultaron todas las páginas y que los documentos respaldan los títulos y períodos. Las propuestas de texto llevan una advertencia de cotejo pendiente. Sirven para orientar la revisión. Antes de preparar el certificado se consigna lo que efectivamente quedó acreditado, con sus soportes. Un resultado sin alertas de duración tampoco acredita idoneidad.

Consulte la [integración con VRM-CPS/1.2 y la extensión de SIGEP II](INTEGRACION-VRM.md). Este documento describe el control independiente de intervalos y la interpretación de la tabla en Java.

## Qué compara el gestor

El método `VrmSigep.evaluar(perfil, lectura, corte)` recibe del gestor el perfil del estudio y los requisitos correspondientes a la tabla de referencia. Se utilizan los textos de `formacion` y `experiencia`, además del código. El año del corte de la consulta no determina la tarifa. Las pruebas contrastan las 30 filas institucionales de 2026 y 2027 en `tarifas.json`. El nivel 2B exige distinguir el componente laboral de 2026 del general de 2027 y revisar en ambas vigencias el componente relacionado. Véase [el cotejo de honorarios](HONORARIOS.md).

- **Formación.** Se buscan menciones de niveles académicos en las filas visibles. Una mención puede corresponder al nombre de un programa o de una institución. Se omiten expresiones reconocibles de estudios en curso o incompletos. Se verifica por separado si aparecen las menciones de título profesional y especialización cuando el perfil pide ambas. La revisión humana determina título obtenido, fecha de grado, disciplina y pertinencia. El cálculo no aplica equivalencias.
- **Perfil técnico.** Se debe identificar la alternativa de formación o experiencia utilizada. Si se invocan tres años de educación superior o de experiencia relacionada, se verifica su acreditación por separado de la experiencia mínima del nivel.
- **Experiencia.** Los requisitos general, laboral, profesional, relacionado y profesional relacionado aparecen diferenciados. Las fechas permiten medir tiempo declarado. Talento Humano determina el inicio válido de la experiencia profesional y la relación entre funciones certificadas, objeto y obligaciones. Una fila con el cargo «profesional» no prueba por sí sola esa categoría.
- **Lecturas incompletas.** Si falta un requisito o la redacción de una tabla nueva es distinta de las reconocidas, aparece un aviso para revisión manual. La ausencia de una mención en la tabla visible no implica que la persona carezca del requisito.

## Fechas y simultaneidad

Las entradas `lectura.formacion` y `lectura.experiencia` son listas de filas de texto visible con celdas separadas por `|`. Se aceptan dos fechas válidas en orden de inicio y fin, en formato `dd/MM/yyyy` o `yyyy-MM-dd`. Un vínculo vigente requiere una fecha de inicio y una marca explícita en una celda, por ejemplo «Actual», «Actualmente», «En curso», «Vigente» o «A la fecha». La fecha de fin vacía, por sí sola, no indica continuidad.

Los períodos abiertos se llevan hasta el corte informado por el gestor. Los que terminan después del corte se limitan a esa fecha. Se excluyen los que empiezan después del corte y las filas invertidas, ambiguas o con fechas inválidas. El resultado informa estas incidencias para revisar el original. El motor presupone que las dos fechas visibles son las de vinculación. Si la tabla muestra fechas de expedición, carga de documentos u otros eventos, hay que revisar la correspondencia de las columnas.

El cálculo ordena los períodos, une los que se cruzan o son contiguos y cuenta días calendario con ambos extremos incluidos. Por ejemplo, del 1 al 10 y del 10 al 20 de enero se cuentan veinte días. Se aplica el criterio de simultaneidad indicado en la Resolución CNSC 12983 de 2026. La alerta compara la duración observada con el umbral orientativo del motor VRM de 12 meses de 30 días por año pedido. Se suman los componentes para advertir posibles faltantes. La liquidación por años, meses y días y la clasificación de cada período se verifican en el F-GC-007. El [control por tipo de experiencia](MINIMOS.md) explica el cotejo posterior de los períodos con sus soportes y el tratamiento de los niveles 2B y 3D.

## Datos que devuelve el cálculo

| Campo | Significado |
| --- | --- |
| `resumen`, `requisitos` | Código reconocido, experiencia de referencia y lista de cantidades en años por tipo. |
| `minimoConocido` | Verdadero cuando se interpretaron todos los componentes o la tabla dice «Sin experiencia». Si es falso, debe revisarse el requisito aunque la lista esté vacía. |
| `corte`, `dias` | Fecha ISO y cantidad de días calendario observados sin duplicar. |
| `filasConFechas`, `periodos` | Cantidad de filas computables antes de fusionar y número de tramos resultantes. |
| `formacion`, `experienciaAcreditada` | Propuestas de revisión pendientes de cotejo humano. |
| `alertas` | Incidencias y controles que debe resolver Talento Humano. |

El método de estimación opera en memoria. El registro separado de la [clasificación de Talento Humano](MINIMOS.md) conserva períodos, referencias de soporte y revisiones en la base del Gestor. Su respuesta usa categorías, cantidades y mensajes predefinidos. Omite nombres, documentos de identidad, entidades, fechas de cada vínculo y textos libres de la hoja de vida. El cálculo no accede al portal, no guarda credenciales ni filas originales y no cambia el estado del expediente.

## Verificación

La clase `VrmSigepTest` cubre el catálogo institucional de los dos años, la privacidad de la respuesta, títulos sin equivalencia, fechas inválidas, año bisiesto, períodos incompletos y abiertos, corte, simultaneidad y duplicados. Se ejecuta con `mvn -Dtest=VrmSigepTest test` desde el directorio `backend`. Estas pruebas usan datos ficticios y no requieren una sesión en el portal.
