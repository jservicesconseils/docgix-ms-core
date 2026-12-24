-- Les cartes en haut de « Mes documents », dans l'ordre choisi par l'organisation.
-- Sans ligne pour une organisation : toutes les cartes, avec les mots de DocGix.
create table inbox_cards (
    id              uuid primary key,
    organization_id uuid        not null references mailrooms (organization_id),
    -- Quels documents la carte compte (InboxCard.Kind). STEP : une étape propre à l'organisation.
    kind            varchar(20) not null,
    position        integer     not null,
    -- Vide : le mot de DocGix, dans la langue de chacun.
    name            varchar(40),
    description     varchar(80),
    shown           boolean     not null
);

create index inbox_cards_organization_idx on inbox_cards (organization_id);

-- L'étape de travail où la personne qui a le document l'a placé : une carte de genre STEP.
alter table mails add column step_id uuid references inbox_cards (id) on delete set null;
