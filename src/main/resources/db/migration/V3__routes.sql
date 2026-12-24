-- Circuit d'un type de document : les étapes à suivre, dans l'ordre, avec le délai de chacune.
create table route_steps (
    id              uuid primary key,
    request_type_id uuid         not null references request_types (id) on delete cascade,
    position        integer      not null,
    -- Ce qu'il faut faire : « Vérifier », « Signer »...
    action          varchar(100) not null,
    department_id   uuid         not null references departments (id),
    -- Vide : tout le service est averti, et quelqu'un prend le document.
    assignee_id     uuid,
    assignee_name   varchar(200),
    days            integer      not null check (days between 1 and 365)
);

create index route_steps_type_idx on route_steps (request_type_id);

-- Le circuit au moment où le document y est entré : changer les paramètres ne
-- change pas le chemin des documents déjà partis.
create table planned_steps (
    id            uuid primary key,
    mail_id       uuid         not null references mails (id),
    position      integer      not null,
    action        varchar(100) not null,
    department_id uuid         not null references departments (id),
    assignee_id   uuid,
    assignee_name varchar(200),
    days          integer      not null,
    unique (mail_id, position)
);

-- Chez qui le document a été, de quand à quand. Les noms sont ceux du moment.
create table stays (
    id              uuid primary key,
    mail_id         uuid    not null references mails (id),
    position        integer not null,
    -- Vide : au guichet, avant la transmission.
    department      varchar(100),
    assignee_id     uuid,
    assignee        varchar(200),
    action          varchar(100),
    -- Faux : une étape décidée à la main, hors du circuit prévu.
    planned         boolean not null,
    instruction     varchar(500),
    due_on          date    not null,
    started_at      timestamp with time zone not null,
    started_by_name varchar(200) not null,
    ended_at        timestamp with time zone,
    ended_by        uuid,
    ended_by_name   varchar(200),
    note            varchar(500),
    unique (mail_id, position)
);

create index stays_people_idx on stays (ended_by);

alter table mails add column completed_at timestamp with time zone;
-- Dernière étape du circuit atteinte ; -1 avant la première, ou sans circuit.
alter table mails add column route_position integer not null default -1;
-- Jour où tout devrait être fini, d'après le délai du type ; vide avant la transmission.
alter table mails add column final_due_on date;

-- Les documents déjà enregistrés : on ne connaît que l'endroit où ils sont.
insert into stays (id, mail_id, position, department, assignee_id, assignee, planned, due_on, started_at, started_by_name, ended_at, ended_by_name)
select m.id, m.id, 0, case when m.forwarded_at is null then null else d.name end,
       case when m.forwarded_at is null then null else m.assignee_id end,
       case when m.forwarded_at is null then null else m.assignee_name end,
       false, m.due_on, coalesce(m.forwarded_at, m.registered_at), m.registered_by_name,
       -- Un doublon n'est plus chez personne.
       case when m.duplicate_of is null then null else coalesce(m.forwarded_at, m.registered_at) end,
       case when m.duplicate_of is null then null else m.registered_by_name end
from mails m left join departments d on d.id = m.department_id;

update mails set final_due_on = due_on where forwarded_at is not null;
