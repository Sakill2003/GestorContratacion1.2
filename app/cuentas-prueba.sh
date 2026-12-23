#!/usr/bin/env bash
# Crea (una sola vez) cuentas de PRUEBA en la base local. La clave queda en secretos.env, línea PRUEBA_CLAVE.
set -e
H="$USERPROFILE/herramientas-cnsc"
[ -d "$H" ] || H=/c/Users/$USERNAME/herramientas-cnsc
grep -q '^PRUEBA_CLAVE=' "$H/secretos.env" || \
  echo "PRUEBA_CLAVE=$(python -c "import secrets,string;print(''.join(secrets.choice(string.ascii_letters+string.digits) for _ in range(16)))")" >> "$H/secretos.env"
. <(tr -d '\r' < "$H/secretos.env")
PGPASSWORD="$PG_SUPER" "$H/pgsql/bin/psql" -h 127.0.0.1 -p 5433 -U postgres -d gestor -q -v ON_ERROR_STOP=1 -v clave="$PRUEBA_CLAVE" <<'SQL'
create extension if not exists pgcrypto;
insert into cuenta(usuario,nombre,rol,area,hash,temporal) values
 ('prueba.admin','Prueba Administrador','ADMIN',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.planeacion','Prueba Planeación','OAP',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.area','Prueba Enlace de área','ENLACE','2400',crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.juridica','Prueba Enlace OAJ','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.everardo','Everardo (enlace OAJ)','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.carolina','Carolina (enlace OAJ)','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.hamilton','Hamilton (enlace OAJ)','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.claudia','Claudia (enlace OAJ)','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.felipe','Felipe (enlace OAJ)','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.juan','Juan (enlace OAJ)','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.anac','Ana C. (enlace OAJ)','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.david','David (enlace OAJ)','OAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.jefeoaj','Prueba Jefatura OAJ','JEFEOAJ',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.secretaria','Prueba Secretaría General','SG',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.financiera','Prueba Apoyo Corporativo','DAC',null,crypt(:'clave',gen_salt('bf',12)),false),
 ('prueba.supervisor','Prueba Supervisor general','SUPERVISOR',null,crypt(:'clave',gen_salt('bf',12)),false)
on conflict do nothing;
SQL
echo "Cuentas de prueba listas."
