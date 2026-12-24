# docgix-ms-core

Service des documents de DocGix : courrier, contrat, facture ou toute autre pièce. Lecture du document numérisé, enregistrement au guichet, reçu, suivi de l'original papier, registre, transmission à un service ou à une personne, circuit et parcours, signature électronique, notifications. Java 21 et Spring Boot, mêmes choix que [docgix-ms-identity](https://github.com/jservicesconseils/docgix-ms-identity). Dans le code, un document s'appelle `Mail` et son type `RequestType`.

Tickets : DFD-56 (guichet), DFD-57 (numérisation), DFD-58 (reçu), DFD-59 (registre), DFD-96 (signature).

## Lancer en local

Il faut Java 21, Maven, et Tesseract pour lire les photos (`brew install tesseract tesseract-lang`, ou `apt install tesseract-ocr tesseract-ocr-fra`). Sans Tesseract, tout marche, mais seuls les PDF qui contiennent du texte préremplissent la fiche. Lancer d'abord docgix-ms-identity et son Cognito simulé, puis :

```bash
mvn spring-boot:run   # port 8082
```

La base et les copies numérisées sont gardées dans `dev/data` : supprimer ce dossier pour repartir de zéro. Aucun courriel ne part en local : le code pour signer est écrit dans la console. Tests : `mvn verify`.

## Qui a le droit

Chaque appel porte le jeton Cognito. Le service demande à docgix-ms-identity (`GET /me`) qui appelle, et garde la réponse 30 secondes : c'est le délai avant qu'une désactivation ou un changement de groupe prenne effet ici.

Les droits viennent des groupes de la personne, que chaque organisation règle dans docgix-ms-identity. `Permission.java` dit lesquels servent ici ; chaque adresse des contrôleurs nomme celui qu'elle demande.

- `registry.read`, `front-desk.register` et `scan.add` donnent chacun la lecture de tous les documents.
- `registry.forward` permet d'agir sur les documents confiés à d'autres, et de sortir un document de son circuit avec un motif.
- Les droits `inbox.*` ne valent que pour les documents confiés à la personne ou à ses services. Même sans eux, elle peut les consulter.

Un document est toujours cherché avec l'organisation de l'appelant.

## Règles à connaître

