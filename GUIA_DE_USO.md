# Guía de uso — Gestor de contratación CNSC (ensayo local)

## Encender
En PowerShell:

```powershell
& "C:\Users\josem\Downloads\APP DE CONTRATOS\app\iniciar.ps1"
```

Abra http://localhost:8080. Se apaga cerrando esa ventana (o con Ctrl+C).

## Entrar (modo de pruebas)
En la pantalla de ingreso, elija el perfil en el desplegable; no pide contraseña.

| Perfil | Qué hace |
|---|---|
| prueba.planeacion | Carga y actualiza el PAA y el plan; firma 3 del CDP |
| prueba.area | Diligencia los cuatro documentos de su dependencia |
| prueba.jefeoaj | Asigna dependencias a los abogados |
| prueba.juridica | Revisa el estudio previo; firma 2 del CDP |
| prueba.secretaria | Certificado de idoneidad, firma 4 del CDP, recibe el memorando |
| prueba.financiera | Registra CDP y RP |
| prueba.supervisor | Consulta indicadores y sugerencias |
| prueba.admin | Cuentas y accesos |

## El recorrido de una contratación
Cada quien entra, mira **Inicio → Le toca hoy** y abre lo pendiente.

1. **Plan de necesidades** (Planeación o el área): la línea debe existir. Se puede crear a mano y fijarle prioridad.
2. **Estudio previo** (área): diligenciar, guardar y enviar. Jurídica lo aprueba con el PDF firmado o lo devuelve con observaciones.
3. **Solicitud de CDP** (área): diligenciar, guardar y bajar el Excel. Firmas en orden: área → jurídica → Planeación (número de viabilidad) → ordenador. Financiera registra el CDP y luego el RP, cada uno con su PDF.
4. **Evaluación de experiencia** (área): formación y contratos; la app calcula el tiempo. Se envía firmada. Secretaría General genera el certificado de idoneidad y lo sube firmado.
5. **Memorando** (área): se completa DE, cargo, elaboró y revisó; se remite firmado. Secretaría General lo marca como recibido.

En cada paso: **guardar antes de enviar**. Después de una devolución hay que volver a guardar.

## Dónde quedan los archivos
`documentos/<año>/<dependencia>/<contratista - ID>/` con las carpetas `01_Estudio_previo`, `02_Solicitud_CDP` (una subcarpeta por firma), `03_Evaluacion_experiencia`, `04_Memorando` y `05_CDP_y_RP`.

## Antes de usar datos reales
- Apagar el modo de pruebas: `GESTOR_PRUEBAS='false'` en `app/iniciar.ps1`.
- Crear las cuentas y contraseñas verdaderas.
- Confirmar que el plan de 2027 cargado es la versión aprobada.

## Lo que la app no hace
- No envía correos: los avisos son en pantalla.
- No firma: cada quien firma su PDF por fuera y lo sube.
- No consulta SIGEP ni SIIF: esos datos se digitan.
- El estudio previo sale como borrador; los campos entre corchetes se completan en Word.
