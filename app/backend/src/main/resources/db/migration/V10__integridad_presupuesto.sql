alter table pdf_presupuestal add constraint pdf_presupuestal_huella check (sha256=encode(sha256(contenido),'hex'));
create trigger proteger_pdf_presupuestal before update or delete on pdf_presupuestal
for each row execute function proteger_historial();
