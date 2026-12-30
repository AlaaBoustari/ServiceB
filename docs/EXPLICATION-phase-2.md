# Comprendre la phase 2 : quand quelque chose tombe en panne

À lire par les six membres : à l'oral, l'étudiant interrogé est tiré au hasard. Ce fichier est le même dans les trois dépôts.

## Le problème

B demande à la banque C : « réserve 100 DH ». Puis plus rien. Deux histoires sont possibles :

| Ce qui s'est passé | Argent réservé ? |
|---|---|
| La demande s'est perdue | Non |
| C a réservé, mais sa **réponse** s'est perdue | Oui |

B ne peut pas savoir laquelle est vraie. S'il dit « accepté », il ment peut-être. S'il dit « refusé », le client paie une deuxième fois et 100 DH restent bloqués.

**La solution : annuler dans tous les cas.** C'est le **reversal**. B dit à C : « cette transaction n'existe plus. Si tu as réservé, rends l'argent. »

## Ce qui se passe, seconde par seconde

| Temps | Événement |
|---|---|
| 0 s | A demande, B transmet à C |
| 5 s | C n'a pas répondu. B écrit **en base** « annulation à envoyer » et répond à A : « je ne sais pas encore » |
| 5 à 6 s | B envoie l'annulation à C |
| 6 s | C confirme. La transaction est `ANNULEE` chez B et C |
| avant 11 s | A, qui interroge B toutes les 5 s, passe aussi à `ANNULEE`. L'écran change tout seul |

Si C ne répond pas non plus à l'annulation, B recommence après 1, 2, 4, 8 secondes, puis toutes les 60 secondes, **jusqu'à confirmation**.

## L'annulation peut arriver avant la demande

La demande peut être très lente et arriver chez C **après** son annulation. C note donc : « numéro 123 annulé », même sans connaître ce numéro. Quand la demande 123 arrive, C répond « déjà annulé » et ne réserve rien.

Image : vous annulez une pizza avant que la commande arrive en cuisine. Le cuisinier garde un papier « commande 123 : ne pas faire ».

## Si le switch lui-même s'arrête

| Moment de l'arrêt | Au redémarrage |
|---|---|
| Une annulation attendait | Elle est en base : B la renvoie |
| B attendait la réponse de C | B retrouve la demande restée sans réponse et l'annule |
| B n'avait pas encore appelé C | B annule tout seul. La banque ne sait rien, il n'y a rien à rendre |

## Le disjoncteur (circuit breaker)

Comme le disjoncteur électrique d'une maison. Si la banque échoue à la moitié des 10 derniers appels, B **arrête de l'appeler pendant 30 secondes**.

| État | Ce que fait B |
|---|---|
| Fermé | Tout passe, c'est normal |
| Ouvert | Refus immédiat `BANQUE_INDISPONIBLE`, C n'est pas appelée |
| En essai | 3 paiements passent. S'ils réussissent, retour à la normale |

Le client a une réponse en moins d'une seconde au lieu d'attendre 5 secondes pour rien, et la banque peut se relever. **Les annulations passent toujours** : elles rendent de l'argent.

## Le mode panne

Page http://localhost:8088/enseignant/index.html, avec le compte ENSEIGNANT.

| Bouton | Résultat à montrer |
|---|---|
| Banque lente | « En attente » pendant 5 s, puis « Annulé ». Le journal montre la demande tardive |
| Banque indisponible | Refus immédiat, rien n'est réservé |
| Réponse perdue | « En attente », puis « Annulé ». La somme réservée est rendue |
| Message dupliqué | Accepté, une seule réservation |

La panne est simulée tout au bord du programme, en lançant les mêmes erreurs qu'un vrai réseau. Le reste du code ne sait pas que c'est un test.

## Ce que nous avons vérifié pour de vrai

| Essai | Résultat |
|---|---|
| Les 4 pannes au terminal, et la réponse perdue en ligne | Même statut chez A, B et C, réservation juste |
| B arrêté de force pendant une autorisation, puis relancé | 20 DH réservés sans que personne ne le sache, puis rendus |
| Base de la banque gelée | « En attente » en 5,2 s, puis annulé après le dégel |
| 20 demandes et leurs 20 annulations en même temps | 20 annulées, 0 DH réservé |
| Banque en échec répété | Disjoncteur ouvert, refermé après 30 s et 3 essais réussis |

## Où regarder dans le code

| Équipe | Fichier | Ce qu'il montre |
|---|---|---|
| B | `ReversalStore` | L'annulation enregistrée en base |
| B | `ReversalService` | Les envois et les renvois |
| B | `IssuerClient` | Le délai, le disjoncteur, et les trois réponses possibles |
| B | `FailureInjector` | Les quatre pannes |
| C | `CancellationProcessor` | Rendre l'argent, ou mémoriser une annulation arrivée en avance |
| A | `PendingPayments` | Faire sortir un paiement de `EN_ATTENTE` |

## Aussi ajouté

- Le client bloque sa carte, fait opposition et change ses plafonds.
- L'agent a son écran : créer un client, ouvrir un compte, émettre une carte.
- Un client qui abandonne à l'étape du code SMS voit son paiement annulé après 10 minutes.

## Ce qu'il faut savoir

- Une ligne `ERROR ... duplicate key` dans les logs est normale avec un message dupliqué. C'est la base qui refuse le doublon, et le programme renvoie alors la première réponse.
- Le disjoncteur et le mode panne sont en mémoire : avec deux switchs en parallèle, chacun aurait les siens.
- La capture n'existe pas encore : l'argent est réservé, pas débité. Ce sera la phase 3.

## Cinq questions probables

**1. Pourquoi ne pas renvoyer la demande d'autorisation au lieu de l'annuler ?**
Le client attend devant le terminal, et la banque est peut-être en panne pour longtemps. Annuler donne un résultat sûr : au pire, le client recommence.

**2. Et si l'annulation est envoyée deux fois ?**
Aucun problème. C voit que la transaction est déjà annulée et renvoie la même réponse. L'argent n'est rendu qu'une fois : c'est l'**idempotence**.

**3. Pourquoi écrire l'annulation en base et pas seulement en mémoire ?**
Si B s'arrête, la mémoire est perdue et l'argent du client resterait bloqué. La base, elle, survit au redémarrage.

**4. Quelle différence entre « banque indisponible » et « banque lente » ?**
Indisponible : la connexion est impossible, donc rien n'est parti, on refuse. Lente : la demande est partie, il y a un doute, on annule.

**5. Pourquoi le disjoncteur ne bloque-t-il pas les annulations ?**
Un paiement refusé peut être refait. Une annulation oubliée laisse l'argent du client bloqué.
