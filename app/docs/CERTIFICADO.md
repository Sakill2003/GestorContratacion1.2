# Proyecto del certificado de idoneidad y experiencia · F-GC-009

La aplicación prepara **un proyecto editable por contrato para la firma del Secretario General de la CNSC**. El archivo lleva la marca «PROYECTO SIN FIRMA» en el encabezado de cada página. La línea de firma queda en blanco sobre el nombre de quien ejerce el cargo. La descarga carece de efectos de expedición.

## Responsabilidades y soportes

- El área solicitante aporta los estudios previos, el objeto, el perfil, los requisitos de experiencia y la evaluación correspondiente.
- El Grupo de Talento Humano contrasta la hoja de vida en SIGEP con sus soportes. Verifica la situación de la planta y la información sobre formación y experiencia que sustentará el proyecto.
- El Secretario General confirma los datos y la competencia aplicable antes de la firma. El expediente debe conservar el documento efectivamente suscrito y sus soportes.
- El Grupo de Gestión Contractual recibe la documentación del trámite. Los antecedentes y las demás verificaciones a cargo de la Oficina Asesora Jurídica figuran por separado.

El procedimiento interno **P-GC-004, Contratación directa, versión 7.0 del 30 de noviembre de 2026**, identifica la validación del SIGEP y el trámite de la certificación en la página 6. En la página 7, la lista precontractual distingue la evaluación de experiencia, el certificado y la hoja de vida, ítems 8, 9 y 10. La página 11, actividad 7, diferencia las verificaciones de antecedentes y de la hoja de vida.

## Fundamento para la firma

Se cotejó el original institucional de la **Resolución CNSC 12315 del 7 de diciembre de 2026**. El artículo 3 comienza en la página 6. En la página 7, sus numerales 14 y 15 delegan en el Secretario General la certificación sobre personal de planta y la idoneidad y experiencia. El artículo 7 dispone la vigencia desde la expedición y deroga las normas contrarias. La huella SHA-256 de la copia interna cotejada es `7b1263e535dcd799a91949a6d685abf41a51716baa75f1765d50ec0409ac81e2`. La revisión se hizo con la fuente institucional. La aplicación conserva la cita y excluye del paquete ese PDF interno.

La confirmación del fundamento en la ficha debe identificar la Resolución 12315. El generador emplea la cita completa y evita trasladar al proyecto el texto de la antigua delegación. La fecha propuesta del documento puede diferir de la vigencia del contrato. Para emplear este modelo debe ser igual o posterior a la fecha del acto de delegación. Si cambia la competencia, corresponde cotejar la nueva fuente y actualizar la referencia que utiliza el modelo.

## Errores del formato recibido

El [archivo original](../backend/src/main/resources/estudios/F-GC-009.doc) quedó intacto. Dentro de `precontractual.zip` se llama `f-gc-009_certificado-de-idoneidad-y-experiencia_v5_20210930.doc`. El [listado público de modelos de la CNSC](https://www.cnsc.gov.co/formatos-o-modelos-de-contratos-o-pliegos-tipo) también muestra una entrada con la etiqueta v5. El encabezado del documento aportado indica **versión 6.0 del 30 de noviembre de 2021**. Su huella SHA-256 es `09a59321b7f262bfa8e3e1f7ffa5b3d558168072cdddc97cf9245235e594db8c`.

El texto histórico identifica a la Dirección de Apoyo Corporativo y remite a la [Resolución 3053 de 2021](https://doctrina.cnsc.gov.co/doctrina/repositorio/RESOLUCIONES_809.pdf#page=6). También menciona al área jurídica en la revisión de la hoja de vida en SIGEP. El proyecto adapta esos dos pasajes conforme a la distribución de funciones cotejada. El Secretario General conserva la competencia de firma. El error del modelo anterior se documenta para su corrección en el Sistema Integrado de Gestión (SIG).

El encabezado reproduce los datos identificativos y el logotipo del formato de referencia. La versión y la fecha allí consignadas pertenecen al original. El proyecto generado es una adaptación para revisión. El responsable del formato debe contrastar la copia controlada del SIG antes de adoptar la adaptación como plantilla institucional.

## Contenido y comprobación

La ficha reúne el nombre del Secretario General, el fundamento de la competencia, la fecha prevista, la referencia del contrato, su vigencia, la dependencia, su jefe, el objeto, el perfil, la experiencia requerida, el nombre y la cédula de la persona propuesta, su formación, la experiencia acreditada, la situación de planta y los nombres de quienes elaboran y revisan. Se incluye una equivalencia solo cuando el expediente la indique expresamente. El generador redacta una sola de las dos situaciones posibles de planta, inexistencia o insuficiencia.

El Word se genera con los datos del expediente. La aplicación necesita los soportes y la verificación humana para acreditar los hechos. El documento incluye una cédula. Conserve la copia en el expediente de acceso restringido.

La clase `CertificadoTest` comprueba los campos, la autoridad, la referencia de competencia, la integridad del original y la correspondencia del logotipo. Desde `backend`, la opción `mvn -Dtest=CertificadoTest -Dejemplo.certificado=certificado-ficticio.docx test` genera un ejemplo con nombres e identificación ficticios. Elija un nombre de archivo nuevo.
