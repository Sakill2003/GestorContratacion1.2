# App de contratación CNSC — plan y bitácora

> Archivo para retomar el trabajo desde cualquier cuenta o chat. Se actualiza en cada cambio.
> Última actualización: 23-dic-2026.

## 0. Estado actual

- **Plan aprobado** por el usuario (22-dic-2026): D1 a D4 según la propuesta. **D5 sigue sin confirmar** (se cargó `PAA_2027_Consolidado_v30.xlsx`).
- **Etapa 1 terminada:** Gestor 0.16.0 compilado y corriendo en http://localhost:8080.
- **Etapa 2 terminada:** menú «Plan de necesidades», con los planes 2026 (647 líneas, $143.437.429.042) y 2027 (371 líneas, $35.984.414.685) cargados. 216 de 216 pruebas en verde.
- **Etapa 3 terminada:** estudio previo desde la línea del plan, revisión del enlace OAJ y carpetas. 217 de 217 pruebas en verde.
- **Etapa 4 terminada:** solicitud de CDP (F-GF-001) con las cuatro firmas, CDP y RP. 218 de 218 pruebas en verde.
- **Etapa 5 terminada:** evaluación de experiencia (F-GC-007) y certificado de idoneidad (F-GC-009). 220 de 220 pruebas en verde.
- **Etapa 6 terminada:** memorando de remisión automático. 222 de 222 pruebas en verde.
- **Etapa 7 terminada:** pantalla «Inicio» con pendientes, indicadores por dependencia, sugerencias y perfil Supervisor. 223 de 223 pruebas en verde.
- **Etapa 8 terminada:** recorrido completo de una contratación en una copia desechable (los cuatro documentos, firmas, CDP y RP) y guía en `GUIA_DE_USO.md`.
- **Ajustes pedidos el 22-dic-2026:** «Necesidades» fuera del menú. El estudio previo se diligencia en una pantalla con la forma del F-GC-003 (casillas sobre el texto fijo); se llena con el plan y el PAA (objeto, contratista, ID PAA, categoría → tarifa, honorario, meses/días, mes de inicio, proyecto y actividad) y con textos de ejemplo del estudio de referencia o del último estudio de la dependencia (en naranja). Con honorario, mes y plazo se calculan valor, plazo, vigencias y forma de pago. El Word sale sin instrucciones ni marca de borrador y el área puede subirlo ya firmado. Los actos del PEI/PAA/tabla solo se precargan para 2026.
- **Segunda ronda (22-dic-2026):** pantalla con el encabezado oficial (logo, Código, Versión, Fecha, Página); cada obligación en su casilla, con reglas en `estudios/reglas-obligaciones.json` (las BLOQUEA impiden enviar; las REVISE solo avisan); el área puede enviar el estudio firmado en PDF o Word; en 2027 se precargan memorando 2026RI004695, sesión del 17-dic-2026 y acta 102; el honorario por defecto es el de la tabla (Resolución 12983, art. 7), y se avisa si se cambia; se limpian XXXX y texto pegado del PDF. El formato es F-GC-003 V14, confirmado contra el PDF diligenciado.
- **Por revisar:** actas del PAA 2027 sin dato (quedan en blanco); enlaces 2027 según «DISTRIBUCIÓN 2027 (1).pdf»: 3000 Everardo, 5000 Carolina, 6000 Hamilton, 1200 Claudia, 4000 Felipe, 2200 Juan, 2100 Ana C., 1100 David (cuentas `prueba.<nombre>`); 1000, 2000, 2300 y 2400 no figuran y siguen con `prueba.juridica`, igual que todo 2026; un estudio de vigencia 2026 que pase a 2027 aún dice que no hay tabla 2027; las reglas de subordinación deben validarlas Jurídica.
- **Pendiente:** el usuario dijo «te voy a pasar el…» (mensaje cortado) sobre información a traer al estudio; más estudios previos de ejemplo.
- **Siguiente:** que el usuario pruebe; confirmar los supuestos pendientes y apagar el modo de pruebas antes de datos reales.
- **Observado en el estudio previo generado (por decidir):** conserva texto en rojo de la plantilla (opciones de «no hay personal de planta», notas de vigencias y de fracción de mes), «XXXXX/XXXX» en el numeral 3.2 y campos entre corchetes (objetivo, estrategia, meta, categoría, nivel).

