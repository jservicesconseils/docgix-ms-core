# docgix-ms-core

Service du courrier de DocGix : enregistrement au guichet, reçu, numérisation, suivi de l'original papier, registre, classement et transmission. Java 21 et Spring Boot, mêmes choix que [docgix-ms-identity](https://github.com/jservicesconseils/docgix-ms-identity).

Tickets : DFD-56 (guichet), DFD-57 (numérisation), DFD-58 (reçu), DFD-59 (registre).

## Lancer en local

Il faut Java 21 et Maven. Lancer d'abord docgix-ms-identity et son Cognito simulé, puis :

```bash
mvn spring-boot:run   # port 8082
```

La base et les copies numérisées sont gardées dans `dev/data` : supprimer ce dossier pour repartir de zéro. Tests : `mvn verify`.

## Qui a le droit

Chaque appel porte le jeton Cognito. Le service demande à docgix-ms-identity (`GET /me`) qui appelle, et garde la réponse 30 secondes : c'est le délai avant qu'une désactivation ou un changement de rôle prenne effet ici.

| Rôle | Droit |
| --- | --- |
| Administrateur | Tout, plus les services et les types de demande |
| Agent d'accueil, superviseur | Enregistrer, numériser, classer, transmettre |
| Auditeur | Consulter |
| Autres rôles | Rien pour l'instant : leurs courriers arriveront avec la boîte de tâches (DFD-46) |

Un courrier est toujours cherché avec l'organisation de l'appelant.

## Règles à connaître

- **Référence** : `NVK-2026-000001`. Le début vient du nom de l'organisation et n'appartient qu'à elle ; le numéro repart à 1 chaque année. Elle ne change jamais.
- **Statut** : calculé, jamais enregistré. Sans type ou sans service, le courrier est « à classer » ; ensuite « à transmettre », puis dans un service.
- **Reçu** : seule l'empreinte du code secret est gardée. Imprimer un nouveau reçu crée donc un nouveau code, et l'ancien ne vaut plus rien. Le code QR mène au portail, sans la référence ni le code.
- **Copie numérisée** : un PDF, ou des photos JPEG assemblées en PDF. Remplacer une copie garde les précédentes.
- **Historique** (`mail_events`) : qui, quoi, quand, pourquoi. `is_public` marque les jalons que le portail de suivi pourra montrer, sans la note ni le nom de l'agent.

Les services de l'organisation sont ici parce que le courrier en a besoin dès maintenant. DFD-24 (membres, hiérarchie) décidera s'ils y restent.

## Production

Profil Spring `prod`, PostgreSQL (schéma `core`, migrations Flyway). Variables obligatoires : `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`, `COGNITO_REGION`, `COGNITO_USER_POOL_ID`, `COGNITO_CLIENT_ID`, `IDENTITY_URL` (avec `/api/v1`), `TRACKING_URL` (adresse du portail de suivi, imprimée sur le reçu), `SCANS_BUCKET`, `SCANS_BUCKET_REGION`.

Le bucket S3 doit être privé. Le rôle AWS du service doit autoriser `s3:PutObject`, `s3:GetObject` et `s3:DeleteObject` sur ce bucket seulement.

## Pas encore fait

- Antivirus sur les copies (DFD-52) : seul le format est contrôlé. À faire avant d'ouvrir le service à de vrais clients.
- Tâche et notification pour le service qui reçoit un courrier (DFD-46, DFD-77), transmission à un groupe ou à une personne (DFD-24).
- Reçu envoyé par courriel, portail de suivi (DFD-62, DFD-66), clôture d'un courrier (DFD-74).
- Jours fériés et jours ouvrables de l'organisation (DFD-23) : seuls le samedi et le dimanche sont sautés.
