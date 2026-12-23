# Manual de Usuario — Gestor Integral de Contratación CNSC

> **Versión del aplicativo:** Piloto `0.16.0` (con migraciones hasta `V22__mejoras_flujo.sql`)  
> **Arquitectura:** Angular 21 + PrimeNG · Spring Boot 3.5 (Java 21) · PostgreSQL 16  
> **Última actualización:** 23 de diciembre de 2026

---

## 1. ¿Qué hace este aplicativo?

El **Gestor Integral de Contratación CNSC** centraliza la **etapa precontractual** de la Comisión Nacional del Servicio Civil desde la planeación de la necesidad hasta la radicación y cierre del expediente por parte de la Oficina Asesora Jurídica (OAJ):

- Se alimenta del **Plan de Necesidades** (Excel de Planeación, hoja `Plan_Necesidades` y cruce con `Solicitudes` / `Solicitudes_distribucion` para los contratistas).
- Permite **gestionar todo el expediente en un solo lugar**: Plan de necesidades, Necesidades, Estudios previos (`F-GC-003 V14`), Solicitud de CDP (`F-GF-001 V11`), Evaluación de experiencia (`F-GC-007 V6`), Certificado de idoneidad (`F-GC-009`), Portal del contratista y Carpetas de contratistas.
- **Todos los formatos se descargan en PDF** (generados con Apache PDFBox 3). Una vez se carga un PDF firmado en el flujo, la siguiente dependencia recibe **directamente ese último PDF firmado** para agregar su firma sobre un único documento acumulado.
- **El Memorando quedó oculto** y **los soportes #1 y #2 fueron excluidos** de la lista del contratista.
- El proceso **finaliza cuando la OAJ radica y cierra el proceso**, lo que actualiza automáticamente la barra de progreso del contratista.

---

## 2. Acceso al aplicativo

### Encender el aplicativo (local)
- **Dirección local:** `http://localhost:8081` (o `http://127.0.0.1:8081`).
- **Base de datos:** PostgreSQL 16 (`gestor_drive`).
- **Variables de entorno principales:** `GESTOR_BD`, `GESTOR_USUARIO`, `GESTOR_CLAVE`, `GESTOR_DIRECCION`, `GESTOR_PUERTO`, `GESTOR_HTTPS`, `GESTOR_PRUEBAS`, `GESTOR_FUENTES`, `GESTOR_DOCUMENTOS`.

### Modo de pruebas (solo entorno local)
En la pantalla de ingreso aparece el desplegable **«Entrar como»** para probar cualquier perfil sin contraseña (solo funciona con `GESTOR_PRUEBAS=true` desde `localhost`).

> **Importante:** Antes de pasar a producción con datos reales, apague el modo de pruebas (`GESTOR_PRUEBAS=false`) y cree las cuentas definitivas con contraseñas personales.

### Acceso de contratistas (sin cuenta)
El contratista **no necesita usuario ni contraseña**:
1. El enlace del área abre **Carpetas de contratistas**, entra a la carpeta del contratista y pulsa **«Dar acceso al contratista»**.
2. El sistema genera un código único de un solo uso (formato `XXXXX-XXXXX`).
3. El contratista abre la pantalla de ingreso y elige **«Soy contratista»** (o entra a `/#contratista`), digita el código y accede únicamente a su expediente.

---

## 3. Perfiles y permisos

