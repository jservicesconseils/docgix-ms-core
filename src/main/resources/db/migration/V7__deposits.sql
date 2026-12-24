-- Les étapes que le demandeur peut voir. Rien n'est montré tant que l'organisation ne l'a pas choisi.
alter table route_steps add column visible_to_depositor boolean not null default false;
alter table planned_steps add column visible_to_depositor boolean not null default false;
-- L'étape du circuit de chaque séjour ; vide hors du circuit, et pour les séjours d'avant.
alter table stays add column route_position integer;

-- Le nom que voient les organisations qui ont déposé ici ; recopié de docgix-ms-identity à chaque enregistrement.
alter table mailrooms add column organization_name varchar(200);
update mailrooms set organization_name = reference_prefix;
alter table mailrooms alter column organization_name set not null;

create index mails_depositor_organization_idx on mails (depositor_organization_id, registered_at);
create index organization_invitations_email_idx on organization_invitations (email);
