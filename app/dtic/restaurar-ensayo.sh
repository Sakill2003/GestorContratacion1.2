#!/bin/sh
# La comprobación de destino, la carga y el cotejo se ejecutan en la misma conexión.
set -eu
dtic=$(CDPATH='' cd -P "$(dirname "$0")" && pwd)
. "$dtic/respaldo-comun.sh"
[ "$#" -eq 4 ] || fallar 'Uso: sh dtic/restaurar-ensayo.sh SERVICIO_ENSAYO /directorio/corte BASE_VACIA /directorio/evidencia-nuevo'
identificador "$1"
identificador "$3"
case "$2" in /*) ;; *) fallar 'Indique la ruta absoluta del corte.' ;; esac
PGSERVICE=$1; export PGSERVICE
clientes psql pg_restore
corte=$(CDPATH='' cd -P "$2" && pwd)
verificar_corte "$corte"
esquema=$(cat "$corte/esquema")
identificador "$esquema"
origen=$(cat "$corte/origen.sha256")
printf '%s\n' "$origen" | grep -Eq '^[a-f0-9]{64}$' || fallar 'No se pudo identificar el origen.'
directorio_nuevo "$4"
GESTOR_CORTE=$corte; export GESTOR_CORTE
# No se produce una segunda copia de los datos en SQL plano. Si el productor de la
# tubería falla, nunca envía COMMIT. Sin la marca final, el ensayo no es válido.
{
    printf '%s\n' 'BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='"'"'15s'"'"';
SELECT current_setting('"'"'server_version_num'"'"')::int BETWEEN 160000 AND 169999
 AND current_setting('"'"'server_encoding'"'"')='"'"'UTF8'"'"'
 AND current_database()=:'"'"'destino'"'"'
 AND current_database() NOT IN ('"'"'postgres'"'"','"'"'template0'"'"','"'"'template1'"'"')
 AND encode(sha256(convert_to(current_database(),'"'"'UTF8'"'"')),'"'"'hex'"'"')<>:'"'"'origen'"'"'
 AND NOT pg_is_in_recovery()
 AND NOT EXISTS(SELECT FROM pg_namespace WHERE nspname NOT IN ('"'"'public'"'"','"'"'information_schema'"'"') AND nspname !~ '"'"'^pg_'"'"')
 AND NOT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                 WHERE n.nspname !~ '"'"'^pg_'"'"' AND n.nspname<>'"'"'information_schema'"'"')
 AND NOT EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
                 WHERE n.nspname !~ '"'"'^pg_'"'"' AND n.nspname<>'"'"'information_schema'"'"')
 AND NOT EXISTS(SELECT FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace
                 WHERE n.nspname !~ '"'"'^pg_'"'"' AND n.nspname<>'"'"'information_schema'"'"')
 AND NOT EXISTS(SELECT FROM pg_largeobject_metadata)
 AND NOT EXISTS(SELECT FROM pg_extension WHERE extname<>'"'"'plpgsql'"'"')
 AND NOT EXISTS(SELECT FROM pg_prepared_xacts WHERE database=current_database())
 AND NOT EXISTS(SELECT FROM pg_stat_activity WHERE datname=current_database()
                  AND backend_type='"'"'client backend'"'"' AND pid<>pg_backend_pid())
 AS destino_vacio \gset
\if :destino_vacio
  \echo DESTINO_VALIDADO
\else
  \echo DESTINO_RECHAZADO
  SELECT 1/0;
\endif' || exit 1
    pg_restore --exit-on-error --no-owner --no-privileges --no-tablespaces --file=- \
        "$corte/gestor.dump" 2>/dev/null || exit 1
    printf '\n%s\n' '\o inventario.tsv'
    cat "$dtic/inventario-respaldo.sql" || exit 1
    printf '%s\n' '\o
\set coincide `cmp -s "$GESTOR_CORTE/inventario.tsv" inventario.tsv && echo true || echo false`
\if :coincide
  COMMIT;
  \echo ENSAYO_OK
\else
  \echo DIFERENCIA
  SELECT 1/0;
\endif' || exit 1
} | psql -X -w -qAt -F "$(printf '\t')" -v ON_ERROR_STOP=1 -v esquema="$esquema" \
        -v destino="$3" -v origen="$origen" --dbname="service=$PGSERVICE" -f - > control.log 2>/dev/null ||
    fallar 'Restauración rechazada o fallida. Revise el destino vacío, los permisos y el control.log privado.'
grep -qx ENSAYO_OK control.log && cmp -s "$corte/inventario.tsv" inventario.tsv ||
    fallar 'Ensayo sin confirmación o con diferencias. Mantenga el destino aislado.'
cp "$corte/SHA256SUMS" corte.sha256
date -u '+%Y-%m-%dT%H:%M:%SZ' > ensayo.utc
huellas inventario.tsv control.log corte.sha256 ensayo.utc > SHA256SUMS
printf '%s\n' 'Ensayo confirmado. Coinciden filas, huellas por tabla, secuencias y adjuntos con el corte.'

