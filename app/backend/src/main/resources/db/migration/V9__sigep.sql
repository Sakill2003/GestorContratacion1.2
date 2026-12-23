create table consulta_sigep (
  id uuid primary key, candidatura bigint not null references candidatura,
  usuario text not null references cuenta, revision text not null, version_hv bigint not null references soporte_evento,
  revision_estudio integer not null, instante timestamptz not null default clock_timestamp()
);
create table resultado_sigep (
  id uuid primary key references consulta_sigep,
  instante timestamptz not null default clock_timestamp(), portal text not null,
  informe jsonb not null, huella text not null
);
create index por_candidatura_sigep on consulta_sigep(candidatura,instante desc);
create trigger preservar_consulta before update or delete on consulta_sigep for each row execute function proteger_historial();
create trigger preservar_resultado before update or delete on resultado_sigep for each row execute function proteger_historial();
