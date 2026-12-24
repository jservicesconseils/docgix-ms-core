-- Le déposant peut venir d'une autre organisation. Son nom est recopié : il reste
-- lisible sur les anciens documents même s'il change ensuite.
alter table mails add column depositor_organization varchar(200);
-- Vide : cette organisation n'était pas inscrite sur DocGix, son nom a été saisi.
alter table mails add column depositor_organization_id uuid;
-- Le compte du déposant dans cette organisation, s'il en a un.
alter table mails add column depositor_account_id uuid;

-- Les organisations invitées par courriel à s'inscrire.
create table organization_invitations (
    id              uuid primary key,
    -- Celle qui invite.
    organization_id uuid         not null references mailrooms (organization_id),
    name            varchar(200) not null,
    email           varchar(320) not null,
    sent_at         timestamp with time zone not null,
    sent_by         uuid         not null,
    sent_by_name    varchar(200) not null
);

create index organization_invitations_organization_idx on organization_invitations (organization_id, sent_at);
