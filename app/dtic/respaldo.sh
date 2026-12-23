#!/bin/sh
# Corte lógico de una base dedicada al gestor. El directorio final debe ser nuevo.
set -eu
dtic=$(CDPATH='' cd -P "$(dirname "$0")" && pwd)
. "$dtic/respaldo-comun.sh"
[ "$#" -ge 2 ] && [ "$#" -le 3 ] || fallar 'Uso: sh dtic/respaldo.sh SERVICIO_ORIGEN /directorio/nuevo [esquema]'
identificador "$1"
PGSERVICE=$1; export PGSERVICE
esquema=${3:-public}
identificador "$esquema"
clientes psql pg_dump pg_restore
directorio_nuevo "$2"
printf '%s\n' "$esquema" > esquema
# La transacción que exporta la instantánea permanece abierta hasta que termina pg_dump.
{
    printf '%s\n' 'BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL lock_timeout='"'"'15s'"'"';
SELECT pg_catalog.pg_export_snapshot() AS instantanea \gset
\setenv GESTOR_INSTANTANEA :instantanea
\o origen.sha256
SELECT pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(current_database(),'"'"'UTF8'"'"')),'"'"'hex'"'"');
\o corte.utc
SELECT to_char(transaction_timestamp() AT TIME ZONE '"'"'UTC'"'"','"'"'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'"'"');
\o inventario.tsv' || exit 1
    cat "$dtic/inventario-respaldo.sql" || exit 1
    printf '%s\n' '\o
\! pg_dump --no-password --format=custom -Z 0 --lock-wait-timeout=15s --snapshot="$GESTOR_INSTANTANEA" --dbname="service=$PGSERVICE" --file=gestor.dump && printf '"'"'OK\n'"'"' > volcado.ok
COMMIT;
\echo INVENTARIO_OK' || exit 1
} | psql -X -w -qAt -F "$(printf '\t')" -v ON_ERROR_STOP=1 -v esquema="$esquema" \
        --dbname="service=$PGSERVICE" -f - > control.log 2>/dev/null ||
    fallar 'Corte incompleto. Verifique servicio, PostgreSQL 16, permisos, esquema e historial de migraciones.'
grep -qx 'INVENTARIO_OK' control.log && [ -s volcado.ok ] && [ -s gestor.dump ] ||
    fallar 'Falló pg_dump. No utilice el directorio incompleto.'
awk -F '\t' '$1=="ADJUNTO"{n++; if(NF!=5 || $5!="0") mal=1}
    $1=="TABLA"{tablas++} $1=="FLYWAY" && $3=="12"{paa=1} $1=="FLYWAY" && $3=="14"{previos=1}
    END{exit (mal || n!=(4+paa+previos) || tablas<23)}' inventario.tsv ||
    fallar 'El control de adjuntos o tablas falló en el origen. No utilice esta copia para restaurar.'
pg_restore --list gestor.dump > contenido.toc 2>/dev/null ||
    fallar 'No se pudo verificar el índice del archivo de respaldo.'
inventario_corte > SHA256SUMS.pendiente
mv SHA256SUMS.pendiente SHA256SUMS
verificar_corte .
printf '%s\n' 'Copia comprobada. Falta el ensayo de restauración en una base vacía.'

