create table area (
 codigo varchar(4) primary key, nombre text not null, sigla text unique not null, legado text unique not null
);
create table cuenta (
 usuario varchar(60) primary key, nombre varchar(120) not null, hash text not null,
 rol text not null check (rol in ('ADMIN','CONSOLIDADOR','ENLACE')),
 area varchar(4) references area, activa boolean not null default true,
 temporal boolean not null default true, intentos int not null default 0, bloqueada timestamptz,
 check ((rol='ENLACE')=(area is not null))
);
create unique index un_enlace_activo on cuenta(area) where activa and rol='ENLACE';
create table tabla (
 vigencia int primary key check(vigencia between 2026 and 2100),
 fuente text not null, creada timestamptz not null default now(), autor text not null
);
create table tarifa (
 vigencia int references tabla, codigo varchar(15), perfil text not null,
 mensual bigint not null check(mensual>0), fuente text not null, formacion text not null, experiencia text not null,
 primary key(vigencia,codigo)
);
create table escenario (
 vigencia int primary key, base int not null references tabla, incremento numeric(9,6) not null,
 referencia text not null, check (base<=vigencia), check(base<vigencia or incremento=0)
);
create table lote (
 id bigint generated always as identity primary key, area varchar(4) references area not null,
 vigencia int not null, huella text not null, motivo text not null, cabecera jsonb not null, usuario text not null references cuenta,
 creado timestamptz default now(), unique(area,vigencia,huella)
);
create table necesidad (
 id bigint generated always as identity primary key, area varchar(4) not null references area,
 vigencia int not null check(vigencia between 2026 and 2100), revision integer not null default 1,
 estado text not null default 'BORRADOR' check(estado in ('BORRADOR','ENVIADA','DEVUELTA','PRIORIZADA','ARCHIVADA')),
 lote bigint references lote, fila integer, original jsonb, huella text, datos jsonb not null,
 tipo text generated always as (datos->>'tipo') stored,
 objeto text generated always as (datos->>'objeto') stored,
 rubro text generated always as (datos->>'rubro') stored,
 total numeric generated always as ((datos->>'total')::numeric) stored,
 actual numeric generated always as ((datos->>'actual')::numeric) stored,
 futura numeric generated always as ((datos->>'futura')::numeric) stored,
 actualizado timestamptz default now() not null, unique(lote,fila),
 check(jsonb_typeof(datos)='object'), check(revision>=1)
);
create index bandeja on necesidad(vigencia,area,estado);
create unique index no_duplicar_carga on necesidad(area,vigencia,huella) where huella is not null and estado<>'ARCHIVADA';
create table bitacora (
 id bigint generated always as identity primary key, instante timestamptz not null default clock_timestamp(),
 usuario text not null, accion text not null, referencia text not null, necesidad bigint references necesidad,
 revision int, detalle jsonb, unique(necesidad,revision)
);
create view consolidado_paa as
 select vigencia, area, datos->>'gasto' gasto, tipo, count(*) cantidad, sum(actual) actual, sum(futura) futura, sum(total) total
 from necesidad where estado='PRIORIZADA' group by vigencia,area,datos->>'gasto',tipo;
create function proteger_historial() returns trigger language plpgsql as $$
begin raise exception 'El historial solo admite inserciones'; end $$;
create trigger proteger_bitacora before update or delete on bitacora for each row execute function proteger_historial();