| Perfil | Cuenta de prueba | Qué ve y qué hace |
|---|---|---|
| **Oficina Asesora de Planeación (OAP)** | `prueba.planeacion` | Carga y actualiza el Excel del plan (`Plan_Necesidades`), ve todas las dependencias, aplica prioridad predictiva, registra firma 3 de CDP en inversión, gestiona cupos VF y consulta módulos de `Necesidades`, `Por dependencia`, `Conciliación` y `Proyecto de PAA`. |
| **Enlace de área solicitante** | `prueba.area` | Ve únicamente las líneas de su dependencia. Asigna **cédula y nombre** del contratista, diligencia **Estudio previo**, **Solicitud de CDP** y **Evaluación de experiencia**, envía documentos, genera código de acceso para el contratista y revisa sus soportes. |
| **Jefatura de la OAJ** | `prueba.jefeoaj` | Asigna qué abogado (`OAJ`) es el enlace jurídico de cada dependencia por vigencia (en **Estudios previos**). Puede consultar y **radicar/cerrar** procesos en **Carpetas de contratistas**. |
| **Enlace de la OAJ** | `prueba.juridica` (y enlaces 2027) | Revisa **Estudios previos** de sus dependencias asignadas (aprueba con firma o devuelve con motivo), registra **Firma 2** del CDP, revisa soportes y **radica/cierra** el proceso en **Carpetas de contratistas**. |
| **Secretaría General (SG)** | `prueba.secretaria` | Registra **Firma 4** (ordenador del gasto) del CDP, revisa la evaluación de experiencia y expide el certificado de idoneidad (`F-GC-009`), y consulta **Carpetas de contratistas**. |
| **Dirección de Apoyo Corporativo (DAC)** | `prueba.financiera` | Registra **Firma 3** del CDP para funcionamiento, carga el **CDP expedido** y el **RP** (en PDF), y consulta módulos presupuestales. |
| **Supervisor general** | `prueba.supervisor` | Solo consulta **Inicio** (indicadores y sugerencias) y **Plan de necesidades**. |
| **Administrador** | `prueba.admin` | Gestión de **Accesos** (cuentas/contraseñas) y **Honorarios**. |

---

## 4. Flujo completo de la información

```mermaid
flowchart TD
    A["1. Planeación (OAP): Carga Excel Plan_Necesidades"] --> B["2. Plan de necesidades / Necesidades"]
    B --> C["Prioridad predictiva + Cédula y contratista"]
    C --> D["3. Área solicitante: Estudio previo (F-GC-003 V14)"]
    D -->|Envía PDF firmado o sin firma| E["Enlace OAJ revisa Estudio previo"]
    E -->|Devuelve con motivo| D
    E -->|Aprueba y carga PDF firmado| F["Estudio APROBADO (visible a otras áreas)"]

    C --> G["4. Área solicitante: Solicitud de CDP (F-GF-001 V11)"]
    G -->|Firma 1: Área carga PDF| H["Firma 2: Enlace OAJ (descarga PDF firmado)"]
    H -->|Firma 2 PDF| I["Firma 3: Planeación (Inversión) / Apoyo Corp. (Funcionamiento)"]
    I -->|Firma 3 PDF| J["Firma 4: Ordenador del gasto (SG)"]
    J -->|Firma 4 PDF| K["DAC carga CDP expedido y RP (PDF)"]

    C --> L["5. Área solicitante: Evaluación de experiencia (F-GC-007 V6)"]
    L -->|Envía PDF firmado| M["Secretaría General: Coteja y certifica (F-GC-009)"]

    C --> N["6. Portal del contratista (código XXXXX-XXXXX)"]
    N -->|Datos estructurados + PDFs + Juramento| O["Carpetas de contratistas"]
    O -->|Revisión área / OAJ| P["7. Radicación y cierre por OAJ"]
    P --> Q["Barra de progreso del contratista: PROCESO CERRADO"]
```

---

## 5. Guía paso a paso por módulo

### 5.1 Inicio (Tablero)
Primera pantalla tras ingresar. Muestra:
- **Le toca hoy:** documentos cuyo turno corresponde al perfil actual. Cuando se atienden, salen automáticamente.
- **Indicadores por dependencia:** total de necesidades, sin trámite, pendientes, nuevas (últimos 3 días), devueltas y antigüedad del más atrasado.
- **Sugerencias automáticas:** alertas por atraso frente al mes de inicio, devoluciones, 5+ días detenidos, falta de contratista, saldo insuficiente, vigencia futura sin cupo o ID repetido.

### 5.2 Plan de necesidades y módulo Necesidades
- **Vigencia:** en la esquina superior derecha se elige la vigencia (`2026`, `2027`, etc.).
- **Carga del plan (solo OAP):** se sube el `.xlsx` con la hoja `Plan_Necesidades`, se revisa la vista previa (total, filas, repetidos, dependencias no reconocidas y sin valor) y se confirma. Conserva prioridades previas y líneas creadas a mano.
- **Prioridad predictiva:** el botón **«Aplicar prioridad predictiva»** asigna automáticamente la prioridad a las líneas vacías, poniendo primero en **`ALTA`** los temas jurídicos: **tutelas**, **atención al ciudadano**, **contratación**, `PQRS`, `derecho de petición` y `defensa judicial`.
- **Cédula del contratista como ID:** desde la creación de una necesidad o en el detalle de cualquier línea se puede registrar la **cédula** del contratista. Al salir del campo, el sistema consulta automáticamente si ya existe información previa asociada a esa cédula para traer su nombre y datos.
- **Líneas manuales:** con **«No está en el plan: crear»** se agregan necesidades faltantes (quedan marcadas con alerta).
- Desde el detalle de la línea (perfil enlace) se abren directamente: **Estudio previo**, **Solicitud de CDP** y **Evaluación de experiencia**.

