-- Campos estructurados para llenar las plantillas oficiales de ARL (Solicitud de afiliación y Adición / Prórroga).
alter table contratista_detalle
  add column if not exists datos_arl jsonb not null default '{}'::jsonb;
