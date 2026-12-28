-- Resultado automático y pasivo del cotejo VRM-CPS/1.2 al aprobarse el Estudio previo por la OAJ
-- o cuando el candidato envía sus documentos bajo juramento. Solo lo ven el área y la entidad (nunca el candidato).
create table cotejo_vrm_auto (
  id bigint generated always as identity primary key,
  linea bigint not null references linea_plan(id),
  vigencia int not null,
  revision_estudio int,
  estado text not null check (estado in ('PENDIENTE_ESTUDIO', 'PENDIENTE_CANDIDATO', 'CUMPLE', 'CON_ALERTAS')),
  disparador text not null default '',
  resumen text not null default '',
  dias int not null default 0,
  dias_requeridos int not null default 0,
  periodos int not null default 0,
  tiempo_formateado text not null default '',
  formacion text not null default '',
  experiencia text not null default '',
  alertas jsonb not null default '[]'::jsonb,
  coincidencias jsonb not null default '[]'::jsonb,
  instante timestamptz not null default clock_timestamp()
);
create index cotejo_vrm_auto_linea on cotejo_vrm_auto (linea, id desc);
