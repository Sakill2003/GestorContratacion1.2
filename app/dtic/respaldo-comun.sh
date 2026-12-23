#!/bin/sh
# Utilidades internas de los dos procedimientos de PostgreSQL 16.
set -eu
umask 077

fallar() { printf '%s\n' "$1" >&2; exit 1; }
identificador() {
    case "$1" in
        ''|[!A-Za-z_]*|*[!A-Za-z0-9_.-]*) fallar 'Indique un nombre simple, sin cadenas de conexión.' ;;
    esac
}
directorio_nuevo() {
    case "$1" in /*) ;; *) fallar 'Se requiere una ruta absoluta nueva.' ;; esac
    mkdir -m 700 "$1" 2>/dev/null || fallar 'No se pudo reservar el directorio. Use un destino nuevo con padre privado existente.'
    CDPATH='' cd -P "$1"
}
clientes() {
    for programa in "$@"; do
        version=$("$programa" --version 2>/dev/null) || fallar "No se encuentra $programa."
        case "$version" in *' (PostgreSQL) 16.'*) ;; *) fallar "Se requiere $programa de PostgreSQL 16." ;; esac
    done
}
huellas() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$@"
    else
        shasum -a 256 "$@"
    fi
}
# No se evalúan nombres ni órdenes procedentes de un manifiesto.
inventario_corte() {
    huellas gestor.dump contenido.toc inventario.tsv esquema origen.sha256 corte.utc
}
verificar_corte() {
    (
        CDPATH='' cd -P "$1"
        for f in gestor.dump contenido.toc inventario.tsv esquema origen.sha256 corte.utc SHA256SUMS; do
            [ -f "$f" ] && [ ! -L "$f" ] && [ -s "$f" ] || exit 1
        done
        inventario_corte | cmp -s - SHA256SUMS
    ) || fallar 'Copia incompleta o con huellas diferentes. No se abrió la base de ensayo.'
}

# Se selecciona el servicio por nombre y se prohíben las solicitudes interactivas.
unset PGPASSWORD PGDATABASE PGOPTIONS PSQLRC PSQL_HISTORY GESTOR_CLAVE GESTOR_ADMIN_INICIAL
export LC_ALL=C PGCLIENTENCODING=UTF8 PGCONNECT_TIMEOUT=15

