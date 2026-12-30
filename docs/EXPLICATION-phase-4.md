# Comprendre la phase 4 : cartes prépayées et virtuelles

À lire par les six membres : à l'oral, l'étudiant interrogé est tiré au hasard. Ce fichier est le même dans les trois dépôts.

## Trois cartes, trois idées

| Carte | Image | D'où vient l'argent ? | Début du numéro |
|---|---|---|---|
| Classique | La carte bancaire habituelle | Du compte bancaire | 999901 |
| **Prépayée** | Une carte cadeau rechargeable | De la carte elle-même | 999902 |
| **Virtuelle** | Un ticket jetable pour un achat en ligne | Du compte bancaire, avec un maximum | 999903 |

A et B n'ont **rien** changé : pour eux, une carte est une carte. Tout se passe chez C.

## La carte prépayée

L'agent la vend, le client la recharge depuis son compte, ou en espèces à l'agence.

| Niveau | Condition | Maximum sur la carte |
|---|---|---|
| Anonyme | Pièce d'identité non vérifiée | 2 000 DH |
| Vérifiée | Pièce vérifiée par l'agent | 20 000 DH |

Dans le code, une carte prépayée possède **son propre petit compte**. La décision de paiement, la réservation, la capture et le remboursement sont donc exactement les mêmes que pour un compte bancaire. Nous n'avons presque rien réécrit.

**Clôture :** le client ferme la carte et l'argent restant revient sur son compte bancaire. Si un commerçant rembourse plus tard un achat fait avec cette carte, l'argent va aussi sur ce compte : il n'est jamais perdu.

## La carte virtuelle

Le client la crée en quelques secondes, avec ses propres règles :

| Règle | Exemple | Si elle est dépassée |
|---|---|---|
| Montant maximum, tous paiements compris | 300 DH | `PLAFOND_DEPASSE` |
| Durée, de 1 à 24 heures | 2 heures | `CARTE_EXPIREE` |
| Un seul paiement (au choix) | Oui | `CARTE_EXPIREE` au deuxième |
| Un seul commerçant (au choix) | Le premier payé | `CARTE_BLOQUEE` ailleurs |

**Pourquoi c'est plus sûr ?** Si un site se fait voler ses données, le voleur a un numéro déjà mort.

## Les cas difficiles du cahier

| Question | Notre réponse |
|---|---|
| La carte virtuelle expire **pendant** le paiement | Seule compte l'heure où la banque **reçoit** la demande. Un paiement déjà accordé sera encaissé |
| Remboursement sur une carte virtuelle expirée | Accepté, l'argent va sur le compte du client |
| Recharge et paiement au même instant | Même **verrou** : l'un attend l'autre, le solde reste juste |
| Remboursement sur une carte prépayée clôturée | L'argent va sur le compte choisi à la clôture |

Image du verrou : une seule clé pour les toilettes du train. Le deuxième attend que le premier sorte.

## Démonstration en 3 minutes

1. Compte AGENT : chercher le client, **vendre une carte prépayée**, la recharger en espèces.
2. Compte CLIENT : recharger depuis le compte, puis créer une carte virtuelle « un seul paiement ».
3. Payer deux fois avec la carte virtuelle au terminal : le premier passe, le deuxième est refusé.

## Ce que nous avons vérifié pour de vrai

| Essai | Résultat |
|---|---|
| 4 paiements et 3 recharges en même temps | Solde juste au centime |
| La même recharge envoyée 6 fois en même temps | Comptée une seule fois |
| Clôture et recharges en même temps | Aucun dirham perdu |
| Carte « un seul paiement », 4 paiements en même temps | 1 accepté, 3 refusés |
| Carte expirée pendant la saisie du code SMS | `CARTE_EXPIREE` |
| Recharger la carte de quelqu'un d'autre | Refusé (404) |

## Où regarder dans le code

| Fichier (équipe C) | Ce qu'il montre |
|---|---|
| `PrepaidStore` | Recharger, vérifier le maximum, clôturer |
| `VirtualCardService` | Créer et supprimer une carte virtuelle |
| `AuthorizationProcessor`, méthode `checkVirtual` | Les règles de la carte virtuelle au moment du paiement |
| `SettlementProcessor`, méthode `creditedAccount` | Où va l'argent d'un remboursement |
| `V4__cartes_prepayees_virtuelles.sql` | Les règles gardées par la base elle-même |

## Ce qu'il faut savoir

- Le cahier impose huit codes de refus. Nous n'en avons pas inventé : une carte virtuelle déjà utilisée répond `CARTE_EXPIREE`.
- « Anonyme » veut dire « identité non vérifiée ». Le client a quand même un accès à l'application, car le code SMS a besoin d'un téléphone.
- Les montants sont des exemples, modifiables dans `application.yml`.

## Cinq questions probables

**1. Quelle différence entre prépayée et virtuelle ?**
La prépayée contient de l'argent. La virtuelle n'en contient pas : elle autorise à prendre un maximum sur le compte, pendant peu de temps.

**2. Pourquoi la recharge et le paiement utilisent-ils le même verrou ?**
Sans lui, les deux liraient « 100 DH » en même temps, et chacun écrirait son résultat. L'un des deux effacerait l'autre, et de l'argent disparaîtrait.

**3. Pourquoi refuser la clôture quand un paiement est en cours ?**
L'argent est promis à un commerçant. Si on vidait la carte, il ne serait jamais payé.

**4. Pourquoi une seule carte anonyme par client ?**
Sinon, dix cartes anonymes feraient 20 000 DH sans contrôle d'identité. Le maximum ne servirait à rien.

**5. Un paiement avec une carte à usage unique est annulé. Peut-on resservir la carte ?**
Oui. L'achat n'a pas eu lieu, donc il ne compte pas.
