-- 1. Renombra los despachos para no mostrar el nombre de las o los comisionados (Despacho 1, 2 y 3).
-- 2. Remueve el nombre de la excomisionada Sixta Dilia Zúñiga Lindao en la tabla linea_plan.
-- 3. Agrega tipo_vinculacion en contratista_detalle para indicar si es continuidad, adición, prórroga o nuevo (ARL).

update area set nombre = 'Despacho 1' where codigo = '1000';
update area set nombre = 'Despacho 2' where codigo = '1100';
update area set nombre = 'Despacho 3' where codigo = '1200';

update linea_plan
set datos = regexp_replace(
  regexp_replace(
    regexp_replace(
      regexp_replace(datos::text,
        '(?i)despacho\s+(de\s+la\s+)?comisionada\s+sixta\s+(dilia\s+)?z[uú][ñn]iga\s+lindao', 'Despacho 1', 'g'),
      '(?i)despacho\s+(de\s+la\s+)?comisionada\s+claudia\s+(luc[ií]a\s+)?ortiz\s+cabrera', 'Despacho 3', 'g'),
    '(?i)despacho\s+(del\s+)?comisionado\s+edwin\s+(arturo\s+)?ruiz\s+moreno', 'Despacho 2', 'g'),
  '(?i)sixta\s+(dilia\s+)?z[uú][ñn]iga\s+lindao', 'Despacho 1', 'g')::jsonb
where datos::text ~* 'sixta|zu[ñn]iga|claudia\s+luc[ií]a|edwin\s+arturo';

alter table contratista_detalle
  add column if not exists tipo_vinculacion text not null default '';
