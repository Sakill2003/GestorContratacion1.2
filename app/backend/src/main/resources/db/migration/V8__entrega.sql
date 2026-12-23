create table entrega_juridica(
 id bigint generated always as identity primary key,
 estudio bigint not null references estudio, candidatura bigint not null references candidatura,
 sello text not null, indice jsonb not null, usuario text not null references cuenta,
 accion text not null check(accion in ('DESCARGA','SECOP')),
 proceso text not null default '', url text not null default '', instante timestamptz not null default clock_timestamp()
);
create index entregas_por_estudio on entrega_juridica(estudio,id desc);
create trigger proteger_entrega before update or delete on entrega_juridica for each row execute function proteger_historial();