### 5.3 Estudios previos (`F-GC-003 V14`)
- La pantalla replica el formato oficial y precarga datos desde el Plan de Necesidades (objeto, contratista, ID PAA, categoría, tarifa, honorarios, plazo, proyecto, actividad).
- **Forma de pago agrupada:** al calcular con honorario mensual, mes de inicio y plazo, los días iniciales salen como **primer pago proporcional** (`a)`) y los **meses completos se agrupan por vigencia** (`b) diez (10) mensualidades vencidas, cada una por la suma de..., correspondientes a los meses de febrero a noviembre de 2027`).
- **Reglas de obligaciones:** cada obligación se valida contra `estudios/reglas-obligaciones.json`. Las de tipo `BLOQUEA` impiden enviar; las de tipo `REVISE` solo advierten.
- **Terminología oficial:** todo el formato y los formularios usan **«Responsable de área»**.
- **Visibilidad por estado:** si el estudio está en `BORRADOR`, `ENVIADO` o **`DEVUELTO`**, **ninguna otra área** puede verlo hasta que pase a **`APROBADO`**. Solo el área solicitante (y la OAJ para revisión) tienen acceso antes de la aprobación.
- **Asignación de enlace OAJ:** el perfil **`prueba.jefeoaj`** asigna en esta misma pantalla qué enlace jurídico atiende cada dependencia por vigencia.

### 5.4 Solicitud de CDP (`F-GF-001 V11`)
- **Validaciones presupuestales:** saldo suficiente en la línea, vigencia futura no mayor a la de la línea, vigencia actual ≥ 15 % de la futura, cupo VF por área (cuando OAP lo fija) y consecutivo automático del servidor.
- **Centros de costo desde Excel:** al escribir o elegir un código de centro de costo, se muestra automáticamente su **nombre y tipo (`DIRECTO`/`INDIRECTO`)** tomado de la hoja `Centros_Costo` de `david Santiago.xlsx` (50 códigos).
- **Confirmación de múltiples centros de costo:** al agregar otra fila o al guardar más de una línea de centro de costos, el aplicativo pide confirmación para verificar contra los estudios previos si realmente se requieren varios centros de costo.
- **Flujo de un solo documento PDF firmado:**
  1. En `BORRADOR` se descarga el formato inicial en PDF (**«Descargar formato inicial PDF (F-GF-001)»**) con todos los datos completos (rubro, recurso, uso, centro de costo con nombre, valores, convocatoria, proyecto y producto).
  2. **Firma 1 (Área)** firma y carga el PDF → pasa a **Firma 2 (OAJ)**.
  3. **Firma 2 (OAJ)**, **Firma 3 (OAP/DAC)**, **Firma 4 (SG)** y **DAC (CDP/RP)** ven dentro del recuadro **«Su turno»** el botón **«Descargar PDF cargado por el área anterior (...)»** para firmar **ese mismo PDF acumulado** y volverlo a subir.
  4. Cualquier firmante en turno puede **devolver al área** con observación obligatoria.

### 5.5 Evaluación de experiencia (`F-GC-007 V6`) y Certificado (`F-GC-009`)
- Precarga nombre, documento, objeto y requisitos del estudio previo.
- Calcula años, meses y días de experiencia sin duplicar períodos simultáneos (convención de 30 días/mes y 12 meses/año).
- Se descarga en **PDF**, se firma por el **responsable de área** y se carga para revisión de **Secretaría General**, que coteja con SIGEP y expide el certificado de idoneidad (`F-GC-009`).

### 5.6 Portal del contratista (`/#contratista`)
Al ingresar con el código `XXXXX-XXXXX`, el contratista encuentra:
- **Barra de progreso general de la contratación** (5 etapas):
  1. *Estudio previo*
  2. *Solicitud de CDP*
  3. *Evaluación de experiencia*
  4. *Documentos contratista*
  5. *Radicación y cierre OAJ*
