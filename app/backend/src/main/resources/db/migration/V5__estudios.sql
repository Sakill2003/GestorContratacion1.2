alter table cuenta drop constraint cuenta_rol_check;
alter table cuenta add constraint cuenta_rol_check check (rol in
 ('ADMIN','ENLACE','CONSOLIDADOR','OAP','DAC','JEFEOAJ','OAJ'));

create table reparto_juridico(
  id bigint generated always as identity primary key,
  vigencia int not null, area varchar(4) not null references area,
  revisor text references cuenta, jefe text not null references cuenta,
  instante timestamptz not null default clock_timestamp()
);
create index reparto_actual on reparto_juridico(vigencia,area,id desc);
create view enlace_juridico as
  select r.vigencia,r.area,c.usuario,c.nombre
  from (select distinct on (vigencia,area) * from reparto_juridico order by vigencia,area,id desc) r
  join cuenta c on c.usuario=r.revisor and c.activa and c.rol='OAJ';

create table estudio(
  id bigint generated always as identity primary key,
  necesidad bigint not null references necesidad, contrato text not null,
  vigencia int not null, area varchar(4) not null references area,
  check(length(contrato) between 1 and 120)
);
create unique index referencia_estudio on estudio(vigencia,area,lower(contrato));
create index estudio_necesidad on estudio(necesidad);

create table estudio_word(
  huella text primary key, estudio bigint not null references estudio, contenido bytea not null,
  unique(estudio,huella), check(octet_length(contenido) between 10 and 10485760)
);
create table estudio_version(
  estudio bigint not null references estudio, revision integer not null check(revision>=1),
  estado text not null check(estado in ('BORRADOR','EN_REVISION','DEVUELTO','REVISADO')),
  datos jsonb not null, base text not null, adjunto text,
  accion text not null, autor text not null references cuenta, nota text not null,
  instante timestamptz not null default clock_timestamp(),
  primary key(estudio,revision), foreign key(estudio,adjunto) references estudio_word(estudio,huella)
);
create function base_estudio(ficha jsonb) returns text language sql immutable as $$ select encode(sha256(convert_to((ficha - array['nota','observaciones','contratista','errores','alertas','prioridad','item','fecha'])::text,'UTF8')),'hex') $$;
create view estudio_actual as
  select e.*,v.revision,v.estado,v.datos,v.base,v.adjunto,v.accion,v.autor,v.nota,v.instante,
    j.usuario as revisor,coalesce(j.nombre,'') as responsable,n.estado as estado_necesidad,
    base_estudio(n.datos) as vigente
  from estudio e join necesidad n on e.necesidad=n.id and n.area=e.area and n.vigencia=e.vigencia
  join lateral (select * from estudio_version z where z.estudio=e.id order by z.revision desc limit 1) v on true
  left join enlace_juridico j on j.vigencia=e.vigencia and j.area=e.area;
create trigger preservar_reparto before update or delete on reparto_juridico for each row execute function proteger_historial();
create trigger preservar_estudio before update or delete on estudio for each row execute function proteger_historial();
create trigger preservar_word before update or delete on estudio_word for each row execute function proteger_historial();
create trigger preservar_estudio_version before update or delete on estudio_version for each row execute function proteger_historial();
