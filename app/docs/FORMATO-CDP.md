# Solicitud de disponibilidad presupuestal · F-GF-001

La aplicación diligencia una copia del [formato F-GF-001](../backend/src/main/resources/cdp/F-GF-001.xlsx), versión 11 del 5 de mayo de 2025, suministrado en `precontractual.zip`. La huella SHA-256 del original es `1f405335f497b7fed02d98210db11f8d22c76e1d0e25b9b68eeba3c3c7a551ea`. El libro incluye las hojas **F-GF-001** e **Instrucciones**.

## Documento que se genera

El resultado es **una solicitud para firma por contrato**. La expedición del Certificado de Disponibilidad Presupuestal (CDP) corresponde al Grupo de Gestión Financiera. El Excel carece de número de CDP y de firmas automáticas. La expedición y el registro del certificado en SIIF Nación constituyen actuaciones separadas.

El procedimiento de contratación directa P-GC-004, versión 7.0 del 30 de noviembre de 2026, página 2, pide acompañar la solicitud con los soportes y verificar que el estudio previo use el formato vigente en el SIG. La página 11, actividades 7 y 8, distingue la revisión y remisión de la solicitud de la expedición del CDP.

## Cómo revisar el Excel

| Apartado | Comprobación |
|---|---|
| Solicitante | Dependencia y fecha de solicitud. La fecha debe pertenecer a la vigencia del expediente. |
| Imputación | Una fila por distribución del contrato, con el uso seleccionado por el área, el recurso y los valores discriminados entre vigencia corriente y futura. |
| Total | Las sumas de ambas vigencias deben coincidir al peso con el valor del estudio. El precio contractual puede diferir de la estimación redondeada de la columna K del F-GF-004. |
| Planeación | Objetivo estratégico. Para inversión también corresponden el proyecto, el producto y, cuando aplique, la convocatoria, el proceso o el despacho. |
| Objeto y anexos | Objeto del contrato y relación de soportes que acompañarán el trámite. |
| Observaciones | Vigencia, referencia, ID de la necesidad, ID de la línea del PAA, plazo, honorarios, rubros, recursos, proporciones y soportes de vigencias futuras. |
| Firmas | Nombre, cargo y dependencia de quien solicita. Visto bueno del profesional especializado de contratación. Control presupuestal y firma del ordenador del gasto. |

Para **funcionamiento**, el control corresponde a la Dirección de Apoyo Corporativo. Para **inversión**, la Oficina Asesora de Planeación revisa la viabilidad técnica y registra su número. La verificación de la línea del PAA, los saldos y las condiciones pertinentes de la convocatoria corresponde a quienes intervienen en el trámite. Véanse las filas 27 a 31 de la hoja **Instrucciones**.

## Cálculos y conservación del original

- La celda L8 del original usa la función HOY. Para conservar la fecha de la solicitud al abrir el expediente años después, la copia escribe en L8 la fecha registrada por el área, con presentación día/mes/año. El original conserva su fórmula.
- El formato tiene una fila inicial de funcionamiento y otra de inversión. La hoja **Instrucciones**, fila 9, permite añadir filas. Cuando se requieren más imputaciones, la aplicación amplía el bloque de gasto, las validaciones, las combinaciones y el área de impresión. Las listas de las columnas ocultas Q a Z conservan sus direcciones.
- La solicitud registra los importes efectivamente asignados al contrato. Una cuenta y sus partidas subordinadas no pueden concurrir en la misma suma. El generador distingue los recursos 20 y 21 de inversión e identifica el recurso 20 de funcionamiento en la distribución. Las partidas sin importe se omiten. La columna L recoge el valor corriente y la N, el futuro. La O calcula la suma de ambas. Los totales se recalculan y validan antes de entregar el XLSX.
- Cada importe es un número entero de pesos. El total no puede exceder quince cifras significativas, límite para conservar la precisión decimal del libro. Los porcentajes impresos se calculan con diferencias entre participaciones acumuladas, a cuatro decimales, para cerrar en 100 %. En el cotejo prevalecen los pesos.
- Las filas 13 y 25 de **Instrucciones** requieren separar los valores por vigencia, contar con autorización previa para los recursos futuros e identificar las fuentes, los honorarios, el plazo y los dos identificadores. Se exige registrar la referencia del soporte cuando existe una vigencia futura. El documento generado no acredita por sí solo la autorización.
- El total en letras y la explicación de las imputaciones quedan como texto a la fecha de generación. Si cambia una cifra, modifique la solicitud en la aplicación y descargue otra copia para que esos textos correspondan a los nuevos valores.

## Pruebas

`FormatoCdpTest` incluye seis pruebas. Desde `backend`, el comando `mvn -Dtest=FormatoCdpTest -Dejemplo.cdp=solicitud-ficticia.xlsx test` genera un ejemplo de funcionamiento en un archivo nuevo. En el ejercicio, tres mensualidades de $5.172.140 dan un valor contractual de $15.516.420. La estimación de $15.519.000 del formato de necesidades tiene un redondeo diferente. Se prueban también dos recursos de inversión, las vigencias futuras, las filas adicionales y el rechazo de diferencias de un peso.
