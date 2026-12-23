-- Plan de necesidades cargado por Planeación (2026, 2027, ...) y líneas creadas a mano.
update area set nombre='Despacho Comisionada Sixta Dilia Zúñiga Lindao' where codigo='1000';
update area set nombre='Despacho Comisionado Edwin Arturo Ruiz Moreno' where codigo='1100';
update area set nombre='Despacho Comisionada Claudia Lucía Ortiz Cabrera' where codigo='1200';

create table carga_plan (
    id bigint generated always as identity primary key,
    vigencia int not null check (vigencia between 2026 and 2100),
    archivo text not null,
    huella text not null,
    contenido bytea not null,
    filas int not null check (filas > 0),
    autor text not null references cuenta,
    instante timestamptz not null default clock_timestamp()
);
create trigger preservar_carga_plan before update or delete on carga_plan
    for each row execute function proteger_historial();

create table linea_plan (
    id bigint generated always as identity primary key,
    vigencia int not null check (vigencia between 2026 and 2100),
    id_necesidad text not null check (length(btrim(id_necesidad)) between 1 and 40),
    ocurrencia int not null default 1,
    area varchar(4) not null references area,
    datos jsonb not null check (jsonb_typeof(datos) = 'object'),
    origen text not null check (origen in ('CARGA', 'MANUAL')),
    carga bigint references carga_plan,
    activa boolean not null default true,
    prioridad text check (prioridad in ('ALTA', 'MEDIA', 'BAJA')),
    actualizado timestamptz not null default clock_timestamp(),
    unique (vigencia, id_necesidad, ocurrencia)
);
create index linea_plan_area on linea_plan (vigencia, area) where activa;
