-- Solicitud de CDP desde la línea del plan: una por necesidad, con las cuatro firmas en historial inmutable.
create table solicitud_cdp (
    id bigint generated always as identity primary key,
    linea bigint not null unique references linea_plan,
    vigencia int not null,
    area varchar(4) not null references area,
    numero int not null check (numero > 0),
    unique (vigencia, numero)
);
create table solicitud_cdp_version (
    solicitud bigint not null references solicitud_cdp,
    revision int not null check (revision > 0),
    estado text not null check (estado in ('BORRADOR', 'FIRMA_JURIDICA', 'FIRMA_CONTROL', 'FIRMA_ORDENADOR',
        'PARA_CDP', 'EXPEDIDO', 'DEVUELTO')),
    datos jsonb not null check (jsonb_typeof(datos) = 'object'),
    archivo bytea,
    nombre_archivo text,
    autor text not null references cuenta,
    nota text not null default '',
    instante timestamptz not null default clock_timestamp(),
    primary key (solicitud, revision)
);
create trigger preservar_solicitud_cdp before update or delete on solicitud_cdp
    for each row execute function proteger_historial();
create trigger preservar_solicitud_cdp_version before update or delete on solicitud_cdp_version
    for each row execute function proteger_historial();

-- Cupo de vigencias futuras aprobado por dependencia. Sin registro, solo limita lo que trae cada línea.
create table cupo_vf (
    vigencia int not null,
    area varchar(4) not null references area,
    valor bigint not null check (valor >= 0),
    autor text not null references cuenta,
    instante timestamptz not null default clock_timestamp(),
    primary key (vigencia, area)
);
