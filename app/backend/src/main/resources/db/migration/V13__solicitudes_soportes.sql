-- Cada solicitud y su eventual retiro forman parte del historial inmutable de la candidatura.
-- No se altera el catálogo común ni se reescriben versiones ya entregadas.
alter table soporte_evento drop constraint soporte_evento_accion_check;
alter table soporte_evento add constraint soporte_evento_accion_check
    check (accion in ('ARCHIVO','MODELO','VALIDADO','OBSERVADO','NO_APLICA','FIRMA','DATOS','SOLICITUD','RETIRO'));
alter table soporte_evento add constraint solicitud_sin_adjunto
    check (accion not in ('SOLICITUD','RETIRO') or
        (codigo ~ '^SOL_[0-9A-F]{12}$' and contenido is null and huella is null
         and (accion <> 'RETIRO' or btrim(nota) <> '')));
create unique index soporte_solicitud_unica on soporte_evento(candidatura,codigo,accion)
    where accion in ('SOLICITUD','RETIRO');
