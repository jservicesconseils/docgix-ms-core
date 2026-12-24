-- Les statistiques suivent un service même s'il change de nom. Le nom du moment
-- reste dans stays.department ; il sert seul si le service est supprimé.
alter table stays add column department_id uuid references departments (id) on delete set null;

update stays set department_id = (
    select d.id from departments d join mails m on m.organization_id = d.organization_id
    where m.id = stays.mail_id and d.name = stays.department)
where department is not null;
