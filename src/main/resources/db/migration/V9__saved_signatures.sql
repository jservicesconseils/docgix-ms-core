-- La signature qu'une personne a dessinée ou importée une fois, pour l'appliquer ensuite (DFD-96).
create table saved_signatures (
    account_id uuid primary key,
    image      bytea not null,
    saved_at   timestamp with time zone not null
);

-- D'où vient la signature : tracée, écrite, importée en image, ou enregistrée à l'avance.
alter table signatures add column source varchar(10);
update signatures set source = method;
alter table signatures alter column source set not null;
alter table signatures drop column method;
