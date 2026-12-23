# Arranca PostgreSQL y el Gestor en http://localhost:8080  (dejar la ventana abierta)
$ErrorActionPreference = 'Stop'
$h = "$env:USERPROFILE\herramientas-cnsc"
$app = $PSScriptRoot

Get-Content "$h\secretos.env" | Where-Object { $_ -match '=' } | ForEach-Object {
    $k, $v = $_ -split '=', 2
    Set-Item "env:$k" $v.Trim()
}

& "$h\pgsql\bin\pg_ctl.exe" -D "$h\datos-pg" status | Out-Null
if ($LASTEXITCODE -ne 0) {
    & "$h\pgsql\bin\pg_ctl.exe" -D "$h\datos-pg" -o "-p 5433 -c listen_addresses=127.0.0.1" -l "$h\pg.log" start
}

$env:GESTOR_BD = 'jdbc:postgresql://127.0.0.1:5433/gestor'
$env:GESTOR_USUARIO = 'gestor'
$env:GESTOR_HTTPS = 'false'
# Desplegable de perfiles en el ingreso, sin contraseña. Ponga 'false' antes de usar datos reales.
$env:GESTOR_PRUEBAS = 'true'
$env:GESTOR_FUENTES = "$app\fuentes"
$env:GESTOR_DOCUMENTOS = "$app\..\documentos"

Set-Location $app
& "$h\jdk-21.0.13.1+2\bin\java.exe" -Xmx1024m -jar "$app\backend\target\gestor-0.16.0.jar"
