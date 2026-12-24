-- Vrai : l'étape ne se termine que par une signature électronique (DFD-96).
alter table route_steps add column signature boolean not null default false;
alter table planned_steps add column signature boolean not null default false;
alter table stays add column signature boolean not null default false;
-- Vrai : la personne qui a le document doit le signer avant qu'il puisse avancer.
alter table mails add column to_sign boolean not null default false;

-- Les circuits déjà réglés ; ceux déjà copiés sur un document ne changent pas.
update route_steps set signature = true where lower(action) in ('signer', 'signature', 'sign');

-- Une ligne par signature. Le document signé est une nouvelle version ; celle qui a été lue est conservée.
create table signatures (
    id             uuid primary key,
    mail_id        uuid         not null references mails (id),
    -- La version lue et signée, avec son empreinte.
    signed_version integer      not null,
    signed_sha256  varchar(64)  not null,
    -- La version qui porte la page de signature.
    version        integer      not null,
    -- Étape du circuit ; vide pour une signature demandée hors circuit.
    route_position integer,
    account_id     uuid         not null,
    signer_name    varchar(200) not null,
    job_title      varchar(200),
    email          varchar(320) not null,
    method         varchar(10)  not null check (method in ('DRAWN', 'TYPED')),
    ip             varchar(64),
    user_agent     varchar(300),
    signed_at      timestamp with time zone not null,
    -- Rempli quand la copie a été remplacée avant la fin : la signature ne vaut plus.
    voided_at      timestamp with time zone,
    unique (mail_id, version)
);

-- Le code envoyé au signataire ; seule son empreinte est gardée. Effacé dès qu'il a servi.
create table signature_codes (
    id         uuid primary key,
    mail_id    uuid         not null references mails (id),
    account_id uuid         not null,
    code_hash  varchar(100) not null,
    sent_at    timestamp with time zone not null,
    attempts   integer      not null,
    unique (mail_id, account_id)
);
