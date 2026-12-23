# Descarga de necesidades por dependencia · F-GF-004 V4

En **Necesidades**, seleccione la vigencia y pulse **Descargar F-GF-004**. La persona enlace recibe la información de su propia dependencia. Planeación, Apoyo Corporativo y el equipo de consolidación eligen una dependencia antes de descargar. El archivo refleja los registros guardados en la aplicación en el momento de la consulta. Los cambios sin guardar quedan fuera.

La descarga incluye las fichas activas en borrador, enviadas, devueltas y priorizadas. Las fichas archivadas quedan fuera. El orden es el de prioridad y, en caso de empate, el identificador interno. Las prioridades sin definir aparecen al final. Una dependencia sin fichas activas recibe la plantilla vacía con su cabecera. Descargar el Excel no modifica el estado de las solicitudes ni aprueba el plan.

## Cómo verificar el archivo

- **F-GF-004** conserva las columnas institucionales A a U. D6 muestra la fecha de descarga en Bogotá, E7 la dependencia solicitante y E8 el incremento configurado para la proyección. La vigencia y el número de fichas se muestran en la cabecera. El ítem de A proviene de la ficha. Si falta, se usa el orden de exportación. C conserva el ID PAA y D la referencia del año anterior. Los identificadores guardados como texto conservan sus ceros iniciales.
- **Control** permite localizar cada fila por su número de Excel y por el ID interno del gestor. Muestra estado, prioridad, tipo, gasto, perfil, año de la tarifa, fecha de elaboración de la ficha, importes registrados, avisos, pendientes y revisión. Esta hoja conserva los datos de la descarga aunque después se editen las celdas del formato. Las observaciones del área permanecen intactas en U.
- **Instructivo** y **CLASIFICADORES** se conservan en el libro. La última hoja mantiene la visibilidad oculta de la plantilla. La dependencia se toma del catálogo institucional de la aplicación. La lista de la plantilla original puede contener denominaciones anteriores.

## Importes y fórmulas

| Celdas | Tratamiento |
| --- | --- |
| I | Honorario mensual de la ficha de personal, sin redondeo. Se avisa si difiere de la tarifa de referencia o falta el perfil. |
| E8 | Tasa del escenario si se proyecta con una tabla anterior. Se usa cero para una tabla del mismo año o un escenario aún sin definir. Se advierte cuando la referencia está pendiente o es proyectada. |
| K y L | En personal con duración en meses se conservan el redondeo al millar de K y el cálculo de vigencia futura de L. Para bienes, servicios y registros aún sin clasificar se escriben los importes guardados por vigencia. |
| J y T | J suma K y L. T resta R y S a K. Una diferencia en T exige revisar los costos. |
| M a U | Se conserva la información de actividad, producto, proyecto, concepto, contratista actual, costos y observaciones de la ficha autorizada. |

La plantilla original tiene ocho filas y presenta J12 y K12 vacías. La copia repone las fórmulas que corresponden a esa fila y extiende la tabla `Tabla8` y su filtro al último registro. Se conserva el nombre `INCREMENTOVF` de E8. Los resultados se escriben con cálculo decimal y el libro solicita recálculo al abrirlo en Excel.

Si una ficha de personal tiene otra unidad o sus importes guardados no se reproducen al aplicar la fórmula mensual, la copia conserva K y L como valores registrados y lo señala en **Control**. Esto evita convertir, por ejemplo, una duración en días en el mismo número de mensualidades. Si el plazo supera diciembre, la fórmula institucional puede computar el excedente en K y de nuevo en L. Revise la advertencia de la ficha, las vigencias y la autorización aplicable antes de enviar. Véase [el análisis de las fórmulas y tarifas](HONORARIOS.md).

## Acceso y límites

La ruta `GET /api/{y}/necesidades/exportar?area={codigo}` admite vigencias de 2026 a 2100. El enlace puede omitir el código y solo puede acceder a su propia dependencia. Los roles OAP, DAC y CONSOLIDADOR deben indicar una dependencia válida. Los demás roles, incluidos los candidatos, carecen de acceso. La consulta se filtra por vigencia y área directamente en PostgreSQL. La bitácora conserva usuario, vigencia, código, cantidad de fichas y huella SHA-256 del XLSX.

El archivo se entrega completo o se informa el impedimento. El máximo es de 3.000 fichas activas por dependencia y vigencia y 32.767 caracteres por celda. El proceso rechaza las cifras que exceden la precisión numérica admitida por Excel. Las cadenas ingresadas por el usuario se escriben como texto, incluidas las que comienzan por un signo igual. El archivo contiene información interna de planeación y puede incluir contratistas actuales. Mantenga el mismo alcance de acceso que en el gestor.

La actualización ordinaria se realiza en la aplicación. La importación excepcional de un avance tiene controles independientes de tamaño, cantidad de celdas y duplicados. Solo lee la hoja **F-GF-004** e informa la presencia de hojas adicionales. El archivo de descarga no es un mecanismo de sincronización ni de restauración de la base.

## Procedencia y pruebas

La [plantilla de referencia](../backend/src/main/resources/necesidades/F-GF-004-V4.xlsx) corresponde a F-GF-004 V4 del 29 de octubre de 2026. Su huella SHA-256 es `1ca8e9a1dc698dcbc85dca3674ec41404f231a8f07e7e4c6c037d363a8e4bba1`.

Desde `backend`, `mvn -Dtest=FormatoNecesidadesTest -Dejemplo.fgf004=ejemplo-necesidades.xlsx test` genera una muestra en una ruta nueva. Las pruebas verifican fórmulas y valores, ampliación, perfiles, lectura de la copia, cruce de vigencias, textos y límites. `ExportacionNecesidadesTest` se habilita con `-Densayo.pg=si` exclusivamente en la base de ensayo PostgreSQL. Verifica permisos, orden, archivadas, trazabilidad y aislamiento entre vigencias y dependencias.
