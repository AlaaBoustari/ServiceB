# Comprendre la phase 1 : un paiement de bout en bout

À lire par les six membres : à l'oral, l'étudiant interrogé est tiré au hasard. Ce fichier est le même dans les trois dépôts.

## Les trois acteurs

| Acteur | Dépôt | Son travail | Image simple |
|---|---|---|---|
| **A**, l'acquéreur | `cartati-acquereur` | La boutique, le terminal, la commande | La caisse |
| **B**, le switch | `cartati-switch` | Trouver la bonne banque, noter, surveiller la fraude | Le centre de tri postal |
| **C**, l'émetteur | `cartati-emetteur` | Les clients, les comptes, les cartes, la décision | La banque du client |

**A ne parle jamais directement à C.** Tout passe par B.

## Un achat en ligne

**Étape 1 : vérifier que c'est bien le client. Aucun argent ne bouge.**

1. Le client choisit ses produits. A calcule le prix à partir de **sa** base, jamais à partir du navigateur.
2. Le client tape sa carte. A crée un paiement `EN_ATTENTE` et un identifiant de transaction (UUID), qui servira aussi chez B et C.
3. B note la demande, regarde les 6 premiers chiffres (le BIN) pour trouver la banque, puis applique l'anti-fraude.
4. C vérifie le numéro, la date, le CVV et l'état de la carte. Si tout va bien, C envoie un code par SMS (simulé).

**Étape 2 : payer.**

5. Le client tape le code **sur la page de sa banque**. La boutique ne voit jamais ce code.
6. De retour à la boutique, A demande l'autorisation à B, qui la demande à C.
7. C verrouille le compte, vérifie plafonds et solde, puis **réserve** la somme.
8. La réponse revient par le même chemin : `AUTORISEE` ou `REFUSEE` avec un code.

Au terminal, il n'y a que l'étape 2, sans code SMS.

### Réservé ou débité ?

Après un achat de 377,90 DH sur un compte de 10 000 DH :

| Solde | Réservé | Disponible |
|---|---|---|
| 10 000,00 | 377,90 | 9 622,10 |

L'argent est mis de côté. Il partira vraiment avec la **capture**, en phase 3.

## Trois réponses possibles, pas deux

| Ce qui arrive | Ce que fait le système | Pourquoi |
|---|---|---|
| C répond | On suit sa décision | Cas normal |
| C est éteinte, la demande n'est pas partie | `REFUSEE`, `BANQUE_INDISPONIBLE` | On est sûr que rien n'a été réservé |
| La demande est partie, mais C ne répond pas en 5 s | Le paiement reste `EN_ATTENTE` | C a **peut-être** réservé l'argent |

Dire « refusé » dans le troisième cas serait un mensonge possible : le client paierait deux fois. La phase 2 réglera ce doute avec le **reversal** (l'annulation automatique).

Dans le code, ces trois cas sont le type `Outcome` : `Answered`, `NotSent`, `Unknown`.

## La sécurité ajoutée

| Protection | Comment |
|---|---|
| Identité | Jeton JWT signé par C (RS256). Chaque service vérifie la signature lui-même |
| Entre services | Un jeton de 5 minutes, valable pour **un seul** destinataire |
| Mot de passe | Compte bloqué après 5 échecs. Seul un ADMIN débloque |
| Numéro de carte | Chiffré (AES-GCM) chez C. Chez A et B, seulement la version masquée |
| CVV | **Jamais enregistré.** C le recalcule à partir de la carte et d'une clé secrète |
| Code SMS | Seulement son empreinte en base. 3 minutes, 3 essais, une seule utilisation |
| Journaux | Ni numéro complet, ni CVV, ni code, ni jeton |
| Adresses internes | `/internal/...` n'est pas ouvert par la gateway |

## Où regarder dans le code

| Équipe | Fichier | Ce qu'il montre |
|---|---|---|
| A | `PaymentService` | Les deux étapes d'un paiement en ligne |
| A | `PaymentStore` | Une demande d'autorisation ne part qu'une fois |
| B | `PaymentRelay` | Tout le trajet : noter, contrôler, transmettre |
| B | `FraudRules` | Les trois règles anti-fraude |
| C | `AuthorizationProcessor` | La décision et le verrou sur le compte |
| C | `AuthenticationProcessor` | Le code SMS |
| C | `AuthService` | Le blocage après 5 échecs |

## Ce qui n'est pas encore fait

- Un paiement `EN_ATTENTE` le reste jusqu'à la phase 2. L'argent peut donc rester réservé chez C.
- Un utilisateur bloqué garde un jeton valable 30 minutes au maximum dans les services autres que `user-service`.
- L'agent crée clients, comptes et cartes par l'API ou par `creer-demo.mjs`. Son écran arrive en phase 2.
- Tout est en HTTP sur le poste local. En ligne, il faudra HTTPS.

## Cinq questions probables

**1. Pourquoi verrouiller le compte avant de lire le solde ?**
Compte à 150 DH, deux paiements de 100 DH en même temps. Sans verrou, les deux lisent 150 et passent. Avec `PESSIMISTIC_WRITE`, le second attend, lit 50 et il est refusé.

**2. Le client clique deux fois sur « Payer ». Que se passe-t-il ?**
Un seul paiement. La base n'accepte qu'un paiement actif par commande (index unique). Chez C, le même identifiant de transaction renvoie la même réponse sans réserver de nouveau : c'est l'**idempotence**.

**3. Pourquoi ne pas répondre « refusé » quand la banque ne répond pas ?**
Parce qu'on ne sait pas. L'argent est peut-être réservé. On garde `EN_ATTENTE`.

**4. Pourquoi chaque service vérifie-t-il le jeton, alors qu'il y a une gateway ?**
Parce qu'on peut appeler un service directement sur son port. La gateway n'est pas un mur suffisant.

**5. Pourquoi les montants sont-ils en centimes dans les messages ?**
`0.1 + 0.2` ne donne pas exactement `0.3` avec des nombres à virgule. En centimes entiers, il n'y a pas d'erreur. En Java, on calcule avec `BigDecimal`.
