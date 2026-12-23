-- Estudio previo que nace de una línea del plan: uno por necesidad, con historial inmutable.
create table estudio_plan (
    id bigint generated always as identity primary key,
    linea bigint not null unique references linea_plan,
    vigencia int not null,
    area varchar(4) not null references area
);
create table estudio_plan_version (
    estudio bigint not null references estudio_plan,
    revision int not null check (revision > 0),
    estado text not null check (estado in ('BORRADOR', 'ENVIADO', 'DEVUELTO', 'APROBADO')),
    datos jsonb not null check (jsonb_typeof(datos) = 'object'),
    archivo bytea,
    nombre_archivo text,
    autor text not null references cuenta,
    nota text not null default '',
    instante timestamptz not null default clock_timestamp(),
    primary key (estudio, revision)
);
create trigger preservar_estudio_plan before update or delete on estudio_plan
    for each row execute function proteger_historial();
create trigger preservar_estudio_plan_version before update or delete on estudio_plan_version
    for each row execute function proteger_historial();
