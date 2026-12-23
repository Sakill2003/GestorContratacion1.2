-- Evaluación de experiencia (F-GC-007) y certificado de idoneidad (F-GC-009) desde la línea del plan.
create table evaluacion_plan (
    id bigint generated always as identity primary key,
    linea bigint not null unique references linea_plan,
    vigencia int not null,
    area varchar(4) not null references area
);
create table evaluacion_plan_version (
    evaluacion bigint not null references evaluacion_plan,
    revision int not null check (revision > 0),
    estado text not null check (estado in ('BORRADOR', 'FIRMADA', 'DEVUELTA', 'CERTIFICADA')),
    datos jsonb not null check (jsonb_typeof(datos) = 'object'),
    archivo bytea,
    nombre_archivo text,
    autor text not null references cuenta,
    nota text not null default '',
    instante timestamptz not null default clock_timestamp(),
    primary key (evaluacion, revision)
);
create trigger preservar_evaluacion_plan before update or delete on evaluacion_plan
    for each row execute function proteger_historial();
create trigger preservar_evaluacion_plan_version before update or delete on evaluacion_plan_version
    for each row execute function proteger_historial();
