# CARTATI - Équipe B, switch interbancaire

Routage, journal, reversal, anti-fraude, compensation et tokenisation.

**Sprint 1, équipe B.** Le dépôt contient le switch issu de
[CartatiGigaRepo à la révision `930f271`](https://github.com/AlaaBoustari/CartatiGigaRepo/tree/930f271fe9b921dc6c9b61f3109eb0a866ef6ae9/cartati-switch).
Le périmètre de S couvre l’endpoint, les contrats et leurs tests. Les preuves
attendues sur l’environnement commun sont suivies dans [les notes de déploiement](docs/deploiement-sprint-1.md).

| Service | Rôle |
|---|---|
| `switch-service` | Trouve la banque grâce au BIN, tient le journal, applique les règles anti-fraude, annule quand la banque ne répond pas, relaie captures et remboursements, écrit le fichier de compensation |
| `tokenization-service` | Remplace le numéro de carte par un jeton pour le téléphone, vérifie les cryptogrammes, bloque les rejeux |

L'enseignant peut provoquer quatre pannes et clôturer la journée à la main.

## Démarrer

Il faut Java 21, Maven, Node 22 et Docker.

**Première fois seulement :**

```powershell
java scripts/InitEnv.java ../cartati-emetteur/.env
```

Ce programme remplit `.env` avec des secrets tirés au hasard, sans les afficher. `.env` est ignoré par Git : ne jamais le commiter. Le relancer après une mise à jour du code : il ajoute seulement les variables qui manquent.

**Ordre de lancement : C, puis B, puis A**, car C signe les jetons que les autres vérifient. Les trois dépôts doivent être côte à côte dans le même dossier.

**À chaque fois :**

```powershell
powershell -ExecutionPolicy Bypass -File .\start-local.ps1
```

Ce script démarre la base et RabbitMQ, compile et lance les deux services. Ajouter `-SansCompilation` si le code n'a pas changé. Pour arrêter :

```powershell
powershell -ExecutionPolicy Bypass -File .\stop-local.ps1
```

| Élément | Adresse |
|---|---|
| Mode panne, compensation et journal (compte ENSEIGNANT) | http://localhost:8088/enseignant/index.html |
| Swagger de switch-service | http://localhost:8090/swagger-ui.html |
| Swagger de tokenization-service | http://localhost:8091/swagger-ui.html |
| PostgreSQL | localhost:5442, bases `bankati_switch` et `bankati_tokenization` |
| RabbitMQ | localhost:5672, console http://localhost:15672 |

## Documents

- [Parcours d’une requête, Sprint 0](docs/parcours-requete.md)
- [Règles communes](contracts/REGLES-COMMUNES.md) : statuts, codes, délais, ports, sécurité
- [Hypothèses à valider](contracts/HYPOTHESES.md)
- [Événements et fichier de compensation](contracts/EVENEMENTS.md)
- Explications pour l'oral : [phase 0, le socle](docs/EXPLICATION-phase-0.md), [phase 1, un paiement](docs/EXPLICATION-phase-1.md), [phase 2, les pannes](docs/EXPLICATION-phase-2.md), [phase 3, encaisser et compenser](docs/EXPLICATION-phase-3.md), [phase 4, cartes prépayées et virtuelles](docs/EXPLICATION-phase-4.md), [phase 5, payer avec le téléphone](docs/EXPLICATION-phase-5.md)
- Scénarios à jouer avec l'extension REST Client de VS Code : [phase 2](docs/scenarios-phase-2.http), [phase 3](docs/scenarios-phase-3.http), [phase 5](docs/scenarios-phase-5.http)
- [Tickets](docs/TICKETS.md) et [journal de l'IA](docs/JOURNAL_IA.md)

`contracts/` est identique dans les trois dépôts. Ne jamais le modifier dans un seul.

## Vérifier le Sprint 1

```sh
ruby scripts/check-contracts.rb
mvn --batch-mode verify
npx --yes @redocly/cli@1.34.5 lint --extends minimal contracts/*-api.yaml
```

`PaymentRelayTest` vérifie le routage par BIN. `TransactionJournalTest` vérifie
l’identifiant partagé et le PAN masqué. `AuthorizationContractTest` exerce
`POST /internal/authorizations` côté acquéreur et la requête réellement sérialisée
par le client HTTP côté émetteur. L’émetteur simulé permet de contrôler l’accord,
le refus avec son code et le résultat inconnu qui reste `EN_ATTENTE`.
