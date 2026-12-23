-- Acceso del contratista con un código y sus soportes (solo se agregan filas, para conservar el historial).
create table acceso_contratista (
  linea bigint primary key references linea_plan(id),
  huella text not null unique,
  creado_por text not null,
  instante timestamptz not null default clock_timestamp()
);
create table soporte_contratista (
  id bigint generated always as identity primary key,
  linea bigint not null references linea_plan(id),
  codigo text not null,
  accion text not null check (accion in ('ARCHIVO','VALIDADO','DEVUELTO','NO_APLICA')),
  nombre_archivo text,
  archivo bytea,
  nota text not null default '',
  autor text not null,
  instante timestamptz not null default clock_timestamp()
);
create index soporte_contratista_linea on soporte_contratista(linea, id);
