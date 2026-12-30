-- 1. Iniciales de los comisionados en los despachos.
update area set nombre = 'Despacho 1 (SDZL)' where codigo = '1000';
update area set nombre = 'Despacho 2 (EARM)' where codigo = '1100';
update area set nombre = 'Despacho 3 (CLOC)' where codigo = '1200';

-- 2. Centros de costo editables por Planeación (OAP). Complementa/sobrescribe centros-costo.json.
create table if not exists centro_costo (
  codigo text primary key,
  nombre text not null,
  tipo text not null default '',
  responsable text not null default '',
  actualizado timestamptz not null default clock_timestamp(),
  actualizado_por text not null default ''
);

-- 3. Notificaciones y alarmas de proceso (devoluciones a áreas previas, revisión SECOP en SG, finalización).
create table if not exists notificacion_proceso (
  id bigserial primary key,
  linea bigint not null references linea_plan(id),
  vigencia int not null,
  tipo text not null, -- DEVOLUCION | SECOP_LISTO | SECOP_DEVUELTO | FINALIZADO
  mensaje text not null,
  destinatario_rol text not null,
  destinatario_area text not null default '',
  destinatario_usuario text not null default '',
  autor text not null default '',
  instante timestamptz not null default clock_timestamp(),
  leida boolean not null default false
);
create index if not exists idx_notif_rol on notificacion_proceso (vigencia, destinatario_rol, destinatario_area, leida);

-- 4. Revisión final SECOP -> Secretaría General -> Número de contrato o devolución al abogado OAJ.
create table if not exists revision_secop (
  id bigserial primary key,
  linea bigint not null references linea_plan(id),
  vigencia int not null,
  revision int not null,
  estado text not null, -- EN_REVISION_SECOP | DEVUELTO_OAJ | APROBADO_FINAL
  numero_secop text not null default '',
  numero_contrato text not null default '',
  observacion text not null default '',
  abogado_oaj text not null default '',
  autor text not null default '',
  instante timestamptz not null default clock_timestamp(),
  unique (linea, revision)
);
