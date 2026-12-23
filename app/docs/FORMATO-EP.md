# Estudio previo de contratación directa · F-GC-003

La aplicación trabaja con el formato **F-GC-003, versión 14 del 26 de noviembre de 2025**, entregado en `precontractual.zip`. El [original de la CNSC](../backend/src/main/resources/estudios/F-GC-003.docx) permanece intacto. Su huella SHA-256 es `29d5d4add9dad8dc5f64e780fabbeed3717b69870656b73df06b9ce8b5deb19d`.

## Preparación por contrato

1. Seleccione la necesidad y el contrato que va a preparar. Compruebe la dependencia, la referencia interna y el año. La preparación del estudio puede adelantarse mientras se concilia el proyecto del PAA.
2. Complete las consideraciones de la dependencia, la necesidad, su justificación y el alcance. Use hechos y resultados que el área pueda respaldar. Cuando haya un contrato anterior, compruebe qué cambia realmente en el servicio y sus resultados. Una diferencia de redacción por sí sola no acredita esa diferencia.
3. Revise el **numeral 4.1**. El objeto debe iniciar con un verbo en infinitivo y expresar en forma clara y precisa el servicio contratado. Reserve el detalle de las actividades para el **numeral 4.2.1**. Escriba cada obligación específica en una línea distinta, comience con un infinitivo y evite la numeración manual. Word numera los párrafos. Las obligaciones generales del numeral 4.2.2 se conservan por separado.
4. Genere el DOCX del contrato. La referencia interna y la vigencia figuran al principio del documento. El pie de página identifica el borrador sin firma. Revise cada apartado que conserve opciones o campos pendientes. Los datos del PEI, las decisiones de Sala, la inclusión en el PAA, la causa de insuficiencia de planta, los riesgos, las garantías, los pagos, la supervisión, la firma y la vigencia de las referencias normativas requieren cotejo según el expediente.
5. Guarde la copia editable en formato DOCX, conserve los títulos del numeral 4 y resuelva las marcas de cambios en ese apartado antes de cargar el archivo en la ficha correspondiente. Compruebe de nuevo la referencia y el año. Si modificó el objeto o las obligaciones en Word, revise también el contenido registrado en el gestor.

## Qué completa el generador

El borrador conserva los encabezados, el escudo, los estilos, las tablas, la numeración y el texto de las obligaciones generales del modelo. Los campos disponibles en cada ficha se introducen en su apartado. Los valores ausentes quedan señalados para revisión.

| Apartado | Datos que admite el generador |
|---|---|
| Identificación | Referencia del contrato, vigencia y dependencia |
| Necesidad | Descripción, justificación, alcance, entregables, objetivo, estrategia, meta, ID de necesidad, línea y objeto del plan |
| Sector | Fuente de honorarios, categoría, nivel, estudios, experiencia y perfil |
| Objeto y obligaciones | Texto del objeto y lista de obligaciones específicas |
| Condiciones | Plazo, valor contractual, forma de pago y propuesta de supervisión |

El **valor contractual** se suministra en pesos enteros y se coteja con el plazo y la tabla aplicable. El generador deja pendiente el valor en letras. La columna K del F-GF-004 tiene un redondeo presupuestal propio. El generador evita trasladar ese redondeo al precio del contrato.

La indicación de inclusión en el PAA queda pendiente de verificación, incluso si existe una línea provisional. El generador conserva las referencias normativas impresas en el formato recibido, incluidas las resoluciones 1700 de 2023 y 7752 de 2025. La revisión jurídica debe cotejar las normas y el manual aplicables a la fecha del trámite.

## Alcance de la lectura

El lector acepta un DOCX de hasta 10 MiB. Comprueba la estructura del paquete, el encabezado vinculado, el código, la versión, la fecha y la secuencia de títulos del numeral 4. Extrae el texto del objeto y las obligaciones específicas del contenido visible de los párrafos. Si la copia conserva la marca del gestor, también obtiene su vigencia y referencia. En una plantilla diligenciada por fuera de la aplicación esos dos últimos campos pueden faltar.

La lectura rechaza contenidos vacíos, marcadores del modelo, formatos incompatibles, macros, objetos incrustados y vínculos externos adicionales. La única dirección externa admitida es el hipervínculo estático del manual de riesgos de Colombia Compra Eficiente ya presente en el original. El lector nunca visita la dirección y el generador la deja en texto plano. La comprobación documental se limita al formato y los campos señalados. El revisor debe examinar el estudio íntegro y sus soportes.

## Comprobación técnica

La clase `FormatoEstudioTest` contiene diez pruebas unitarias. Para reproducirlas desde la carpeta `backend`, use Java 21 y Maven con `mvn -Dtest=FormatoEstudioTest test`. Para producir además un ejemplo de datos ficticios, agregue `-Dejemplo.fgc003=ejemplo.docx` e indique un archivo nuevo. En la verificación local también se reabrió una copia guardada por LibreOffice y se compararon el objeto, las tres obligaciones, el año y la referencia con los valores originales.
