alter table cuenta drop constraint cuenta_rol_check;
alter table cuenta add constraint cuenta_rol_check check (rol in
 ('ADMIN','ENLACE','CONSOLIDADOR','OAP','DAC','JEFEOAJ','OAJ','SG','TH','CANDIDATO'));

create table candidatura (
 id bigint generated always as identity primary key, estudio bigint not null references estudio,
 usuario text not null unique references cuenta, documento text not null, asigno text not null references cuenta,
 activa boolean not null default true, instante timestamptz not null default clock_timestamp()
);
create unique index un_candidato_actual on candidatura(estudio) where activa;

create table soporte_evento (
 id bigint generated always as identity primary key,
 candidatura bigint not null references candidatura, codigo text not null,
 accion text not null check(accion in ('ARCHIVO','MODELO','VALIDADO','OBSERVADO','NO_APLICA','FIRMA','DATOS')),
 autor text not null references cuenta, instante timestamptz not null default clock_timestamp(),
 nota text not null default '', detalle jsonb not null default '{}', huella text, contenido bytea,
 check ((accion in ('ARCHIVO','MODELO')) = (contenido is not null and huella is not null)),
 check (octet_length(contenido) between 10 and 15728640)
);
create index soporte_reciente on soporte_evento(candidatura,codigo,id desc);
create trigger conservar_soporte before update or delete on soporte_evento for each row execute function proteger_historial();

create view expediente_cps as
select e.id,e.contrato,e.vigencia,e.area,e.revision,e.estado,e.adjunto,e.revisor,e.base,e.vigente,e.estado_necesidad,
       e.datos->>'objeto' as objeto,e.datos->>'perfil' as perfil,a.nombre as dependencia,
       c.id as candidato,c.usuario,c.documento,u.nombre,u.activa as habilitada,
       coalesce((select max(id) from soporte_evento x where x.candidatura=c.id),0) as ultima
from estudio_actual e join area a on e.area=a.codigo
left join candidatura c on c.estudio=e.id and c.activa
left join cuenta u on u.usuario=c.usuario;
