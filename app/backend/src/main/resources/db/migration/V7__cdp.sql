-- El gasto se imputa a la distribución conciliada de la necesidad. Una fila por revisión.
create table cdp_version (
 estudio bigint not null references estudio, revision integer not null check (revision > 0),
 vigencia integer not null, revision_estudio integer not null, huella_presupuesto text not null,
 estado text not null check (estado in ('BORRADOR','REVISION_OAJ','CONTROL','PARA_FIRMA','DEVUELTA','RADICADA','EXPEDIDA')),
 datos jsonb not null check (jsonb_typeof(datos)='object'), accion text not null,
 autor text not null references cuenta, instante timestamptz not null default clock_timestamp(), nota text not null,
 solicitud integer, huella text, contenido bytea, numero_cdp text, fecha_cdp date,
 primary key (estudio,revision), foreign key (estudio,revision_estudio) references estudio_version(estudio,revision),
 foreign key (estudio,solicitud) references cdp_version(estudio,revision),
 check ((estado in ('RADICADA','EXPEDIDA')) = (solicitud is not null)),
 check ((accion in ('SOLICITUD','CDP')) = (contenido is not null and huella is not null)),
 check (octet_length(contenido) between 12 and 15728640),
 check ((estado='EXPEDIDA') = (numero_cdp is not null and fecha_cdp is not null)),
 check (extract(year from fecha_cdp)=vigencia)
);
create unique index no_repetir_cdp on cdp_version(vigencia,lower(numero_cdp)) where numero_cdp is not null;
create index cdp_adjuntos on cdp_version(huella) where huella is not null;
create trigger preservar_cdp before update or delete on cdp_version for each row execute function proteger_historial();

create view cdp_actual as
 select distinct on(estudio) estudio,revision,vigencia,revision_estudio,huella_presupuesto,estado,datos,
        solicitud,numero_cdp,fecha_cdp
 from cdp_version order by estudio,revision desc;

-- La consulta final debe contrastar además la huella presupuestal con la de la conciliación vigente.
create view v_soporte_cdp as
 select v.estudio, case when v.accion='SOLICITUD' then '06' else '07' end as codigo,
        v.huella,v.contenido,v.autor,v.instante,v.revision
 from cdp_actual c join cdp_version v on v.estudio=c.estudio and v.revision in (c.solicitud,c.revision)
 join estudio_actual e on e.id=c.estudio and e.revision=c.revision_estudio
 where c.estado in ('RADICADA','EXPEDIDA') and v.accion in ('SOLICITUD','CDP')
   and e.estado='REVISADO' and e.base=e.vigente and e.estado_necesidad='PRIORIZADA';
