# Comprendre la phase 3 : l'argent bouge vraiment

À lire par les six membres : à l'oral, l'étudiant interrogé est tiré au hasard. Ce fichier est le même dans les trois dépôts.

## Réserver n'est pas payer

Jusqu'ici, un paiement accepté bloquait seulement l'argent. Image : à l'hôtel, la caution est bloquée à l'arrivée, mais prise seulement au départ.

| Action | Compte du client | Statut |
|---|---|---|
| Autorisation | 100 DH **réservés**, solde inchangé | `AUTORISEE` |
| **Capture** (encaisser) | 100 DH **débités** | `CAPTUREE` |
| **Annulation**, avant la capture | Réservation rendue | `ANNULEE` |
| **Remboursement**, après la capture | Argent recrédité | `CAPTUREE` si partiel, `REMBOURSEE` si total |

Le commerçant fait tout cela sur http://localhost:4200/ventes. S'il oublie d'encaisser, A le fait seul à 22 h 30 (temps universel).

## Deux règles

**1. Annuler OU encaisser, jamais les deux.** Dès que la capture est demandée, l'annulation est refusée. Pour rendre l'argent, il faut rembourser.

**2. Jamais plus que le prix.** Pour un achat de 100 DH : rembourser 40, puis 60, c'est bon. Rembourser 40, puis 61, c'est refusé. Les demandes en attente comptent aussi, sinon dix clics rapides dépasseraient 100 DH.

## La compensation : les banques font leurs comptes

La banque du client doit de l'argent à celle du commerçant. Elles ne font pas un virement par achat : elles comptent **une fois par jour**.

| Étape | Qui | Ce qui se passe |
|---|---|---|
| 1 | B, à 23 h | Ferme la journée et écrit un **fichier** : une ligne par capture et par remboursement |
| 2 | B | Envoie un message « le fichier est prêt » par RabbitMQ |
| 3 | C | Télécharge le fichier et vérifie qu'il n'a pas été modifié (**empreinte** SHA-256) |
| 4 | C | Compare chaque ligne avec ses propres opérations : c'est la **réconciliation** |
| 5 | Agent de la banque | Voit les différences sur http://localhost:4300/agent/rapprochement |

Exemple : 100 DH encaissés et 40 DH remboursés. La banque C doit 60 DH à la banque A. C'est le **net**.

## Les quatre différences possibles

| Écart | En clair |
|---|---|
| `ABSENTE_EMETTEUR` | Le fichier parle d'une opération que C ne connaît pas |
| `ABSENTE_SWITCH` | C a une opération que le fichier a oubliée |
| `MONTANT_DIFFERENT` | Même opération, pas le même montant |
| `STATUT_DIFFERENT` | C la connaît, mais ne l'a pas encore débitée |

Le programme **montre** l'écart. Il ne corrige jamais un solde seul : c'est à une personne de décider.

## Et si RabbitMQ est arrêté ?

B écrit le message en base **en même temps** que le fichier, puis l'envoie. Si RabbitMQ est arrêté, le message attend et part plus tard. Cette technique s'appelle l'**outbox** (« boîte d'envoi »). Image : la lettre reste dans votre boîte d'envoi tant que le facteur n'est pas passé.

## Démonstration en 3 minutes

1. Payer au terminal, puis **Encaisser** dans « Ventes ».
2. Page de l'enseignant (http://localhost:8088/enseignant/index.html), partie « Compensation » : cocher **Oublier la dernière opération**, puis **Clôturer la journée**.
3. Se connecter comme AGENT, page « Rapprochement » : l'écart `ABSENTE_SWITCH` est là.

## Ce que nous avons vérifié pour de vrai

| Essai | Résultat |
|---|---|
| 4 captures du même achat en même temps | Un seul débit |
| 10 remboursements de 30 DH en même temps sur 100 DH | 3 acceptés, 7 refusés |
| Capture et annulation en même temps | Une seule gagne, la même chez A, B et C |
| Banque arrêtée pendant une capture | Envoyée de nouveau jusqu'à la confirmation, un seul débit |
| RabbitMQ arrêté pendant deux clôtures | Les deux annonces attendent, puis partent |
| Fichier modifié (30 DH changés en 90 DH) | Rejeté en entier. Une fois corrigé et redemandé, importé |

## Où regarder dans le code

| Équipe | Fichier | Ce qu'il montre |
|---|---|---|
| A | `SettlementService` | Encaisser, rembourser, renvoyer, encaissement automatique |
| A | `StatementService` | Le relevé du jour |
| B | `SettlementStore` | Les deux règles, et la journée de chaque opération |
| B | `ClearingStore`, `ClearingFileWriter` | La clôture et l'écriture du fichier |
| B | `Outbox`, `OutboxPublisher` | Le message gardé en base puis envoyé |
| C | `SettlementProcessor` | Débiter et recréditer le compte |
| C | `ClearingStore`, `ClearingContent` | Contrôler le fichier et chercher les écarts |

## Ce qu'il faut savoir

- Chaque clôture à la main ouvre la journée suivante. Après trois clôtures, le switch est « en avance » de trois jours : c'est normal en démonstration.
- Un écart peut disparaître : si C confirme une opération après la clôture, le bouton « Comparer à nouveau » le retire.

## Cinq questions probables

**1. Pourquoi séparer autorisation et capture ?**
Le marchand vérifie d'abord que l'argent existe, puis encaisse quand la commande est prête. Si l'article manque, il annule et le client n'a jamais été débité.

**2. Que se passe-t-il si le commerçant clique deux fois sur « Rembourser » ?**
L'écran crée un `refundId`. La deuxième demande porte le même : la base la reconnaît et renvoie la première réponse. L'argent n'est rendu qu'une fois.

**3. Pourquoi comparer ligne par ligne et pas seulement les totaux ?**
Deux erreurs peuvent se cacher l'une l'autre : 50 DH en trop et 50 DH en moins donnent un total juste. La ligne, elle, montre l'erreur.

**4. À quoi sert l'empreinte du fichier ?**
C'est l'empreinte digitale du fichier. Un seul caractère changé donne une autre empreinte, et C refuse tout le fichier.

**5. Pourquoi RabbitMQ et pas un simple appel HTTP ?**
Si C est arrêté à 23 h, l'appel échoue. Avec une file, le message attend que C revienne. Et si le message se perd malgré tout, C retrouve le fichier par sa date.
