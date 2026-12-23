# Qué instala la DTIC en cada equipo

**Gestor Integral de Contratación CNSC · 0.16.0 · Recepción técnica**

Spring Boot ejecuta la aplicación y el motor de verificación de requisitos mínimos para contratación de prestación de servicios. El navegador descarga la interfaz Angular con PrimeNG. PostgreSQL 16 conserva los expedientes y las revisiones. El servidor puede arrancar con todas las variables de IA ausentes.

| Puesto | Componentes necesarios | Uso y límites |
|---|---|---|
| Servidor de la DTIC | JDK 21, JAR con Angular y Spring Boot, PostgreSQL 16, originales anuales y proxy HTTPS | Aplica el control de acceso, la conciliación, el cálculo VRM-CPS/1.2 y la validación previa al CDP y a la entrega. El catálogo de programas está en el JAR. No se instala Python ni un modelo de IA. |
| Candidato | Navegador con acceso al Gestor | Carga los PDF que le corresponden, consulta observaciones y entrega nuevas versiones. |
| Área que redacta estudios | Navegador y una vía autorizada de asistencia para el numeral 4 | Puede usar la extensión de IA y un servicio local, intercambiar la consulta y la respuesta con una herramienta aprobada o emplear el servicio central opcional. Se revisa cada propuesta antes de adoptarla. |
| Operador de Talento Humano | Navegador administrado con la extensión de SIGEP II y el rol institucional habilitado en el portal | Habilita la pestaña, consulta una hoja de vida y coteja el resultado. Esta operación funciona sin IA. |
| Planeación, Apoyo Corporativo, Jurídica y Secretaría General | Navegador y perfil individual en el Gestor | Revisan evidencias y toman las decisiones que corresponden a su perfil. La firma y las actuaciones externas siguen a cargo de los funcionarios. |

## Consulta individual y VRM

1. En el punto de SIGEP II del expediente, Talento Humano puede elegir **Consultar al habilitar**. La aplicación comprueba durante cinco minutos si el operador habilitó una pestaña. La comprobación de disponibilidad no envía la cédula.
2. El operador se autentica directamente en SIGEP II con la cuenta institucional, cumple las verificaciones que pida el portal y habilita la vista de gestión de hojas de vida mediante la extensión. La contraseña y los códigos de acceso permanecen en el portal. El Gestor no los solicita.
3. La consulta pendiente se ejecuta una sola vez. Si ya se habilitó la pestaña, puede usar **Consultar en SIGEP II**. Se busca una coincidencia única y se vuelve a verificar la identidad en el detalle. Si faltan datos, hay varias coincidencias o cambia la vista, el operador debe revisar el resultado.
4. El motor Java procesa la información disponible y cruza formación, experiencia y funciones. El operador clasifica los períodos, confirma los hitos pertinentes y revisa las diferencias y los soportes. La Secretaría General conserva la decisión de idoneidad y la firma del certificado.

Para homologar, use una cuenta autorizada de prueba. Compare cada dato con el portal y compruebe el tratamiento de la sesión vencida, registros duplicados y vistas incompletas. Registre la versión del navegador y la extensión, el rol y el resultado sin copiar credenciales. Confirme los perfiles 2B y 3D y el corte del catálogo SNIES con Talento Humano. Consulte [VRM y SIGEP II](INTEGRACION-VRM.md) y las [pruebas del conector](CONECTOR.md).

## IA externa y alcance

La única finalidad de la extensión de redacción en esta versión es preparar el objeto y las obligaciones del numeral 4 del estudio previo. El enlace revisa la consulta y autoriza cada generación. El modelo y el servicio local deben ser provistos por la DTIC en los equipos que los requieran. La extensión de redacción se configura para un origen exacto del Gestor y un modelo local. No recibe acceso a la pestaña de SIGEP II. Las demás decisiones del flujo siguen sus reglas y perfiles.

Sin proveedor configurado pueden guardarse borradores. Para pasar el estudio a revisión formal debe incorporarse una propuesta de IA válida por una de las vías admitidas. La guía de [IA para estudios](IA-ESTUDIOS.md) detalla requisitos, pruebas, instalación y alternativas.

## Controles que debe verificar la entidad

La guía de [controles previos](CONTROLES-UI.md) explica la pantalla para cada rol. La configuración del piloto incorpora las actividades iniciales del P-GC-004 V7, páginas 2, 7 y 10. Para el control de Sala Plena se tomó como referencia el Acuerdo CNSC 323 del 26 de octubre de 2026, artículo 1, página 2, en relación con el artículo 3, numerales 14 y 15, del Acuerdo 075.

El cálculo compara el valor de cada estudio con 1.500 salarios mínimos mensuales de la vigencia. La cuantía obliga cuando supera ese valor. La igualdad por sí sola no activa el control. La dependencia indica si el objeto consiste en realizar un proceso de selección, si se trata de un contrato o convenio interadministrativo o si concurre otra causal. Jurídica verifica la clasificación y los soportes. Administración debe registrar el salario oficial y su norma antes de tramitar los controles. El salario ficticio de las pruebas no se instala.

La DTIC verifica los [pasos de instalación y reversión](../dtic/README.md). El área responsable de cada etapa debe confirmar los criterios en el ambiente institucional de aceptación antes de habilitar expedientes reales.
