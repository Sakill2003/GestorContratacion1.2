# Presupuesto inicial de la CNSC · Vigencia 2026

**Corte al 2 de enero de 2026.** Esta base histórica reconstruye los cuatro actos iniciales de la sección 3801, posición institucional 38-01-00. Las fechas de expedición de la ley, el decreto y la adopción corresponden a 2025. La vigencia de los cuatro es 2026. Los importes se expresan en pesos colombianos enteros. Para certificar disponibilidades de otra fecha se requieren los movimientos posteriores, sus actos y el saldo aplicable de SIIF Nación.

## Resultado del cotejo

| Fuente | Ubicación de la sección CNSC en el PDF | Ingresos con aporte nacional | Gastos |
|---|---|---:|---:|
| [Ley 2559 de 22 de diciembre de 2025](https://sidn.ramajudicial.gov.co/SIDN/NORMATIVA/TEXTOS_COMPLETOS/7_LEYES/LEYES%202025/Ley%202559%20de%202025.pdf) | Diario Oficial 53.343, arts. 1 y 2, pp. 3 y 11 | 154.869.049.000 | 154.869.049.000 |
| [Decreto 1477 de 30 de diciembre de 2025](https://dapre.presidencia.gov.co/normativa/normativa/DECRETO%201477%20DEL%2030%20DE%20DICIEMBRE%20DE%202025.pdf) | Arts. 1 y 2, pp. 6 y 42. Anexo, pp. 437 y 438 del PDF, folios 356 y 357 del anexo | 154.869.049.000 | 154.869.049.000 |
| [Resolución CNSC 14499 de 31 de diciembre de 2025](https://www.cnsc.gov.co/sites/default/files/documentos/resolucion_14499-_del_31_de_diciembre_de_2025.pdf) | Arts. 1 y 2, pp. 2 y 3 | 154.869.049.000 | 154.869.049.000 |
| [Resolución CNSC 015 de 2 de enero de 2026](https://www.cnsc.gov.co/sites/default/files/documentos/res-015-del-2ene2026_desagregacionppto_2026.pdf) | Arts. 1 y 2, pp. 2 a 8 | 154.869.049.000 | 154.869.049.000 |

En los artículos 1 de la ley y del decreto aparecen las rentas propias de la CNSC. Los ingresos corrientes, por $127.618.365.000, y los recursos de capital, por $20.424.428.000, suman $148.042.793.000. El aporte nacional de $6.826.256.000 figura en la columna de financiación del artículo 2. La clave interna `APORTE-NACION` representa este aporte en la conciliación de ingresos, en consonancia con los artículos primeros de las dos resoluciones. Se incorpora una sola vez. Ingresos y gastos son dos vistas del mismo presupuesto.

| Componente del gasto | Nación, recurso 10 | Propios, recurso 20 | Propios, recurso 21 | Total |
|---|---:|---:|---:|---:|
| A-01 Personal de planta | 6.826.256.000 | 19.654.785.000 | 0 | 26.481.041.000 |
| A-02 Bienes y servicios | 0 | 9.322.225.000 | 0 | 9.322.225.000 |
| A-03 Transferencias corrientes | 0 | 2.239.183.000 | 0 | 2.239.183.000 |
| A-08 Tributos, multas, sanciones e intereses de mora | 0 | 390.225.000 | 0 | 390.225.000 |
| **Funcionamiento** | **6.826.256.000** | **31.606.418.000** | **0** | **38.432.674.000** |
| C-0504-1000-6-20306D Desarrollo integral de la carrera | 0 | 82.616.613.369 | 20.424.428.000 | 103.041.041.369 |
| C-0599-1000-3-53105B Fortalecimiento institucional | 0 | 13.395.333.631 | 0 | 13.395.333.631 |
| **Inversión** | **0** | **96.011.947.000** | **20.424.428.000** | **116.436.375.000** |
| **Total de la sección** | **6.826.256.000** | **127.618.365.000** | **20.424.428.000** | **154.869.049.000** |

El recurso 21 del proyecto 0504 se concentra en la posición `C-0504-1000-6-20306D-0504010-02`. Esa posición tiene también $80.510.730.156 del recurso 20. Conciliar ambos recursos por separado evita que el saldo de uno cubra un exceso del otro. La clasificación «personal» de una necesidad de servicios profesionales no la convierte en un gasto de nómina. Véase [Resolución 14499, art. 4, pp. 4 y 5](https://www.cnsc.gov.co/sites/default/files/documentos/resolucion_14499-_del_31_de_diciembre_de_2025.pdf#page=4).

## Controles y diferencias de presentación

- Se leyeron las imágenes del Diario Oficial y del decreto con su anexo, las tablas de las dos resoluciones y los importes por recurso. La base conserva las partidas finales que tienen valor. Los subtotales se vuelven a calcular. Se comprobaron 7 registros en la ley, 18 en el decreto, 18 en la adopción y 79 en la desagregación. Esta última contiene 8 filas de ingreso y 71 de gasto. Para cada partida de los tres primeros actos se verificó que la suma del detalle siguiente coincida al peso con su valor. Las cuatro fuentes quedan identificadas por huella SHA-256 en el catálogo.
- **Resolución 14499, p. 2.** La cabecera de adquisición de bienes y servicios corresponde a la cuenta 02 y en la fila de recurso 20 aparecen las cifras 2 y 2. La comparación usa la cuenta `A-02` del decreto por $9.322.225.000, que se divide en `A-02-01` por $514.206.027 y `A-02-02` por $8.808.018.973 en la Resolución 015, p. 4. Atribuir el total a la segunda subcuenta excluiría los activos no financieros.
- **Resolución 015, p. 4.** El subtotal impreso en `A-01-01-03-001` es $1.305.595.000, igual al total de `A-01-01-03`. Las tres partidas de vacaciones y recreación bajo `-001` suman $947.267.452. Las primas de dirección y coordinación y la bonificación de dirección suman los $358.327.548 restantes. Se mantienen las seis partidas por los valores publicados. Este hallazgo de presentación requiere revisión de Presupuesto antes de reutilizar el cuadro. El acto original se conserva íntegro.
- **Resolución 015, pp. 3 y 6.** Se conserva la codificación impresa de los intereses sobre depósitos, `3-1-01-02-05-1-02-01`, asociada a recursos de capital `31012`. La línea de otros servicios `A-02-02-02-009-007` aparece en guiones sin apropiación y no habilita gasto. Se normalizaron espacios, saltos y ceros de los identificadores de gasto para enlazar los cuatro niveles.
- La ley entregada como compilación de 36 páginas remite por enlace a los cuadros. Para ver las cifras de la sección se incluyó la reproducción del Diario Oficial alojada por la Rama Judicial. El Decreto 1477 procede de la copia de Presidencia preservada el 26 de noviembre de 2026. La Resolución 072 de 3 de enero de 2025 es un antecedente de otra vigencia y se excluyó del cálculo.

## Movimientos posteriores al corte

La [Resolución 301 del 8 de enero de 2026, art. 1, pp. 4 y 5](https://www.cnsc.gov.co/sites/default/files/documentos/res-301-modifica-la-res-015ene2026-desagregacioningreso.pdf) ajustó los ingresos para alinearlos con SIIF. Los cambios en acreditación (+934), intereses de mora (−1.693), servicios de empleo (+759), rendimientos financieros (−935) y recursos del balance (+935) suman cero. La [Resolución 1219 del 12 de febrero de 2026, art. 1, p. 3](https://www.cnsc.gov.co/sites/default/files/documentos/res-1219-del-12feb2026_modifica-res-015-y-301-de-2026_0.pdf) dividió servicios de empleo, por $76.721.455.490, entre uso de listas de elegibles ($5.023.524.900) y concurso de méritos ($71.697.930.590). Estos cambios pertenecen a revisiones posteriores. Ninguno altera el techo de los rubros del artículo segundo de la Resolución 015. La consulta debe distinguir los valores iniciales de la apropiación vigente y del saldo disponible.
