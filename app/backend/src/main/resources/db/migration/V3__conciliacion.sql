alter table cuenta drop constraint cuenta_rol_check;
alter table cuenta add constraint cuenta_rol_check check(rol in ('ADMIN','ENLACE','CONSOLIDADOR','OAP','DAC'));
create table pdf_presupuestal(
 sha256 text primary key, vigencia int not null, tipo text not null, contenido bytea not null,
 autor text not null, fecha timestamptz default now(), unique(vigencia,tipo,sha256)
);
create table expediente_presupuestal(
 vigencia int not null, revision int not null, datos jsonb not null,
 autor text not null, motivo text not null, instante timestamptz not null default now(), primary key(vigencia,revision)
);
create table cierre_area(
 id bigint generated always as identity primary key, vigencia int not null, area varchar(4) references area not null,
 ultima bigint not null, usuario text not null, constancia text not null, instante timestamptz default now()
);
create table conformidad(
 vigencia int not null, huella text not null, rol text check(rol in ('OAP','DAC')), usuario text references cuenta,
 soporte text not null, instante timestamptz default now(), informe jsonb not null, primary key(vigencia,huella,rol),
 unique(vigencia,huella,usuario)
);
create trigger proteger_conf before update or delete on conformidad for each row execute function proteger_historial();
create trigger proteger_expediente before update or delete on expediente_presupuestal for each row execute function proteger_historial();
create trigger proteger_cierre before update or delete on cierre_area for each row execute function proteger_historial();