### Cómo quedó la Etapa 2
- Carga: solo rol `OAP`, con revisión previa antes de aplicar. Guarda cada archivo como versión; conserva prioridades y líneas manuales.
- Líneas manuales: las crea el enlace (solo en su área) o Planeación; quedan con alerta.
- Prioridad Alta/Media/Baja: enlace (su área) o Planeación.
- El área ve solo sus líneas; OAP, DAC, Consolidación, SG y OAJ ven todas.
- Las fórmulas sin resultado del Excel 2027 las calcula la app.
- Código: `V15__plan_necesidades.sql`, `LibroNecesidades.java`, `PlanNecesidades.java`, `PlanNecesidadesTest.java`, `frontend/src/necesidades-plan.*`.
- Todavía **no** enlaza con estudios previos ni CDP; el menú antiguo (Necesidades, Conciliación, etc.) sigue visible hasta las etapas 3 y 4.

### Cómo quedó la Etapa 3
- Ruta: Plan de necesidades → abrir la necesidad → «Estudio previo» (solo el enlace del área).
- Del plan vienen objeto, valor, plazo, categoría y contratista (editables). El área diligencia descripción, NBC, forma de pago, póliza y obligaciones.
- Estados: Borrador → Enviado → Devuelto (con motivo) o Aprobado (el enlace OAJ carga el firmado, PDF o Word).
- Solo se envía si la jefatura OAJ ya designó enlace para el área (menú «Estudios previos», cuenta JEFEOAJ).
- Archivos en `documentos/<vigencia>/<área>/<NOMBRE> - <ID>/01_Estudio_previo/` (variable `GESTOR_DOCUMENTOS`); también quedan en la base.
- Word: formato F-GC-003 con marca «BORRADOR SIN FIRMA». Quedan para completar a mano en Word: acta/PEI, opción de personal de planta, fecha y «Proyectó».
- El «Estudios previos» antiguo del Gestor (con IA) ya no aparece en pantalla; su código sigue en el backend.
- Código: `V16__estudio_plan.sql`, `EstudioPlan.java`, `Carpetas.java`, `FormatoEstudio.delPlan`, `EstudioPlanTest.java`, `frontend/src/estudio-plan.*`.

### Cómo quedó la Etapa 4
- Ruta: Plan de necesidades → necesidad → «Solicitud de CDP». Exige el estudio previo aprobado.
- Firmas: área → enlace OAJ → Planeación (inversión, con código VB-AAAA-NNNNN) o Apoyo Corporativo (funcionamiento) → Secretaría General → DAC carga el CDP y el RP. Cualquiera en turno puede devolver con motivo; se reinicia en la firma 1.
- Consecutivo automático: 2026 desde **261117**, 2027 desde 270001, al inicio del objeto.
- Topes: saldo de la línea (columna saldo del plan; si no hay, vigencia actual), vigencia futura no mayor a la de la línea, vigencia actual ≥ 15 % de la futura, cupo VF por área si Planeación lo registra, centro de costos obligatorio por fila.
- Archivos en `02_Solicitud_CDP/Firma_…/` y `05_CDP_y_RP/`.
- **Supuestos por confirmar:** (1) una sola solicitud por necesidad; (2) numeración 2026 sigue la de la app CDP actual: si se siguen usando las dos a la vez habrá números repetidos; (3) no hay cifras de cupo VF por área, Planeación debe digitarlas; (4) rubro se escribe a mano.
- La firma es descargar, firmar y volver a cargar: la app verifica que sea un PDF y que no sea el mismo archivo, **no valida la firma**.
- El CDP antiguo del Gestor ya no aparece en pantalla; su código sigue en el backend.
- Código: `V17__solicitud_cdp.sql`, `SolicitudCdp.java`, `SolicitudCdpTest.java`, `frontend/src/solicitud-cdp.*`.

