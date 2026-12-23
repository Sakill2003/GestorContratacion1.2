#!/bin/sh
# Se ejecuta desde cualquier carpeta. Los secretos se suministran en el entorno del proceso.
set -eu
umask 077
CDPATH='' cd -P "$(dirname "$0")/.."
if [ "$#" -ne 1 ]; then
    printf '%s\n' 'Uso: sh dtic/gestor.sh paquete|verificar|iniciar|salud-local|salud' >&2
    exit 2
fi
case "$1" in
    paquete|verificar|iniciar|salud-local|salud) ;;
    *) printf '%s\n' 'Operación desconocida.' >&2; exit 2 ;;
esac
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
command -v "$JAVA" >/dev/null 2>&1 || { printf '%s\n' 'Falta java de JDK 21.' >&2; exit 1; }
export GESTOR_JAR="${GESTOR_JAR:-$PWD/gestor.jar}"
export GESTOR_FUENTES="${GESTOR_FUENTES:-$PWD/fuentes}"
export GESTOR_DIRECCION="${GESTOR_DIRECCION:-127.0.0.1}"
export GESTOR_PUERTO="${GESTOR_PUERTO:-8080}"
export GESTOR_HTTPS="${GESTOR_HTTPS:-true}"
# systemd puede entregar secretos como archivos privados. Cada uno contiene una sola línea.
if [ "$1" = iniciar ] || [ "$1" = verificar ]; then
    if [ -n "${CREDENTIALS_DIRECTORY:-}" ]; then
        if [ -f "$CREDENTIALS_DIRECTORY/gestor_bd" ]; then
            GESTOR_CLAVE=$(cat "$CREDENTIALS_DIRECTORY/gestor_bd")
            export GESTOR_CLAVE
        fi
        if [ -f "$CREDENTIALS_DIRECTORY/gestor_ia" ]; then
            GESTOR_IA_CLAVE=$(cat "$CREDENTIALS_DIRECTORY/gestor_ia")
            export GESTOR_IA_CLAVE
        fi
        if [ -f "$CREDENTIALS_DIRECTORY/gestor_inicial" ]; then
            GESTOR_ADMIN_INICIAL=$(cat "$CREDENTIALS_DIRECTORY/gestor_inicial")
            export GESTOR_ADMIN_INICIAL
        fi
    fi
fi
if [ "$1" = iniciar ]; then
    "$JAVA" -Xmx192m --source 21 dtic/Dtic.java verificar
    exec "$JAVA" -Xmx1024m -jar "$GESTOR_JAR"
fi
exec "$JAVA" -Xmx192m --source 21 dtic/Dtic.java "$1"
