# Honorarios para la planeación precontractual

## Cómo usar la columna I

En el F-GF-004 v4, la dependencia identifica la necesidad y elige el perfil para las líneas de recurso humano. El valor de referencia en I es el **honorario bruto mensual en pesos colombianos**, sin redondearlo al millar. Para bienes y servicios ajenos a la tabla se registra el costo estimado de la vigencia en K. El instructivo lo precisa en B11 y B13.

Para planear 2027 se usa la Resolución CNSC 12983 de 17 de diciembre de 2026, artículo 4. La aplicación contractual de la tabla exige la publicación de la resolución en intranet y opera a partir del 1 de enero de 2027, de acuerdo con los artículos 11 y 12. La copia suministrada permite identificar los valores de referencia. La fecha de publicación en intranet no se ha acreditado en este cotejo.

Cuando falte la tabla del año que se planea, corresponde solicitarla y distinguir la proyección temporal de la tarifa adoptada. La estimación debe conservar el año de referencia y el incremento utilizado. Los ajustes históricos de 2027 no constituyen una tasa automática para años posteriores. Una vez se reciba la tabla, se deben revisar las líneas proyectadas.

## Cotejo de cuantías

Se verificaron las 30 cuantías contra las páginas de los dos PDF y los 15 valores históricos contra la versión 0.9.1. Los códigos combinan la categoría y la letra del nivel para identificar el mismo perfil entre años. Cada registro conserva su fuente y número de fila. En el nivel 2B la tabla de 2026 habla de experiencia laboral y la de 2027 de experiencia general.

| Código | Perfil | 2026 (COP) | 2027 (COP) | Páginas 2026 / 2027 |
| --- | --- | ---: | ---: | --- |
| 1A | Asistencial A | 2.875.439 | 3.165.858 | 1 / 3 |
| 2A | Técnico A | 3.329.479 | 3.665.756 | 1 / 3 |
| 2B | Técnico B | 4.086.147 | 4.498.848 | 1 / 3 |
| 3A | Profesional A | 4.842.828 | 5.172.140 | 1 / 3 |
| 3B | Profesional B | 5.296.861 | 5.657.048 | 1 / 3 |
| 3C | Profesional C | 5.750.894 | 6.141.955 | 1 / 3 |
| 3D | Profesional D | 6.356.247 | 6.788.472 | 1 / 3 |
| 3E | Profesional E | 6.961.599 | 7.434.988 | 1 / 4 |
| 3F | Profesional F | 7.869.665 | 8.404.802 | 1 / 4 |
| 3G | Profesional G | 8.626.408 | 9.213.004 | 1 / 4 |
| 3H | Profesional H | 9.383.151 | 10.021.205 | 1 / 4 |
| 3I | Profesional I | 10.139.819 | 10.829.327 | 1 / 4 |
| 4A | Profesional experto A | 11.350.526 | 12.122.362 | 2 / 4 |
| 4B | Profesional experto B | 12.863.875 | 13.738.619 | 2 / 4 |
| 4C | Profesional experto C | 14.377.363 | 15.355.024 | 2 / 4 |

Los considerandos de la resolución, p. 2, describen un ajuste del 10,1 % para las categorías 1 y 2 y del 6,8 % para las categorías 3 y 4. Al aplicar cada factor al dato de 2026 y redondear al peso más cercano con medio peso hacia arriba, las 15 diferencias frente al artículo 4 fueron de cero pesos.

## Controles sobre el formato

- **Tarifa y presupuesto.** La fórmula de K incrementa el valor I con E8, lo redondea hacia arriba al millar y lo multiplica por G. Si I recoge el valor adoptado de la vigencia, aplicar otra vez el porcentaje que originó la tabla duplicaría el ajuste. Con I de 5.172.140 COP, E8 de 0 % y tres meses dentro del año, el cálculo del formato arroja K de 15.519.000 COP. El honorario bruto de referencia para esos tres meses suma 15.516.420 COP. La diferencia de 2.580 COP corresponde al redondeo presupuestal.
- **Cruce de años.** El nombre INCREMENTOVF apunta a E8. K usa la duración completa y L vuelve a incluir los meses posteriores a diciembre. Para una necesidad de tres meses desde noviembre, el formato puede sumar tres meses en K y un mes en L. Se requiere conciliar los meses de cada año antes de consolidar el presupuesto. Además, las fórmulas originales omiten la unidad de H y las celdas J12 y K12 vienen sin fórmula.
- **Trazabilidad.** En una importación, conservar la vigencia y la cuantía de origen y advertir sobre diferencias. Los datos de costos directos e indirectos se contrastan con K. La columna T debe quedar en cero. El archivo de referencia contiene las fórmulas de J, K, L y T en la definición de la tabla de Excel y el instructivo de las columnas en B11:B14 y B20:B22.

## Alcance de la Resolución 12983 de 2026

Las siguientes reglas orientan la revisión de la dependencia. El registro de una necesidad no acredita su cumplimiento contractual.

| Fuente | Regla para la revisión |
| --- | --- |
| Arts. 2–4, pp. 3–4 | Se incluyen servicios profesionales y de apoyo a la gestión con personas naturales. Se excluyen consultorías y personas jurídicas. Los periodos simultáneos se cuentan una sola vez. Para el perfil técnico se identifica la alternativa acreditada y se comprueba por separado la experiencia mínima. |
| Arts. 5–6, p. 4 | Consultar la tabla es obligatorio. La referencia es indicativa. La dependencia sustenta el perfil y las equivalencias según la necesidad, el objeto, las obligaciones y los resultados esperados. |
| Art. 7, p. 5 | La cuantía incluye las tasas, contribuciones e impuestos aplicables. Si se causa IVA se discrimina dentro del bruto. Para proponer honorarios o calidades diferentes se requiere autorización previa de la Sala Plena, con justificación individual de cada diferencia. |
| Arts. 8–10, p. 5 | Se verifican por separado los límites, la idoneidad, el objeto igual y los demás requisitos de cada contrato. La categoría de profesional experto no acredita por sí misma un servicio altamente calificado. |
| Arts. 11–12, p. 6 | Se atiende la tabla de la fecha de suscripción, con reglas propias para vigencias futuras y adiciones con prórroga. Un cambio de tabla no reajusta de forma automática los contratos perfeccionados. Una estimación plurianual no equivale a la autorización de vigencias futuras. |

El marco general sobre idoneidad puede consultarse en el [Decreto 1082 de 2015, art. 2.2.1.2.1.4.9](https://www1.funcionpublica.gov.co/eva/gestornormativo/norma.php?i=77653). Para límites de honorarios, véase el [Decreto 1068 de 2015, art. 2.8.4.4.6](https://www.funcionpublica.gov.co/eva/gestornormativo/norma.php?i=72893). Las cuantías anteriores proceden exclusivamente de los dos PDF institucionales suministrados.

## Identificación de los originales

| Archivo | SHA-256 |
| --- | --- |
| Tabla de Honorarios vigencia 2026 V Final.pdf | `806be656d4493f8879d8c480f8f59189330efcd14480b9085cf051d7c4a3f616` |
| Resolución 12983 del 17 de diciembre de 2026 Honorarios.pdf | `9b574280e3ee077cb440537fd01c3db0e2b81e4b89c0a17f5c10740a6382093e` |
| F-GF-004 Necesidades de Bienes y Servicios V4 29.10.2026.xlsx | `1ca8e9a1dc698dcbc85dca3674ec41404f231a8f07e7e4c6c037d363a8e4bba1` |