### Cómo quedó la Etapa 5
- Ruta: Plan de necesidades → necesidad → «Evaluación de experiencia», o el menú del mismo nombre. No exige estudio previo; si existe, toma de él objeto y nombre.
- El área llena datos y experiencias (entidad, funciones, fechas, tipo: profesional, profesional relacionada, relacionada, laboral). «Guardar y calcular» → descargar F-GC-007 → firma el jefe → cargar firmada (PDF o Word) → Secretaría General.
- Cálculo: cada periodo cuenta sus dos días extremos; simultáneos una sola vez; al sumar, mes de 30 días y año de 12 meses. La profesional se cuenta desde la **fecha de grado**.
- Secretaría General: coteja con SIGEP (**a mano**, la app no lee el SIGEP), marca el cotejo, genera el F-GC-009 y carga el firmado; o devuelve con motivo.
- Datos personales: solo ven la evaluación el área y la Secretaría General.
- Archivos en `03_Evaluacion_experiencia/`.
- **Supuestos por confirmar:** (1) la convención de cálculo de días; (2) si la terminación de materias (no el grado) debe iniciar la experiencia profesional, la app no lo contempla; (3) formación y experiencia requerida solo se precargan si el perfil coincide con una tarifa de la vigencia; (4) el certificado lo firma el Secretario General (Rafael Ricardo Acosta Rodríguez, editable).
- La pantalla antigua de soportes del Gestor (SIGEP/candidatos) no se conectó a este flujo.
- Código: `V18__evaluacion_plan.sql`, `Experiencia.java`, `EvaluacionPlan.java`, `FormatoExperiencia.generarPlan`, `EvaluacionPlanTest.java`, `frontend/src/evaluacion-plan.*`.

### Cómo quedó la Etapa 6
- Ruta: Plan de necesidades → necesidad → «Memorando», o el menú del mismo nombre.
- Exige: estudio previo firmado por Jurídica, solicitud de CDP firmada al menos por el área (no devuelta) y evaluación de experiencia firmada. La pantalla dice qué falta.
- Nombre y cédula salen de la evaluación; objeto y valor del estudio previo. No se editan aquí.
- El área solo escribe: líder que remite, cargo, elaboró y revisó. Descarga la plantilla diligenciada → firma → la carga (PDF o Word) → Secretaría General la ve y puede devolver con motivo.
- El ordenador del gasto se cambia con la variable `GESTOR_ORDENADOR` (`gestor.ordenador`). Ojo: la solicitud de CDP y el certificado traen su propio nombre editable.
- El número de radicado queda como «PENDIENTE DE RADICAR»; lo pone el sistema de correspondencia.
- La plantilla dice «contrato de prestación de servicios»: sirve para CPS, no para otras modalidades.
- Archivos en `04_Memorando/`. Código: `V19__memorando.sql`, `Memorando.java`, `FormatoMemorando.java`, `Firmado.java`, `MemorandoTest.java`, `frontend/src/memorando.*`.

### Cómo quedó la Etapa 7
- «Inicio» es la primera pantalla de todos los perfiles (menos Administrador, Talento Humano y candidato).
- **Le toca hoy:** documentos cuyo turno es del perfil; lo resuelto sale solo. Las alertas son de pantalla: **no se envían correos**.
- **Indicadores por dependencia:** necesidades, sin trámite, pendientes, nuevas (llegaron hace menos de 3 días), devueltas y días del más antiguo. El área ve la suya, el enlace OAJ las asignadas, los demás todas.
- **Sugerencias** (Supervisor, Planeación y el área): sin trámite o atrasada frente al mes de inicio, devuelta, 5 días o más detenida, sin contratista, saldo menor que el valor, vigencia futura sin cupo registrado, ID repetido. Una línea con saldo 0 y valor «solicitado» en el plan se considera ya tramitada por fuera.
- **Supervisor general** (rol nuevo): solo consulta Inicio y Plan de necesidades; no abre documentos.
- El memorando ahora tiene «Marcar como recibido» en Secretaría General.
- **Supuestos por confirmar:** los umbrales de 3 y 5 días (días corridos, no hábiles).
- Código: `V20__tablero.sql`, `Tablero.java`, `TableroTest.java`, `frontend/src/tablero.*`.

### Cuentas de prueba (solo local)

