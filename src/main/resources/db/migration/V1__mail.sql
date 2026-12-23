-- organization_id et les colonnes *_by viennent de docgix-ms-identity : pas de
-- clé étrangère possible. Les noms des agents sont recopiés, pour que
-- l'historique reste lisible même si leur compte change.

create table mailrooms (
    organization_id  uuid primary key,
    -- Début des références (NVK-2026-000001). Unique entre organisations, pour
    -- qu'une référence désigne un seul courrier sur toute la plateforme.
    reference_prefix varchar(6)  not null unique,
    last_year        integer     not null,
    last_number      integer     not null,
    created_at       timestamp with time zone not null
);

create table departments (
    id              uuid primary key,
    organization_id uuid         not null references mailrooms (organization_id),
    name            varchar(100) not null,
    active          boolean      not null,
    unique (organization_id, name)
);

create table request_types (
    id              uuid primary key,
    organization_id uuid         not null references mailrooms (organization_id),
    name            varchar(100) not null,
    -- Délai de traitement proposé à la transmission, en jours.
    processing_days integer      not null check (processing_days between 1 and 365),
    active          boolean      not null,
    unique (organization_id, name)
);

create table mails (
    -- Choisi par l'interface : renvoyer le même formulaire ne crée pas de doublon.
    id                 uuid primary key,
    organization_id    uuid         not null references mailrooms (organization_id),
    reference          varchar(20)  not null unique,
    channel            varchar(20)  not null check (channel in ('COUNTER', 'POST', 'ONLINE')),
    -- Vides : le courrier reste « à classer ».
    request_type_id    uuid references request_types (id),
    department_id      uuid references departments (id),
    subject            varchar(200) not null,
    -- Jour où le courrier est arrivé ; registered_at est le moment de la saisie.
    received_on        date         not null,
    registered_at      timestamp with time zone not null,
    registered_by      uuid         not null,
    registered_by_name varchar(200) not null,

    depositor_name     varchar(200) not null,
    depositor_phone    varchar(20),
    depositor_email    varchar(320),

    -- Internes : jamais montrés au déposant.
    item_count         integer      not null check (item_count between 1 and 999),
    originals          varchar(20)  not null check (originals in ('KEPT', 'RETURNED', 'NONE')),

    due_on             date         not null,
    forwarded_at       timestamp with time zone,
    duplicate_of       uuid references mails (id),

    scan_required      boolean      not null,
    scan_version       integer      not null default 0,

    receipt_count      integer      not null default 0,
    -- Empreinte du code secret du dernier reçu ; le code lui-même n'est gardé nulle part.
    receipt_code_hash  varchar(100),
    constraint mails_not_own_duplicate check (duplicate_of <> id)
);

create index mails_organization_idx on mails (organization_id, registered_at);

-- Qui a fait quoi, quand et pourquoi. Rien n'y est jamais modifié.
create table mail_events (
    id              uuid primary key,
    mail_id         uuid         not null references mails (id),
    kind            varchar(30)  not null,
    -- Vrai : jalon que le portail de suivi pourra montrer, sans la note ni l'agent.
    is_public       boolean      not null,
    at              timestamp with time zone not null,
    by_id           uuid         not null,
    by_name         varchar(200) not null,
    request_type    varchar(100),
    department      varchar(100),
    note            varchar(500)
);

create index mail_events_mail_idx on mail_events (mail_id, at);

-- Où se trouve l'original papier.
create table mail_movements (
    id      uuid primary key,
    mail_id uuid         not null references mails (id),
    kind    varchar(20)  not null check (kind in ('RECEIVED', 'STORED', 'HANDED_OVER', 'RETURNED')),
    place   varchar(200) not null,
    at      timestamp with time zone not null,
    by_id   uuid         not null,
    by_name varchar(200) not null
);

create index mail_movements_mail_idx on mail_movements (mail_id, at);

-- Une ligne par version : remplacer une copie garde les précédentes.
create table mail_scans (
    id          uuid primary key,
    mail_id     uuid         not null references mails (id),
    version     integer      not null,
    storage_key varchar(200) not null,
    size_bytes  bigint       not null,
    page_count  integer      not null,
    sha256      varchar(64)  not null,
    at          timestamp with time zone not null,
    by_id       uuid         not null,
    by_name     varchar(200) not null,
    unique (mail_id, version)
);