- **Campos estructurados para verificación (incluyendo motor VRM):**
  - Número de cédula (ID).
  - **Formación académica** (pregrado, especialización, maestría, doctorado, técnico/tecnólogo): institución, título obtenido y fecha de finalización.
  - **Experiencia laboral:** entidad o empresa, cargo u objeto, fecha de inicio y fecha de terminación.
  - **Certificación médica ocupacional:** lugar/IPS, NIT, clase de examen y fecha.
- **Lista de soportes depurada:** **no incluye los documentos #1 y #2** (ni `#5` Memorando). Los documentos que la entidad ya produjo en el sistema aparecen marcados como *En el sistema*.
- **Declaración bajo juramento al enviar:** antes de enviar su documentación definitiva, el sistema muestra la advertencia y exige marcar la casilla de juramento:
  > *«Al enviar estos documentos está haciendo un juramento de que todo lo enviado es verídico y que la entidad puede verificarlo.»*

### 5.7 Carpetas de contratistas y Cierre por OAJ
- Reúne todos los archivos organizados por etapa en:
  `documentos/<vigencia>/<dependencia>/<NOMBRE - ID>/`
- El área y OAJ revisan cada documento del contratista (**Aprobar**, **Devolver** con observación o **No aplica** en condicionales).
- **Cierre definitivo (OAJ / Jefatura OAJ):** una vez los documentos estén radicados, OAJ ingresa el **número de radicado** (y observación opcional) y pulsa **«Radicar y cerrar proceso»**. El cierre es inmutable (queda en `cierre_proceso`) y actualiza de inmediato la barra de progreso del contratista como **Proceso radicado y cerrado**.

---

## 6. Motor VRM (verificación de formación y experiencia)

El aplicativo ya incluye el **motor VRM** integrado en Java:
- `app/backend/src/main/java/co/gov/cnsc/gestor/VrmSigep.java`
- `app/backend/src/main/java/co/gov/cnsc/gestor/Sigep.java`
- `app/backend/src/test/java/co/gov/cnsc/gestor/VrmSigepTest.java`
- Migraciones `V9__sigep.sql` y `V11__clasificacion_vrm.sql`
- Documentación técnica: `app/docs/VRM.md` y `app/docs/INTEGRACION-VRM.md`

Compara formación y períodos de experiencia (excluyendo traslapes/simultaneidad, fechas inválidas o abiertas) frente a la tabla de tarifas y requisitos de cada vigencia (`tarifas.json`), generando alertas para revisión humana.

---

## 7. Estructura técnica del proyecto

```text
Gestor_codigo_para_Drive/
├── MANUAL_DE_USUARIO.md          # Este manual
├── PLAN_Y_BITACORA.md            # Reglas, estado y bitácora de cambios
├── GUIA_DE_USO.md                # Guía rápida de ensayo
└── app/
    ├── frontend/                 # Angular 21 + PrimeNG
    │   └── src/                  # Componentes (main, necesidades-plan, estudio-plan,
    │                             # solicitud-cdp, evaluacion-plan, portal, carpetas, etc.)
    └── backend/                  # Spring Boot 3.5 (Java 21) + PostgreSQL 16 + Flyway + PDFBox 3
        └── src/main/
            ├── java/co/gov/cnsc/gestor/
            └── resources/
                ├── cdp/centros-costo.json
                └── db/migration/ (V1 .. V22__mejoras_flujo.sql)
```

### Compilar y ejecutar
```bash
# 1. Compilar frontend Angular
cd app/frontend && npm run build

# 2. Compilar backend Spring Boot (integra el frontend en static/)
cd ../backend && mvn -DskipTests package

# 3. Ejecutar (con las variables de entorno configuradas)
cd .. && java -Xmx1024m -jar backend/target/gestor-0.16.0.jar
```

---

## 8. Checklist antes de salir a producción

- [ ] Apagar el modo de pruebas (`GESTOR_PRUEBAS=false`).
- [ ] Crear cuentas personales con contraseñas seguras y retirar `prueba.*`.
- [ ] Habilitar HTTPS (`GESTOR_HTTPS=true`) detrás del proxy institucional.
- [ ] Cargar los Excel definitivos aprobados de cada vigencia (`2026` y `2027`).
- [ ] Validar con Jurídica las reglas de obligaciones (`estudios/reglas-obligaciones.json`) y las asignaciones definitivas de `reparto_juridico`.
- [ ] Activar copias de seguridad periódicas de PostgreSQL y de la carpeta `documentos/`.