**Modo de pruebas (activo):** en el ingreso hay un desplegable «Entrar como» que abre cualquier cuenta `prueba.*` sin contraseña. Solo desde este equipo. Se apaga poniendo `GESTOR_PRUEBAS = 'false'` en `app/iniciar.ps1`; **apagarlo antes de usar datos reales o publicar la app**. Incluye `prueba.admin` (administrador). Los perfiles y contraseñas definitivos quedan para después.
`prueba.planeacion` (OAP), `prueba.area` (enlace de la Oficina Asesora de Planeación), `prueba.juridica` (enlace OAJ) `prueba.jefeoaj` (jefatura OAJ), `prueba.secretaria` (Secretaría General) y `prueba.financiera` (Apoyo Corporativo). Clave: línea `PRUEBA_CLAVE` de `secretos.env`. Se crean con `app/cuentas-prueba.sh`. Antes de uso real hay que desactivarlas.

### Cómo encender
Doble clic en `app/iniciar.bat` (dejar la ventana abierta). Usuario `admin`; la clave inicial está en `C:\Users\josem\herramientas-cnsc\secretos.env`, línea `GESTOR_ADMIN_INICIAL` (pide cambiarla al primer ingreso).

### Entorno (fuera de esta carpeta, en `C:\Users\josem\herramientas-cnsc\`)
JDK 21.0.13 (Microsoft), Maven 3.9.11, PostgreSQL 16.10 portátil (puerto 5433, datos en `datos-pg`), sin permisos de administrador. Bases `gestor` y `gestor_ensayo` (pruebas). El puerto 8810 lo usa la app CDP.

### Compilar y probar (Git Bash, desde `app/`)
`(cd frontend && npm ci && npm run build)`; luego en `backend`, con `JAVA_HOME` en el JDK 21:
`mvn -Densayo.pg=si -Dplantilla.fgf004="$PWD/../pruebas/F-GF-004-V4.xlsx" clean package`.
Para las pruebas con base, exportar las claves de `secretos.env` y `GESTOR_BD=jdbc:postgresql://127.0.0.1:5433/gestor_ensayo`, `GESTOR_USUARIO=gestor`, `GESTOR_HTTPS=false`. Detener el servidor antes de `clean`.

## 1. Encargo del usuario (resumen fiel)

App local (localhost) que une la herramienta de contratación (Gestor 0.16.0) con la app «Solicitud de CDP». La parte 1 de la necesidad del Gestor se reemplaza por la solicitud de CDP.

- Se alimenta del PAA y plan de necesidades 2026 y 2027. **Solo la Oficina de Planeación** carga y actualiza.
- Si la línea no existe, se puede crear a mano.
- Cada necesidad lleva un nivel de prioridad.
- Todo inicia eligiendo la necesidad: completa los campos y el profesional diligencia el resto. También se puede llenar a mano.
- Cuatro documentos, en este orden: estudio previo, solicitud de CDP, evaluación de experiencia y memorando.
- Todo se guarda en carpetas: **por área** y dentro **por nombre completo del contratista**, con subcarpetas por fase y por firma.
- KPIs por área (nuevas, pendientes, devueltas), que desaparecen al resolverse, y un perfil que ve todas las líneas con sugerencias para cada una.

## 2. Reglas de negocio

### 2.1 Estudio previo (F-GC-003 v14, Word)
1. El área elige la necesidad. Se traen: objeto, ID necesidad, ID PAA, valor/honorarios, plazo, categoría.
2. El profesional del área diligencia: descripción de la necesidad, NBC, forma de pago, póliza (sí/no) y obligaciones.
3. Se genera el Word.
4. El enlace de la Oficina Asesora Jurídica (uno designado por área) descarga, revisa y:
   - devuelve con motivo al área, o
   - sube el documento firmado, que queda en la carpeta.

### 2.2 Solicitud de CDP (F-GF-001 v11)
El área elige la necesidad, los valores y el solicitante; genera el formato, lo firma y lo sube. Cada paso: descargar → firmar → volver a cargar → alerta al siguiente. Se puede devolver con motivo.

| Paso | Inversión | Funcionamiento |
|---|---|---|
| Firma 1 | Área solicitante | Área solicitante |
| Firma 2 | Enlace OAJ | Enlace OAJ |
| Firma 3 | Oficina Asesora de Planeación (registra código de viabilidad) | Dirección de Apoyo Corporativo (visto bueno) |
| Firma 4 | Ordenador del gasto (Secretario General) | Secretario General |
| Cierre | Dirección de Apoyo Corporativo sube el CDP (y el RP) | igual |

