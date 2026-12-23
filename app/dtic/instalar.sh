#!/bin/sh
# Copia solo los componentes de ejecución de una entrega Linux previamente autenticada.
set -eu
umask 077
if [ "$#" -ne 1 ]; then
    printf '%s\n' 'Uso: sh dtic/instalar.sh /opt/gestor-cnsc/versiones' >&2
    exit 2
fi
case "$1" in
    /*) ;;
    *) printf '%s\n' 'Utilice un directorio de versiones absoluto existente.' >&2; exit 2 ;;
esac
versiones=$(CDPATH='' cd -P "$1" && pwd)
destino="$versiones/0.16.0"
if [ -e "$destino" ] || [ -L "$destino" ]; then
    printf '%s\n' 'Ya existe 0.16.0. Se mantiene intacta.' >&2
    exit 1
fi
CDPATH='' cd -P "$(dirname "$0")/.."
[ -f SHA256SUMS ] && [ -f gestor.jar ] || { printf '%s\n' 'Use el paquete completo de DTIC.' >&2; exit 1; }
sha256sum --strict --quiet --check SHA256SUMS
unset GESTOR_JAR GESTOR_FUENTES
sh dtic/gestor.sh paquete

# Se usa una carpeta nueva del mismo volumen. Las versiones previas y el servicio no se tocan.
temporal=$(mktemp -d "$versiones/.gestor-0.16.0.XXXXXXXX")
trap 'if [ -d "$temporal" ]; then printf "Copia incompleta en %s\n" "$temporal" >&2; fi' EXIT
for ruta in gestor.jar dtic/gestor.sh dtic/Dtic.java dtic/fuentes.sha256 \
    fuentes/2026/ley.pdf fuentes/2026/decreto.pdf fuentes/2026/adopcion.pdf \
    fuentes/2026/desagregacion.pdf fuentes/2027/Decreto1599.pdf
do
    [ -f "$ruta" ] && [ ! -L "$ruta" ] || exit 1
    # Solo se copian ficheros presentes una vez en el inventario verificado.
    awk -v ruta="$ruta" 'substr($0,67)==ruta {print; n++} END {exit n!=1}' SHA256SUMS >> "$temporal/SHA256SUMS"
    mkdir -p "$temporal/$(dirname "$ruta")"
    install -m 0644 "$ruta" "$temporal/$ruta"
done
chmod 0644 "$temporal/SHA256SUMS"
chmod 0755 "$temporal" "$temporal/dtic" "$temporal/fuentes" "$temporal/fuentes/2026" "$temporal/fuentes/2027"
(cd "$temporal" && sha256sum --strict --quiet --check SHA256SUMS)
# Files.move sin opción de reemplazo conserva una versión existente.
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
"$JAVA" --source 21 dtic/ActivarDirectorio.java "$temporal" "$destino"
[ ! -d "$temporal" ] || exit 1
printf 'Versión preparada en %s. El servicio no se ha iniciado.\n' "$destino"
