-- Mejoras del flujo: cédula como ID del contratista, datos estructurados del portal (experiencia, estudios,
-- examen médico), juramento de veracidad y cierre del proceso por la Oficina Asesora Jurídica (OAJ).

create table contratista_detalle (
  linea bigint primary key references linea_plan(id),
  cedula text not null default '',
  estudios jsonb not null default '[]'::jsonb,
  experiencias jsonb not null default '[]'::jsonb,
  examen_medico jsonb not null default '{}'::jsonb,
  juramento_enviado boolean not null default false,
  juramento_instante timestamptz,
  actualizado timestamptz not null default clock_timestamp()
);
create index contratista_detalle_cedula on contratista_detalle (cedula) where cedula <> '';

create table cierre_proceso (
  linea bigint primary key references linea_plan(id),
  vigencia int not null,
  radicado text not null default '',
  nota text not null default '',
  autor text not null references cuenta(usuario),
  instante timestamptz not null default clock_timestamp()
);
create trigger preservar_cierre_proceso before update or delete on cierre_proceso
  for each row execute function proteger_historial();
