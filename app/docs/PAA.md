# Versiones del Plan Anual de Adquisiciones

## De la necesidad al corte conciliado

El área captura su necesidad en la aplicación antes de la aprobación del plan. Puede comprobar su [F-GF-004](EXPORTACION.md) en Excel. La priorización incorpora una ficha al proyecto. El JSON de propuesta incluye las fichas priorizadas, independientemente de los filtros de pantalla, y mantiene la compatibilidad con el cliente anterior.

En **Conciliación → Distribución**, OAP y DAC revisan cada imputación y le asignan línea de PAA, rubro y recurso. Use el mismo identificador en las filas pertenecientes a la misma adquisición. Los identificadores son texto y conservan los ceros iniciales. Los importes se expresan en pesos enteros.

- La suma de las imputaciones actuales de una ficha debe coincidir con K. El saldo del rubro descuenta todas las imputaciones y demás afectaciones registradas, una sola vez.
- El valor de L se registra por separado. En una sola asignación se propone todo el importe futuro. Si divide la necesidad entre varias líneas o partidas, reparta L entre ellas. Registre el soporte de cada importe futuro. Si un reparto antiguo de varias partidas carece del desglose, vuelva a distribuirlo y conciliarlo. Un peso de diferencia impide el cierre. El CDP comprueba el saldo actual y el futuro de cada partida.
- NO APLICA exige justificación. Esos importes cuentan en el control de techos y quedan separados de las adquisiciones incluidas en el PAA.
- Las líneas se agrupan por identificador, sin duplicar el conteo de una necesidad que aporte varias imputaciones a la misma línea.

El Gestor exige los cuatro actos cotejados, los doce cierres por dependencia, las decisiones sobre fichas, las tarifas definitivas y el cuadre completo. La segunda conformidad de OAP y DAC sobre una misma revisión genera, en la misma transacción de PostgreSQL, la siguiente versión del plan conciliado. El servidor conserva la referencia del expediente presupuestal y la huella de la revisión conjunta.

## Consulta y aprobación institucional

En **Proyecto de PAA** se ven cierres, actos y conformidades de la vigencia actual. Cuando hay versiones, seleccione el corte que desea consultar. Pulse el identificador de la línea para revisar las imputaciones. La cifra principal excluye NO APLICA. La lista de fichas de la parte inferior sigue mostrando las necesidades priorizadas actuales.

**Descargar PAA en Excel** genera un libro de revisión interna con ocho hojas. Contiene el balance, las líneas, la distribución, los techos, los actos, los cierres, las conformidades y los soportes registrados. Los importes son valores fijos de la versión guardada. El archivo incluye una marca histórica cuando la versión ya dejó de coincidir con los insumos. El libro es para cotejo interno. La publicación en SECOP II corresponde al personal autorizado.

La aprobación se decide fuera del Gestor. Como criterio operativo del piloto, OAP o DAC pueden registrar una aprobación ya expedida sobre la versión conciliada vigente. Identifique el acto, la fecha y la evidencia del cotejo. Adjunte un PDF de hasta 15 MiB y confirme que se revisaron las líneas e importes. El sistema conserva la cuenta que hizo el registro y la huella del PDF. Los integrantes de Consolidación tienen acceso de consulta. El sistema no firma ni confiere competencia para aprobar el PAA.

Si se registra un documento equivocado, **Corregir registro** permite incorporar el soporte correspondiente, conservando el anterior y el motivo del ajuste. Si se modifica el presupuesto, la distribución o las necesidades, el corte anterior queda histórico. La aprobación anterior no se traslada a la nueva versión.

## Efecto sobre el contrato y el CDP

El registro de la aprobación de la versión vigente es obligatorio para habilitar la bandeja de [CDP](CDP.md). Si solo consta el cuadre con ambas conformidades, la bandeja señala que falta la aprobación. Tras registrarla, verifique en **Documentos → Abrir expediente → Controles previos** la versión del plan, la referencia de aprobación y las líneas de la necesidad.

La inclusión exige al menos una línea de esa necesidad con identificador distinto de **NO APLICA** e importe total positivo. Si falta, OAP y DAC deben revisar la distribución. Si la corrigen, deben volver a conciliar y registrar la aprobación correspondiente a la nueva versión. Una línea del PAA anterior o un identificador escrito en el borrador de la ficha no acreditan esa inclusión.

Los otros [controles previos](CONTROLES-UI.md) permiten preparar y revisar las fuentes de precios, el estudio de mercado y la intervención de Sala Plena mientras avanza la aprobación institucional. El sistema comprueba de nuevo el plan y los controles vigentes al tramitar el CDP y entregar la [carpeta de Gestión Contractual](ENTREGA.md).

## Actualización

La migración V12 agrega las tablas de cortes y soportes. Se recupera el corte anterior solo si aún coincide con los dos avales y supera los controles. Una revisión que ya no se puede reconstruir a partir de la información disponible conserva sus registros originales de conformidad. No se le asigna una nueva aprobación.