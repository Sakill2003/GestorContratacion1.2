-- Cada revisión conserva las fechas y la referencia de la lectura de la que procede.
create table clasificacion_vrm (
    consulta uuid not null references resultado_sigep(id),
    secuencia integer not null check (secuencia>0),
    autor text not null references cuenta(usuario),
    instante timestamptz not null default clock_timestamp(),
    datos jsonb not null check (jsonb_typeof(datos->'tramos')='array' and jsonb_typeof(datos->'clasificacion')='object'),
    primary key (consulta,secuencia)
);
create trigger preservar_clasificacion_vrm before update or delete on clasificacion_vrm
for each row execute function proteger_historial();
create view lectura_vrm as
 select q.id,q.candidatura,q.version_hv,q.revision_estudio,q.usuario,r.instante,r.informe,
        coalesce(c.secuencia,0) as secuencia,c.datos,c.autor as clasificador,c.instante as clasificada,
        not exists(select 1 from soporte_evento se where se.candidatura=q.candidatura and se.instante>q.instante
            and se.accion='ARCHIVO' and se.codigo in ('COMP_FORMACION','COMP_EXPERIENCIA','COMP_TARJETA','COMP_IDENTIDAD','08')) as vigente
 from consulta_sigep q join resultado_sigep r on r.id=q.id
 left join lateral (select secuencia,datos,autor,instante from clasificacion_vrm
                   where consulta=q.id order by secuencia desc limit 1) c on true;
