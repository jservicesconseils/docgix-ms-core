-- Les autres listes déroulantes du guichet, gérées par chaque organisation. Une
-- organisation créée avant cette version les reçoit au prochain usage (MailroomSetup).
create table list_items (
    id              uuid primary key,
    organization_id uuid         not null references mailrooms (organization_id),
    list            varchar(20)  not null check (list in ('CHANNELS', 'ORIGINALS', 'MOVEMENTS', 'PLACES')),
    name            varchar(100) not null,
    -- Ce que le choix change dans l'application (MailroomList.java) ; vide pour un lieu.
    kind            varchar(20),
    active          boolean      not null,
    unique (organization_id, list, name)
);

-- Le nom choisi est recopié : renommer ou supprimer un choix ne change pas les anciens
-- courriers. Vide sur ceux d'avant cette version : l'interface traduit alors le code.
alter table mails add column channel_name varchar(100);
alter table mails add column originals_name varchar(100);
alter table mail_movements add column kind_name varchar(100);

-- Document numérisé avant l'enregistrement du courrier. Effacé quand le courrier
-- est enregistré, ou un jour plus tard si le formulaire a été abandonné.
create table scan_drafts (
    id              uuid primary key,
    organization_id uuid         not null references mailrooms (organization_id),
    storage_key     varchar(200) not null,
    size_bytes      bigint       not null,
    page_count      integer      not null,
    sha256          varchar(64)  not null,
    created_at      timestamp with time zone not null
);

create index scan_drafts_organization_idx on scan_drafts (organization_id, created_at);

-- Qui travaille dans quel service. Une personne peut être dans plusieurs services.
-- Son nom et son état viennent de docgix-ms-identity.
create table department_members (
    id              uuid primary key,
    organization_id uuid not null,
    department_id   uuid not null references departments (id) on delete cascade,
    account_id      uuid not null,
    unique (department_id, account_id)
);

create index department_members_account_idx on department_members (account_id);

-- La personne qui traite le courrier. Vide : tout le service le voit, et quelqu'un le prend.
alter table mails add column assignee_id uuid;
alter table mails add column assignee_name varchar(200);
alter table mail_events add column assignee varchar(200);

create table notifications (
    id         uuid primary key,
    account_id uuid        not null,
    mail_id    uuid        not null references mails (id),
    -- Vrai : adressé à cette personne ; faux : à tout son service.
    personal   boolean     not null,
    created_at timestamp with time zone not null,
    read_at    timestamp with time zone
);

create index notifications_account_idx on notifications (account_id, created_at);
create index notifications_mail_idx on notifications (mail_id);
