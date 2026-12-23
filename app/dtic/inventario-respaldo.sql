-- Se ejecuta en la transacción de copia o restauración. Solo se imprimen agregados.
SET LOCAL search_path = pg_catalog;
SET LOCAL row_security = off;
SET LOCAL TIME ZONE 'UTC';
SET LOCAL datestyle = 'ISO, YMD';
SET LOCAL intervalstyle = 'postgres';
SET LOCAL extra_float_digits = 3;

SELECT current_setting('server_version_num')::int BETWEEN 160000 AND 169999
  AND current_setting('server_encoding')='UTF8'
  AND EXISTS(SELECT FROM pg_namespace WHERE nspname=:'esquema')
  AND NOT EXISTS(SELECT FROM pg_namespace WHERE nspname NOT IN ('public', 'information_schema', :'esquema')
                  AND nspname !~ '^pg_')
  AND NOT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON c.relnamespace=n.oid
                 WHERE n.nspname='public' AND n.nspname<>:'esquema')
  AND NOT EXISTS(SELECT FROM pg_largeobject_metadata)
  AND NOT EXISTS(SELECT FROM pg_extension WHERE extname<>'plpgsql')
  AND NOT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON c.relnamespace=n.oid
                 WHERE n.nspname=:'esquema' AND c.relkind IN ('m','f','p'))
  AND NOT EXISTS(
      SELECT FROM unnest(ARRAY['flyway_schema_history','area','cuenta','tabla','tarifa','escenario','lote',
          'necesidad','bitacora','pdf_presupuestal','expediente_presupuestal','cierre_area','conformidad',
          'reparto_juridico','estudio','estudio_word','estudio_version','candidatura','soporte_evento',
          'cdp_version','entrega_juridica','consulta_sigep','resultado_sigep']) AS t(nombre)
      WHERE to_regclass(format('%I.%I',:'esquema',t.nombre)) IS NULL)
  AS aplicacion_valida \gset
\if :aplicacion_valida
\else
  SELECT 1/0;
\endif

SELECT count(*)>=10 AND bool_and(success)
  AND count(*) FILTER (WHERE version='10' AND success)=1
  AND (NOT bool_or(version='11') OR to_regclass(format('%I.clasificacion_vrm',:'esquema')) IS NOT NULL)
  AND (NOT bool_or(version='12') OR (to_regclass(format('%I.paa_corte',:'esquema')) IS NOT NULL
      AND to_regclass(format('%I.paa_aprobacion',:'esquema')) IS NOT NULL))
  AND (NOT bool_or(version='14') OR (to_regclass(format('%I.control_previo',:'esquema')) IS NOT NULL
      AND to_regclass(format('%I.salario_vigencia',:'esquema')) IS NOT NULL))
  AS historial_valido FROM :"esquema".flyway_schema_history \gset
\if :historial_valido
\else
  SELECT 1/0;
\endif

SELECT 'FLYWAY', installed_rank, version, checksum, success
FROM :"esquema".flyway_schema_history ORDER BY installed_rank;

-- La huella de cada fila incorpora todas las columnas en orden físico.
-- De los binarios se incorpora su SHA-256 para no materializar el PDF en JSON.
WITH columnas AS (
 SELECT c.relname, string_agg(
    CASE WHEN a.atttypid='bytea'::regtype THEN format('encode(sha256(t.%I),''hex'')',a.attname)
         ELSE format('t.%I',a.attname) END, ', ' ORDER BY a.attnum) AS atributos
 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
 JOIN pg_attribute a ON a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped
 WHERE n.nspname=:'esquema' AND c.relkind='r' GROUP BY c.relname
)
SELECT format($sql$
 SELECT 'TABLA', %L, count(*),
   encode(sha256(convert_to(coalesce(string_agg(h,'' ORDER BY h COLLATE "C"),''),'UTF8')),'hex')
 FROM (SELECT encode(sha256(convert_to(jsonb_build_array(%s)::text,'UTF8')),'hex') h FROM %I.%I t) AS filas
$sql$,relname,atributos,:'esquema',relname)
FROM columnas ORDER BY relname COLLATE "C" \gexec

-- Solo se admite una pareja binario/huella conocida por cada columna de adjuntos.
WITH pares(tabla,contenido,huella) AS (VALUES
    ('pdf_presupuestal','contenido','sha256'),('estudio_word','contenido','huella'),
    ('soporte_evento','contenido','huella'),('cdp_version','contenido','huella'),
    ('paa_aprobacion','archivo','sha'),('control_previo','contenido','huella'))
SELECT format($sql$
 SELECT 'ADJUNTO', %1$L, count(%2$I), coalesce(sum(octet_length(%2$I)),0),
   count(*) FILTER(WHERE %3$I IS DISTINCT FROM encode(sha256(%2$I),'hex'))
 FROM %4$I.%1$I
$sql$, c.relname, a.attname, p.huella, :'esquema')
FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
JOIN pg_attribute a ON a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped
LEFT JOIN pares p ON p.tabla=c.relname AND p.contenido=a.attname
WHERE n.nspname=:'esquema' AND c.relkind='r' AND a.atttypid='bytea'::regtype
ORDER BY c.relname COLLATE "C", a.attnum \gexec

SELECT format('SELECT ''SECUENCIA'', %L, last_value, is_called FROM %I.%I',c.relname,:'esquema',c.relname)
FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname=:'esquema' AND c.relkind='S' ORDER BY c.relname COLLATE "C" \gexec
