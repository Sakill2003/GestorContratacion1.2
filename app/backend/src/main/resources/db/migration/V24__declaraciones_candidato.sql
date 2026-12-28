-- Autorización de tratamiento de datos personales (Ley 1581 de 2012) y declaraciones de discapacidad e inhabilidades
-- en el módulo de candidato (contratista_detalle).

alter table contratista_detalle
  add column if not exists datos_personales_aceptados boolean not null default false,
  add column if not exists datos_personales_instante timestamptz,
  add column if not exists persona_discapacidad text not null default '',
  add column if not exists discapacidad_detalle text not null default '',
  add column if not exists tiene_inhabilidad text not null default '',
  add column if not exists inhabilidad_detalle text not null default '';
