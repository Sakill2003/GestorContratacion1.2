-- Referencia institucional por vigencia. Las correcciones se registran en otra revisión.
create table salario_vigencia (
    vigencia int not null check (vigencia between 2026 and 2100),
    revision int not null check (revision > 0),
    smmlv bigint not null check (smmlv between 1 and 6004799503160),
    norma text not null check (length(btrim(norma)) between 6 and 500),
    autor text not null references cuenta,
    instante timestamptz not null default clock_timestamp(),
    primary key(vigencia, revision)
);
create trigger conservar_salario before update or delete on salario_vigencia
    for each row execute function proteger_historial();

-- El expediente de la necesidad puede estar en preparación sin una candidatura.
-- Cada decisión de Jurídica conserva la huella exacta del conjunto que revisó.
create table control_previo (
    id bigint generated always as identity primary key,
    estudio bigint not null,
    revision_estudio int not null,
    codigo text not null check (codigo in ('CRITERIOS','DECISION','PRE_COTIZACIONES','PRE_HISTORICOS',
                                         'PRE_MERCADO','PRE_FICHA','PRE_RELATORIA')),
    datos jsonb not null check (jsonb_typeof(datos)='object'),
    autor text not null references cuenta,
    instante timestamptz not null default clock_timestamp(),
    huella text,
    contenido bytea,
    foreign key(estudio,revision_estudio) references estudio_version(estudio,revision),
    check ((codigo in ('CRITERIOS','DECISION')) = (contenido is null)),
    check ((contenido is null) = (huella is null)),
    check (octet_length(contenido) between 12 and 15728640),
    check (huella=encode(sha256(contenido),'hex'))
);
create index control_previo_reciente on control_previo(estudio,codigo,id desc);
create index control_previo_huella on control_previo(huella) where huella is not null;
create trigger conservar_control_previo before update or delete on control_previo
    for each row execute function proteger_historial();
