-- Registro por vigencia de la versión conciliada. Las modificaciones no borran cortes anteriores.
create table paa_corte (
 vigencia int not null,
 version int not null check (version>0),
 presupuesto int not null,
 huella text not null check(length(huella)=64),
 resumen jsonb not null check (jsonb_typeof(resumen)='object'),
 instante timestamptz not null default now(),
 primary key(vigencia,version),
 unique(vigencia,huella),
 foreign key(vigencia,presupuesto) references expediente_presupuestal(vigencia,revision)
);
create table paa_aprobacion (
 vigencia int not null, version int not null,
 registro int not null check(registro>0),
 referencia text not null,
 fecha date not null,
 usuario text not null references cuenta,
 rol text not null check(rol in ('OAP','DAC')),
 instante timestamptz not null default now(),
 motivo text not null,
 archivo bytea not null,
 sha text unique not null check(sha=encode(sha256(archivo),'hex')),
 primary key(vigencia,version,registro),
 foreign key(vigencia,version) references paa_corte(vigencia,version)
);
create trigger proteger_paa before update or delete on paa_corte for each row execute function proteger_historial();
create trigger proteger_aprobacion before update or delete on paa_aprobacion for each row execute function proteger_historial();
