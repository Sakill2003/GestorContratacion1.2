-- Perfil supervisor (solo consulta) y acuse de recibo del memorando, para que salga de pendientes.
alter table cuenta drop constraint cuenta_rol_check;
alter table cuenta add constraint cuenta_rol_check check (rol in
 ('ADMIN','ENLACE','CONSOLIDADOR','OAP','DAC','JEFEOAJ','OAJ','SG','TH','CANDIDATO','SUPERVISOR'));
alter table memorando_version drop constraint memorando_version_estado_check;
alter table memorando_version add constraint memorando_version_estado_check
 check (estado in ('BORRADOR','REMITIDO','DEVUELTO','RECIBIDO'));
