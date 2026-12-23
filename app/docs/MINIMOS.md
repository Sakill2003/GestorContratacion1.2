# Cotejo de los mínimos de experiencia en prestación de servicios

**El resultado orienta la revisión de Talento Humano.** Identifica cuántos días cotejados puede asignar a cada requisito y qué tiempo faltaría. La persona responsable contrasta el cálculo con los soportes y la evaluación de experiencia del F-GC-007. El Secretario General conserva la decisión y la firma del certificado de idoneidad.

## Qué debe verificar Talento Humano

1. Confirme la vigencia, el perfil de la [tabla de honorarios](HONORARIOS.md), la versión del estudio y su numeral 4. Identifique la exigencia de formación y la de experiencia por separado. En los perfiles técnicos, documente la alternativa utilizada. Si se acreditan tres años de experiencia relacionada como alternativa de formación, revise de manera independiente el mínimo adicional de experiencia. Este control solo calcula el mínimo adicional.
2. Coteje los períodos de la [lectura de SIGEP II](VRM.md) con las certificaciones. Revise el tipo, las fechas, la jornada, la continuidad de los vínculos abiertos y la pertinencia de las funciones frente al objeto y las obligaciones. Registre el soporte que permite localizar la evidencia y el motivo de la clasificación o exclusión.
3. Para la experiencia profesional, indique el hito documentado que corresponda a la profesión. Si falta, los períodos profesionales quedan pendientes. El sistema no infiere ese hito del nombre del cargo o del título. Si parte del tiempo anterior al hito es pertinente para una categoría distinta, requiere clasificación y soporte propios.
4. Revise los días asignados **por componente**. Compruebe los intervalos simultáneos, las alertas y cualquier diferencia con el F-GC-007. Si la regla aplicable exige ponderar jornada, equivalencias u otra forma de liquidación, motive esa revisión antes de emitir el concepto.

## Criterio de cálculo

El cómputo implementado en Java toma como referencia la matriz de compatibilidad y el mes de 30 días de `VRM-APP/core/experiencia.py`. Para comparar una exigencia expresada en años, el umbral es de 12 × 30 días por año. En los períodos certificados se cuentan los días **reales** de calendario, incluidos ambos extremos y el 29 de febrero cuando corresponda. El hito y el corte también se incluyen. Los días posteriores al corte y los días de experiencia profesional anteriores al hito quedan fuera.

La suma de los mínimos separados por «y» y el uso de 360 días como umbral anual constituyen **criterios técnicos de referencia sujetos al cotejo de la CNSC**. El aplicativo no determina su obligatoriedad jurídica. La regla de simultaneidad se documenta en el [cotejo de la Resolución 12983 de 2026](HONORARIOS.md).

| Componente exigido | Clasificaciones de los períodos que pueden cubrirlo |
| --- | --- |
| General | General, laboral, relacionada, profesional, profesional relacionada |
| Laboral | Laboral, relacionada, profesional, profesional relacionada |
| Relacionada | Relacionada, profesional relacionada |
| Profesional | Profesional, profesional relacionada |
| Profesional relacionada | Profesional relacionada |

Un día simultáneo puede corresponder a dos certificados. Un día compatible con dos mínimos puede proceder de un solo certificado. En ambos supuestos, se asigna **una sola vez**. El sistema divide la línea de tiempo en cada inicio y en el día siguiente a cada fin. Usa primero los días exclusivos de cada componente. Distribuye los compartidos empezando por el requisito más específico y, a igual especificidad, por el orden del estudio. Los días excedentes no subsanan un faltante de otro tipo al que no sean compatibles.

## Dos ejemplos de cotejo

| Perfil | Interpretación de referencia | Ejemplo ficticio |
| --- | --- | --- |
| Técnico 2B | En 2026 se compara un año laboral y otro relacionado. En 2027 se compara un año general y otro relacionado. | Con 360 días generales y 360 relacionados en períodos distintos se alcanzan los dos umbrales de 2027. En 2026 los días clasificados solo como generales no cubren el componente laboral. Si ambos tramos coinciden por completo hay apenas 360 días distintos. |
| Profesional 3D | Se comparan dos años profesionales y un año profesional relacionado. Se reservan 360 de los 1.080 días totales al componente profesional relacionado. | Con 1.500 días profesionales, de los cuales solo 359 se cotejaron como profesionales relacionados, se asignan 720 y 359 días, respectivamente. Falta un día relacionado pese al excedente en el total. |

Los demás perfiles se calculan con los componentes de cada fila. El motor de selección y encargos permite parametrizar una cuota dentro de un total **profesional**. El clasificador de contratación trata por separado el requisito general o laboral de 2B y evita convertirlo en una cuota profesional. La evaluación no asigna puntajes de concurso ni aplica equivalencias automáticas.

## Interfaz y estados

`ClasificadorCps.evaluar(requisitos, tramos, corte, hito)` recibe hasta dos componentes con `tipo` y `anios`. La aplicación verifica primero `minimoConocido` de la lectura. Solo una exención expresa se representa con una lista vacía. La ausencia de un texto interpretable exige revisión.

Cada tramo lleva `desde` y `hasta` en fecha ISO, `tipo`, `soporte` y `cotejado`. Se admiten `GENERAL`, `LABORAL`, `RELACIONADA`, `PROFESIONAL`, `PROFESIONAL_RELACIONADA`, `EXCLUIDA` y `PENDIENTE`. Una fila pendiente, sin cotejo confirmado o sin explicación documental no suma tiempo. También se exige motivación al excluir. La suficiencia y veracidad del texto quedan a cargo de quien revisa.

| Estado | Lectura |
| --- | --- |
| `SIN_MINIMO` | La tabla indica «Sin experiencia». Las alternativas de formación mantienen su control independiente. |
| `PENDIENTE` | Faltan períodos, motivación, clasificación, cotejo o un hito necesario, incluso si otros períodos cubren los mínimos. |
| `TIEMPO_INSUFICIENTE` | Los días compatibles revisados no alcanzan al menos uno de los mínimos de referencia. |
| `TIEMPO_CUBIERTO` | Los días compatibles revisados cubren los mínimos de referencia. Subsiste la revisión institucional del perfil completo. |

`dias` representa el total único compatible, incluidos excedentes. Si no hay mínimo, informa los días cotejados disponibles. `diasRequeridos`, `diasAsignados` y `diasFaltantes` se informan para el conjunto y para cada elemento de `componentes`. `diasSimultaneos` y `diasCompartidos` son indicadores descriptivos y no se suman al total. `pendientes` cuenta filas pendientes. La ausencia de filas o de un hito puede producir estado pendiente aunque el contador de filas sea cero. La respuesta del cálculo omite los textos libres de soportes, nombres e identificadores.

## Verificación

`ClasificadorCpsTest` incluye las 30 filas de 2026 y 2027, escenarios de 2B y 3D, un día de diferencia, simultaneidad, orden de entrada, recorte por fechas, exclusión motivada, datos incompletos y detección de un mínimo desconocido. La ejecución conjunta desde `backend` es `mvn -Dtest=VrmSigepTest,ClasificadorCpsTest test`.
