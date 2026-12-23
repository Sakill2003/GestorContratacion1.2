# Trámite de disponibilidad por contrato

El director de Apoyo Corporativo recibe la solicitud de CDP para firma y trámite. El [F-GF-001](FORMATO-CDP.md) se genera como Excel por contrato. El Grupo de Gestión Financiera expide el certificado. La aplicación conserva el PDF expedido con su número y fecha. No asigna un número oficial ni firma o transmite documentos a SIIF Nación o SECOP II.

## Apertura de la vigencia

Si falta un requisito de la vigencia, la bandeja muestra el estado y las alertas antes de listar los contratos. El servidor vuelve a comprobar estos requisitos al abrir una ficha, guardar, decidir y descargar documentos.

- La ley de presupuesto o el acto nacional aplicable, el decreto de liquidación con su anexo y las dos resoluciones de la CNSC, adopción y desagregación, deben constar como PDF cotejados en la misma vigencia. Cada huella debe corresponder al tipo de acto y al año.
- La sección 3801 debe cuadrar al peso en los cuatro niveles, con ingresos, gastos, recursos, distribución de necesidades, otras afectaciones y techos conciliados. El informe requiere los doce cierres y las conformidades de Planeación y Apoyo Corporativo para la misma revisión.
- Una de las dos oficinas, Planeación o Apoyo Corporativo, debe registrar el soporte de aprobación de la [versión conciliada vigente del PAA](PAA.md). Las dos conformidades presupuestales permiten generar la versión. La autoridad competente aprueba el plan por separado.

## Requisitos de cada contrato

El contrato requiere una necesidad priorizada y un estudio previo vigente con Word y visto bueno jurídico. El trámite del certificado de idoneidad puede avanzar en paralelo. Consulte los [cuatro controles previos](CONTROLES-UI.md) en **Documentos → Abrir expediente → Controles previos**.

1. La necesidad figura con importe positivo en al menos una línea del PAA aprobado de la vigencia. Se excluyen las líneas **NO APLICA**.
2. El área acredita las cotizaciones, los precios históricos o ambas fuentes. Si usa solo históricos o invoca una excepción, justifica por qué prescinde de las cotizaciones.
3. El área aporta el estudio de mercado en PDF, incluso cuando justifica una excepción.
4. La aplicación compara el valor del estudio con el salario mínimo registrado para el año y evalúa la clasificación del contrato. Si se requiere Sala Plena, deben constar la ficha técnica, la certificación de Relatoría y el memorando 03 validado por Jurídica.

El abogado asignado puede revisar las evidencias del área mientras se aprueba el plan. Su visto bueno sobre los controles es independiente del visto bueno al estudio previo. Una vez habilitada la vigencia, los pendientes de cada contrato aparecen en su fila y en el detalle. Mientras haya pendientes, el sistema bloquea guardar la solicitud, generar el Excel y avanzar en el trámite. Se mantiene la devolución motivada cuando corresponda al estado y al rol.

## Participantes

El [procedimiento P-GC-004, versión 7 del 30 de noviembre de 2026](../backend/src/main/resources/estudios/P-GC-004-V7.pdf) establece la ruta de firmas en las páginas 1 y 2, los soportes en las páginas 6 y 7 y las actuaciones de revisión, expedición y recepción en las páginas 10 a 12.

| Paso | Actuación y estado registrado |
|---|---|
| Área solicitante | El enlace ve su dependencia, diligencia la solicitud y la guarda como BORRADOR. Tras enviar pasa a REVISION_OAJ. |
| Gestión Contractual | El abogado asignado a la dependencia revisa y registra la constancia de la intervención del coordinador. Pasa a CONTROL. |
| Punto de control | Para funcionamiento interviene el director de Apoyo Corporativo. Para inversión interviene el asesor de Planeación. El aval con constancia deja la solicitud PARA_FIRMA. |
| Firmas y trámite | Debe intervenir el ordenador del gasto competente de acuerdo con la cuantía. El director de Apoyo Corporativo coteja las firmas y la imputación y adjunta el PDF de la solicitud firmada. Queda RADICADA. |
| Recepción | El director incorpora el PDF del certificado expedido por Gestión Financiera, su número único en la vigencia y su fecha, igual o posterior a la solicitud. Queda EXPEDIDA. |

La intervención del coordinador, la competencia del ordenador y las firmas se comprueban mediante revisión humana de los soportes. La aplicación registra la constancia y el autor. No autentica firmas electrónicas. El [memorando y demás soportes](SOPORTES.md) se gestionan en el expediente. Los puntos 06 y 07 se incorporan desde el trámite de CDP. Solo se aceptan PDF de hasta 15 MiB con los controles técnicos del catálogo de soportes.

## Cálculo y revisiones

El importe contractual se toma del estudio en pesos enteros. La estimación redondeada del F-GF-004 actúa como límite. El área reparte el valor por línea del PAA, rubro y recurso de la necesidad. Se excluyen las líneas identificadas como NO APLICA. En funcionamiento se admite recurso 20 y usos 2.3.1 a 2.3.6. En inversión se admiten recursos 20 y 21 y usos 1.3.5 a 1.3.10. La persona responsable selecciona el uso pertinente.

Al enviar se reserva la porción del contrato dentro de la necesidad. El sistema descuenta las demás solicitudes en revisión, control, firma, radicadas y expedidas de la misma necesidad. Los borradores y devoluciones quedan fuera de la reserva. El plan ya compromete esas partidas en el informe institucional. Se evita descontarlas dos veces. La vigencia futura tiene saldo independiente y requiere la referencia de su autorización. La suma de los importes corrientes y futuros debe coincidir al peso con el contrato.

Las operaciones se serializan por vigencia. El historial conserva cada revisión, su autor, instante y constancia. Las devoluciones llevan motivo. Un cambio de la revisión del estudio o de la conciliación obliga a revisar los soportes antes de continuar. El área puede actualizar la solicitud hasta antes de la radicación. Si ya estaba radicada y pierde vigencia, el director puede devolverla. Si el certificado ya se expidió, debe regularizarse con Gestión Financiera. La aplicación bloquea su reutilización automática y conserva la evidencia.

## Verificación técnica

La ruta es `/api/{y}/cdp`. Los anexos se vinculan al estudio, a su revisión y a la huella de conciliación. La vista `v_soporte_cdp` entrega los soportes vigentes del estudio y el método `Cdp.vigente` requiere ambos documentos y la huella presupuestal indicada. Antes de entregar la carpeta se exigen la conciliación, la aprobación del PAA, la inclusión de la necesidad y la vigencia de las validaciones. La respuesta de la bandeja y del detalle identifica los pendientes del contrato en `controlesPendientes`. Las pruebas `CdpTest` cubren reparto, excesos de un peso, recursos, vigencias futuras, uso y fechas. `FormatoCdpTest` verifica el Excel. `ControlesPreviosTest` cubre, entre otros casos, el límite de Sala Plena, las fuentes mixtas y el acceso por perfil.