Nota: en el dictado de funcionamiento se dijo «al tratarse de recursos de inversión»; se interpreta como **funcionamiento**.

Validaciones que se traen de la app CDP: valor ≤ saldo de la línea, mínimo 15 % de la vigencia en curso en vigencias futuras, cupo VF por área, centro de costos y consecutivo asignado por el servidor.

### 2.3 Evaluación de experiencia (F-GC-007 v6, Word)
- Prellenado: nombre, cédula, objeto, perfil, experiencia requerida (del estudio previo).
- Editable: formación, título, fecha de grado, experiencias (entidad, cargo/objeto, fecha inicio y fin, tipo P / R / L).
- Calculado: años, meses y días por fila y totales. Los periodos simultáneos se cuentan una sola vez.
- El área descarga, firma el jefe (con Elaboró y Revisó) y carga.
- Secretaría General lo consulta para cotejar contra la hoja de vida SIGEP y generar el certificado de idoneidad (F-GC-009).

### 2.4 Memorando (plantilla Memorando.docx)
- Automático. **PARA:** Dr. Rafael Ricardo Acosta Rodríguez, Secretario General, ordenador del gasto (editable en configuración).
- **DE:** nombre y cargo del líder del área solicitante (lo único que cambia a mano).
- Nombre, cédula, objeto y valor vienen de los documentos anteriores.

### 2.5 KPIs y bandejas
- Cada rol ve su bandeja: lo que le toca hoy. Lo resuelto sale.
- KPIs por área: nuevas solicitudes, pendientes por paso, devueltas, días en trámite.
- Perfil supervisor: todas las líneas, con sugerencias automáticas (sin trámite, sin contratista, devuelta, saldo insuficiente, ID repetido, VF sin soporte, atrasada frente al mes de inicio).

## 3. Roles

Planeación (carga plan y firma viabilidad) · Área solicitante (enlace y jefe) · Enlace OAJ (por área) · Dirección de Apoyo Corporativo · Secretario General (ordenador y certificado) · Supervisor general (ve todo) · Administrador.

## 4. Carpetas de documentos

```
documentos/<vigencia>/<área>/<NOMBRE COMPLETO DEL CONTRATISTA> - <ID necesidad>/
  01_Estudio_previo/
  02_Solicitud_CDP/Firma_1_Area/ Firma_2_Juridica/ Firma_3_.../ Firma_4_Ordenador/
  03_Evaluacion_experiencia/
  04_Memorando/
  05_CDP_y_RP/
```
El nombre sale de «Contratista actual» del plan o lo escribe el área; si aún no hay, la carpeta queda como `SIN ASIGNAR - <ID>` y se renombra. No se sobrescribe: cada devolución genera una versión nueva.

## 5. Base técnica

**Recomendado:** continuar sobre el Gestor 0.16.0 (Java 21, Spring Boot, PostgreSQL 16, Angular 21). Trae generadores de F-GC-003, F-GF-001 y F-GC-007, roles, bandejas, soportes y pruebas.

| Se reutiliza | Se cambia | Se aparta del flujo |
|---|---|---|
| Ingreso y roles, generadores de formatos, carga de PDF, historial y devoluciones | Importador del plan, flujo de firmas, carpetas en disco, KPIs, memorando, prioridad | Conciliación OAP/DAC, actos presupuestales, 4 controles previos, soportes del candidato, IA, SIGEP asistido |

Equipo hoy: hay Node 24, Python 3.14 y JDK **17**. **Faltan** JDK 21, Maven y PostgreSQL 16 (hay que instalarlos).

Alternativa sin instalar: rehacer en Python + SQLite. Es más liviano pero se pierde casi todo el código del Gestor.

## 6. Etapas

1. **Base:** copiar el código a `app/`, instalar herramientas, compilar y correr las pruebas tal como está.
2. **Plan:** importador 2026/2027 solo para Planeación, con versiones, líneas manuales y prioridad.
3. **Estudio previo** con revisión OAJ y carpetas.
4. **Solicitud de CDP:** flujo de 4 firmas y cierre, con las validaciones de la app CDP.
5. **Evaluación de experiencia** y certificado.
6. **Memorando.**
7. **KPIs, alertas y vista de supervisor.**
8. **Recorrido completo** con datos de prueba, guía de uso y arranque con un clic.