- **Référence** : `NVK-2026-000001`. Le début vient du nom de l'organisation et n'appartient qu'à elle ; le numéro repart à 1 chaque année. Elle ne change jamais.
- **Listes** : services, types, canaux, originaux, déplacements et lieux appartiennent à l'organisation. `kind` dit ce qu'un choix change dans l'application. Un choix déjà utilisé se retire, il ne se supprime pas.
- **Lecture** : le document est numérisé d'abord (`POST /mails/drafts`), lu sur cette machine, et rien ne part ailleurs. Ce qui est lu n'est qu'une proposition. Un brouillon oublié est effacé après un jour.
- **Destinataire** : un service, et une personne si on la connaît. Sans personne, tout le service est averti et l'un d'eux prend le document.
- **Déposant** : un particulier, ou quelqu'un qui dépose pour une organisation (`depositor_organization`). Inscrite sur DocGix, on la choisit avec la personne (`GET /depositors/organizations`) ; les noms sont relus dans docgix-ms-identity à l'enregistrement. Sinon, son nom est saisi, et `POST /mails/{id}/depositor-invitation` l'invite par courriel à s'inscrire : une fois par semaine au plus à la même adresse, trente par jour et par organisation. Le courriel ne dit rien du document.
- **Circuit** (`route_steps`) : les étapes d'un type de document (quoi faire, quel service, quelle personne, combien de jours). Le délai du type est leur somme. Le circuit est copié sur le document à la première transmission (`planned_steps`) : le modifier ensuite ne change que les suivants. Un document sorti du circuit revient ensuite à l'étape quittée. Marquer « traité » mène à l'étape suivante, puis à la fin.
- **Parcours** (`stays`) : chaque passage chez quelqu'un, avec sa date de début, son échéance et sa fin. Les jours et les retards se calculent à la lecture, en jours ouvrables (`WorkDays`), dans le fuseau de l'organisation. Qui a eu le document peut en suivre la suite.
- **Étapes visibles par le demandeur** (`visible_to_depositor`) : l'organisation les coche dans le circuit de chaque type. Par défaut, aucune : le demandeur voit seulement que le document est reçu, en traitement ou traité. Comme le reste du circuit, le choix est copié sur le document à la première transmission.
- **Dépôts dans d'autres organisations** (`GET /deposits`, droit `deposits.read`) : tout document dont `depositor_organization_id` est l'organisation de l'appelant. C'est la seule lecture qui traverse les organisations : `Deposit.java` ne montre ni les étapes cachées, ni leur nombre, ni les agents, ni les notes, ni la copie numérisée.
- **Organisation inscrite après coup** : ses anciens dépôts, saisis à la main, lui sont rattachés quand la personne qui a reçu l'invitation ouvre ses dépôts. Le courriel vérifié fait foi, jamais le nom.
- **Cartes de « Mes documents »** (`inbox_cards`) : l'organisation choisit lesquelles montrer, leur nom et leur ordre (`PUT /mailroom/cards`). Ce que chacune compte est fixe. Sans nom choisi, l'interface traduit le mot de DocGix. Elle ajoute aussi ses propres étapes de travail (genre `STEP`, dix au plus), comme « En attente de signature ».
- **Étape de travail** (`mails.step_id`) : qui a le document le place dans l'une de ces étapes (`PUT /mails/{id}/step`). Elle dit où en est le travail, sans changer le circuit ni l'échéance, et se vide quand le document part ailleurs ou est traité. Supprimer une étape laisse ses documents à traiter.
- **Statistiques** (`GET /statistics?from=&to=`) : tout est calculé à la lecture, en jours ouvrables. `statistics.read` ouvre le tableau de bord ; le temps par employé demande en plus `statistics.people`. Un « passage » va de l'arrivée d'un document dans un service à son départ : le confier à un collègue ne le coupe pas. Un document encore confié à personne n'est compté qu'au service. Le service qui bloque est celui où s'accumulent le plus de jours de retard. Celui qui excelle a au moins trois passages terminés, dont 80 % à temps, les documents en retard en ce moment comptant contre lui. `stays.department_id` garde le lien quand un service change de nom.
- **Rappel** : à partir du jour ouvrable qui précède l'échéance, `GET /notifications` ajoute le document dans `dueSoon`.
- **Statut** : calculé, jamais enregistré. Sans type ou sans service, le document est « à classer » ; ensuite « à transmettre », puis dans un service, puis « traité ».
- **Signature** : une étape du circuit, ou une transmission libre, peut demander une signature (`signature`). Le document ne peut alors avancer que signé ou refusé, par la personne qui l'a : le droit de gérer tout le registre ne suffit pas pour signer, seulement pour l'envoyer à quelqu'un d'autre. Elle lit une version précise, reçoit un code par courriel (10 minutes, 5 essais), puis applique sa signature : tracée, importée en image, écrite, ou enregistrée à l'avance dans « Ma signature » (`/api/v1/my-signature`), que son propriétaire seul peut voir et appliquer. Une page est ajoutée au PDF (signataire, date, identité confirmée, empreinte SHA-256 de la version lue), et ce PDF devient une nouvelle version ; la version lue est conservée. Aucun prestataire extérieur.
- **Refus de signer** : avec un motif. Le document revient au guichet, puis reprend à l'étape refusée.
- **Copie remplacée avant la fin** : les signatures déjà faites sont annulées (`voided_at`) et le circuit repart de la première. Une fois le document signé et traité, sa copie ne se remplace plus.
- **Reçu** : seule l'empreinte du code secret est gardée. Imprimer un nouveau reçu crée donc un nouveau code, et l'ancien ne vaut plus rien. Le code QR mène au portail, sans la référence ni le code.
- **Copie numérisée** : un PDF, ou des photos JPEG assemblées en PDF. Remplacer une copie garde les précédentes.
- **Historique** (`mail_events`) : qui, quoi, quand, pourquoi. `is_public` marque les jalons que le portail de suivi pourra montrer, sans la note ni le nom de l'agent.

Les services de l'organisation et leurs agents sont ici parce que le guichet en a besoin dès maintenant ; les comptes restent dans docgix-ms-identity (`GET /directory`). DFD-24 (hiérarchie) décidera s'ils y restent.

## Production

Profil Spring `prod`, PostgreSQL (schéma `core`, migrations Flyway). Variables obligatoires : `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`, `COGNITO_REGION`, `COGNITO_USER_POOL_ID`, `COGNITO_CLIENT_ID`, `IDENTITY_URL` (avec `/api/v1`), `APP_URL` (adresse de l'interface), `TRACKING_URL` (adresse du portail de suivi, imprimée sur le reçu), `SCANS_BUCKET`, `SCANS_BUCKET_REGION`, `EMAIL_FROM` (expéditeur, vérifié dans Amazon SES), `EMAIL_REGION`.

Le bucket S3 doit être privé. Le rôle AWS du service doit autoriser `s3:PutObject`, `s3:GetObject` et `s3:DeleteObject` sur ce bucket seulement, et `ses:SendEmail` pour l'expéditeur.

## Pas encore fait

- Antivirus sur les copies (DFD-52) : seul le format est contrôlé. À faire avant d'ouvrir le service à de vrais clients.
- Notification par courriel (DFD-77) : elle n'existe que dans l'application.
- Signature par une personne extérieure à l'organisation (déposant, cocontractant), et signature avec un certificat qualifié.
- Écriture à la main : Tesseract la lit mal, la fiche se remplit alors à la main.
- Reçu envoyé par courriel, portail de suivi (DFD-62, DFD-66).
- Jours fériés et semaine de travail propres à l'organisation (DFD-23) : les délais comptent du lundi au vendredi, jours fériés compris.
