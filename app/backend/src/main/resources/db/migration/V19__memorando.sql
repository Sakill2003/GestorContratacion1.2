-- Memorando de remisión al ordenador del gasto, desde la línea del plan.
create table memorando (
    id bigint generated always as identity primary key,
    linea bigint not null unique references linea_plan,
    vigencia int not null,
    area varchar(4) not null references area
);
create table memorando_version (
    memorando bigint not null references memorando,
    revision int not null check (revision > 0),
    estado text not null check (estado in ('BORRADOR', 'REMITIDO', 'DEVUELTO')),
    datos jsonb not null check (jsonb_typeof(datos) = 'object'),
    archivo bytea,
    nombre_archivo text,
    autor text not null references cuenta,
    nota text not null default '',
    instante timestamptz not null default clock_timestamp(),
    primary key (memorando, revision)
);
create trigger preservar_memorando before update or delete on memorando
    for each row execute function proteger_historial();
create trigger preservar_memorando_version before update or delete on memorando_version
    for each row execute function proteger_historial();