Las alertas serán dentro de la app (no correo) en la primera versión. «Firmar» significa descargar, firmar por fuera y cargar el PDF; la app no valida firmas.

## 7. Decisiones pendientes del usuario

| # | Decisión | Propuesta |
|---|---|---|
| D1 | ¿Seguir con la base Java del Gestor e instalar JDK 21, Maven y PostgreSQL? | Sí |
| D2 | ¿Los controles extra del Gestor se apartan del flujo? | Sí, quedan apagados |
| D3 | ¿La solicitud de CDP exige estudio previo ya aprobado? | Sí. La evaluación puede avanzar en paralelo |
| D4 | ¿Quién pone la prioridad y con qué niveles? | El área: Alta / Media / Baja; Planeación puede cambiarla |
| D5 | ¿`PAA_2027_Consolidado_v30.xlsx` es la versión aprobada? | Confirmar |

## 8. Hallazgos en los insumos

- 2026: hoja `PAA 2026` (149 filas en la hoja) y `Plan_Necesidades` (647 necesidades, 149 ID PAA). Trae además SIIF, solicitudes históricas y centros de costo.
- 2027: solo `Plan_Necesidades` (371 líneas, 50 ID PAA), sin hoja PAA.
- 2027: las columnas de valor son **fórmulas sin resultado guardado**; leídas por programa salen vacías. Hay que abrirlo y guardarlo en Excel, o la app calcula los valores.
- 2027: el ID de necesidad **26034 está repetido** (3 filas). Planeación debe corregirlo.
- 2027: 42 líneas sin ID PAA y 1 sin modalidad.
- 2026: la necesidad 26227 tiene la vigencia en 0; la fila 608 (ID PAA 26145) no tiene ID de necesidad y entró como `SIN-ID-608`.
- 2027: su hoja LEEME marca las vigencias futuras de Planeación y Jurídica como **provisionales**.

## 9. Dónde está cada cosa

- Esta carpeta: los 4 ZIP del Gestor, los 2 Excel y `APP_SOLICITUD_CDP_COMPLETA.md`.
- Código de la app CDP: `C:\Users\josem\Downloads\PLANEACION\app-fuente\` (reglas en `reglas.py`, `validaciones.py`, `saldo.py`).
- **Código de trabajo: `app/`** (copia del 0.16.0). Original intacto: dentro de `02-CODIGO-FUENTE-*.zip` → `Gestor-0.16.0-Codigo.zip`.
- Formatos (F-GC-003, 007, 009, F-GF-001, Memorando): en el código, `backend/src/main/resources/estudios/formatos.zip`.
- JAR ya compilado: `01-PARA-DTIC-*.zip`.

## 10. Bitácora

| Fecha | Cambio |
|---|---|
| 22-dic-2026 | Revisión de insumos y redacción del plan. Sin código ni instalaciones. Auditoría Astra: puente apagado. |
| 22-dic-2026 | Plan aprobado. Etapa 1: código en `app/`, herramientas instaladas, compilación y 213/213 pruebas, arranque local y ingreso verificado. Añadidos `app/iniciar.ps1`, `app/iniciar.bat` y `app/fuentes/` (PDF presupuestales). |
| 22-dic-2026 | Etapa 2: importador del plan, líneas manuales, prioridad y pantalla. Cargados 2026 y 2027. 216/216 pruebas. Creadas dos cuentas de prueba locales. |
| 22-dic-2026 | Etapa 3: estudio previo desde el plan, revisión OAJ, carpetas y Word F-GC-003. 217/217 pruebas; recorrido verificado sobre una copia de la base, luego borrada. Cuentas de prueba de OAJ. |
| 22-dic-2026 | Etapa 4: solicitud de CDP con cuatro firmas, topes, consecutivo, CDP/RP y carpetas. 218/218 pruebas; recorrido en copia de la base, luego borrada. Cuentas de prueba de SG y DAC. |
| 22-dic-2026 | Etapa 5: evaluación de experiencia con cálculo, firma del jefe, revisión de Secretaría General y certificado de idoneidad. 220/220 pruebas; recorrido en copia de la base, luego borrada. |
| 22-dic-2026 | A pedido del usuario: desplegable de perfiles en el ingreso (modo de pruebas, sin contraseña). `IngresoPruebas.java`. 221/221 pruebas. |
| 22-dic-2026 | Etapa 6: memorando automático con datos de los documentos anteriores, firma, remisión y devolución. 222/222 pruebas. |
| 22-dic-2026 | Etapa 7: tablero con pendientes, indicadores, sugerencias, perfil supervisor y recibo del memorando. 223/223 pruebas. Cuenta prueba.supervisor. |
| 22-dic-2026 | Etapa 8: recorrido completo, guía de uso y correcciones de redacción en certificado y evaluación (artículo antes de la dependencia, punto repetido, nota de plantilla en rojo). 223/223 pruebas. |
| 22-dic-2026 | Estudio previo según el ejemplo del usuario: pantalla igual al formato, precarga desde plan/PAA y ejemplos, cálculo de pagos, envío firmado, «Necesidades» oculto. 225/225 pruebas. |
| 22-dic-2026 | Obligaciones separadas con reglas de subordinación, Word firmado aceptado, tabla 2027 precargada, encabezado oficial y limpieza de texto pegado. 226/226 pruebas. |
| 22-dic-2026 | A pedido del usuario se designó el enlace jurídico de prueba en todas las dependencias (2026 y 2027); ya se puede enviar el estudio. |
| 22-dic-2026 | Enlaces jurídicos 2027 asignados según la distribución entregada por el usuario; cuentas de prueba creadas en cuentas-prueba.sh. |
| 22-dic-2026 | Solicitud de CDP precargada: responsable y cargo de la dependencia, profesional de contratación (enlace jurídico), observaciones, rubro (según CDP 2026 de SIIF), uso 1.3.8 / 2.3.4, centro de costos, convocatoria/despacho (`resources/cdp/catalogo-cdp.json`, datos de la hoja «Dependencias» del plan 2026). Fecha: primer día hábil de la vigencia si se prepara antes. **Confirmar** rubros 2027, uso del gasto y responsables. |
| 22-dic-2026 | Cambio de regla pedido por el usuario: el área prepara los 4 documentos a la vez y los envía juntos (menú «Enviar documentos»). Estudio y CDP van al enlace OAJ; evaluación y memorando a Secretaría General. Controles que pasan al paso siguiente: la OAJ firma el CDP solo con el estudio aprobado; SG recibe el memorando solo con el estudio aprobado; el valor del CDP debe coincidir con el del estudio. Los envíos individuales siguen disponibles. |
| 22-dic-2026 | Contratista: entra sin cuenta con un código que genera el área («Soy contratista», o `http://localhost:8080/#contratista`), carga los 14 soportes P-GC-004 (+4 opcionales) en PDF con confirmación; lo que la entidad ya produjo en el sistema (04, 06–09) aparece marcado. Menú «Carpetas de contratistas» (reemplaza «Documentos»): carpeta completa por etapas y lista de chequeo con Aprobar / Devolver / No aplica. `PortalContratista.java`, `V21__portal_contratista.sql`, `portal.*`, `carpetas.*`. **Decidido por el usuario (22-dic-2026):** el contratista ve y puede cargar los 14 (por norma solo aporta 10, 11, 13 y 14). Para usarlo desde otro equipo falta publicar la app (hoy solo localhost). |
| 23-dic-2026 | Cargado `david Santiago.xlsx` (vigencia 2026, hoja `Plan_Necesidades`) en el aplicativo activo (`http://127.0.0.1:8081`, BD `gestor_drive`) mediante la API con `prueba.planeacion`: 647 líneas, $143.437.429.042, 0 repetidos, 0 sin dependencia, 0 sin valor. |
| 23-dic-2026 | Poblado `contratista` en `linea_plan.datos` (vigencia 2026, BD `gestor_drive`) cruzando `Solicitudes` (`CC_CONTRATISTA`) y `Solicitudes_distribucion` (`CONTRATISTA`) de `david Santiago.xlsx`: 550 de 647 líneas actualizadas (las 97 restantes no tienen nombre en esas hojas). Pendiente opcional: actualizar `LibroNecesidades.java` para hacer este cruce automáticamente al importar. |
| 23-dic-2026 | Asignados los enlaces jurídicos OAJ en `reparto_juridico` (BD `gestor_drive`) por `prueba.jefeoaj`: todas las 12 dependencias de 2026 con `prueba.juridica`, y 2027 según la distribución documentada (3000 Everardo, 5000 Carolina, 6000 Hamilton, 1200 Claudia, 4000 Felipe, 2200 Juan, 2100 Ana C., 1100 David; 1000/2000/2300/2400 con `prueba.juridica`). |
| 23-dic-2026 | A pedido del usuario (solo para pruebas), se copió el plan 2026 (`carga_plan` + 647 líneas activas con `contratista`) a vigencia 2027 en `gestor_drive`. |
| 23-dic-2026 | Reiniciados los saldos de ejecución **solo en la copia de prueba 2027** (`solicitado=0`, `comprometido=0`, `obligado=0`, `saldo=actual/total`) en `gestor_drive` para permitir probar el flujo completo de Solicitud de CDP; la vigencia 2026 conserva sus saldos reales del Excel. |
| 23-dic-2026 | Ajustado el saldo de la necesidad `26410` en **2026** (`solicitado=0`, `saldo=117284000`) en `gestor_drive` para que el usuario pueda probar el guardado y envío de la Solicitud de CDP en 2026. |
| 23-dic-2026 | Ronda integral de correcciones sobre Angular + Spring Boot + PostgreSQL (migración `V22__mejoras_flujo.sql` aplicada): (1) desocultado módulo `Necesidades` y ocultado `Memorando`; (2) `PdfFormato.java` (PDFBox 3) para generar todos los formatos en PDF y devolver siempre el último PDF firmado cargado en el flujo (`EstudioPlan`, `SolicitudCdp`, `EvaluacionPlan`); (3) prioridad predictiva (tutelas, atención al ciudadano, contratación, jurídico); (4) cédula del contratista como ID desde la necesidad con búsqueda automática; (5) visibilidad de estudio previo devuelto restringida hasta `APROBADO`; (6) catálogo `centros-costo.json` extraído de `david Santiago.xlsx` (50 códigos) con descripción en vivo y confirmación al agregar/guardar múltiples centros de costo; (7) eliminados soportes #1 y #2 (y #5 memorando) en el portal del contratista; (8) reemplazo de «jefe de área/dependencia» por «responsable de área»; (9) portal del contratista con barra de progreso general (incluyendo cierre OAJ), campos estructurados (estudios, experiencia laboral, certificación médica) y alarma/declaración bajo juramento al enviar; (10) cierre y radicación definitiva desde `OAJ`/`JEFEOAJ` en `Carpetas de contratistas`. Compilado frontend + backend y reiniciado en `http://127.0.0.1:8081`. |
| 23-dic-2026 | Agrupadas las mensualidades completas por vigencia en `PlazoEstudio.java` (Forma de pago del estudio previo): un primer pago proporcional por los días trabajados y un solo literal con los meses completos (ej. «diez (10) mensualidades vencidas, cada una por la suma de..., correspondientes a los meses de febrero a noviembre de 2027»). |
| 23-dic-2026 | Ajustado el saldo de prueba de las líneas `26411` y `26412` en vigencia `2027` (`$111.034.000` → `$118.584.259`) en `gestor_drive`, ya que el cálculo con la tabla de honorarios 2027 supera el presupuesto 2026 copiado. |
| 23-dic-2026 | Corregida generación inicial del PDF F-GF-001 en `SolicitudCdp.java` (`distribucion`/`centroCostos`/`valor`/`cargo`/`observaciones` en lugar de claves viejas) y agregado enlace/botón directo al último PDF firmado (`ultimoFirmado`) dentro de la tarjeta «Su turno» en `solicitud-cdp.html` para asegurar un único documento acumulado en cada firma. |
| 23-dic-2026 | Creado `MANUAL_DE_USUARIO.pdf` (4 páginas, PDFBox 3) explicando el aplicativo, perfiles, flujo completo de la información, guía módulo a módulo, motor VRM, arquitectura y checklist de producción. Eliminado el borrador en `.md` a pedido del usuario. Commit y push a `https://github.com/Sakill2003/GestorContratacion1.2.git`. |
