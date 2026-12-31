# Sprint 2 · Résilience du switch

## Délais et résultat d’un appel à l’émetteur

| Réglage | Valeur dans ServiceB |
| --- | --- |
| HTTP vers l’émetteur | 1 s pour la connexion, 5 s pour la lecture |
| Retry du jeton de service | 2 tentatives au total, espacées de 200 ms, uniquement sur erreur de transport |
| Disjoncteur par émetteur | Fenêtre de 10 appels, ouverture à partir de 50 % d’échecs, 30 s ouvert, puis 3 appels d’essai |
| Renvoi d’une annulation persistée | Après 1, 2, 4 et 8 s, ensuite toutes les 60 s jusqu’à confirmation |

Une autorisation dont le résultat est incertain reste `EN_ATTENTE` (HTTP 202).
Le switch enregistre un reversal `TIMEOUT` et renvoie uniquement l’annulation,
avec le `transactionId` et l’horodatage d’origine du reversal.
Une confirmation portant un autre identifiant laisse le reversal en attente.
Les annulations continuent quand le disjoncteur de l’émetteur est ouvert.

Si la connexion à l’émetteur ne s’établit pas ou si le disjoncteur est ouvert,
le switch refuse avec `BANQUE_INDISPONIBLE`. Le retry du jeton de service
se déroule avant l’envoi à l’émetteur.

## Démonstration CFL-64

Sur l’environnement de démonstration, ouvrir `/enseignant/index.html` avec
un compte de rôle `ENSEIGNANT`. Activer une panne, puis lancer une nouvelle
autorisation depuis le terminal avec une carte de démonstration. Noter le
`transactionId` de chaque essai et le rechercher dans les journaux A, B et C.

| Mode | Résultat attendu |
| --- | --- |
| `BANQUE_LENTE` | Après 5 s, A reçoit `EN_ATTENTE`. B envoie le reversal. La demande tardive arrive après 8 s et C doit la reconnaître comme annulée. |
| `BANQUE_INDISPONIBLE` | B répond `REFUSEE` avec `BANQUE_INDISPONIBLE` quand la demande n’a pas été envoyée. Repasser en mode normal pour permettre les annulations déjà en attente. |
| `REPONSE_PERDUE` | C traite l’autorisation, B reçoit un résultat incertain et lance le reversal. Le statut passe ensuite à `ANNULEE` si une réservation avait été faite. |
| `MESSAGE_DUPLIQUE` | B envoie deux fois la même demande. Vérifier dans C la décision commune et l’unique réservation associée à l’identifiant. |

L’API d’administration utilise `GET` et `PUT /api/switch/failure-mode`.
Exemple avec un jeton enseignant et l’URL de la passerelle de démonstration.

```sh
curl --fail-with-body -X PUT "$CARTATI_URL/api/switch/failure-mode" \
  -H "Authorization: Bearer $TEACHER_TOKEN" \
  -H 'Content-Type: application/json' \
  --data '{"mode":"BANQUE_LENTE","minutes":1}'
```

Après chaque scénario, choisir **Tout fonctionne** ou envoyer
`{"mode":"AUCUNE"}`. Pour vérifier l’accès, répéter le `PUT` avec le jeton
d’un autre rôle et constater le HTTP 403.

## Vérifications de la PR de S

```sh
mvn --batch-mode verify
```

`IssuerResilienceTest` vérifie les paramètres réellement chargés, le timeout
HTTP et le disjoncteur. `ReversalServiceTest` couvre la file d’annulation et la
confirmation avec l’identifiant d’origine. `FailureInjectorTest` vérifie les
quatre pannes, et `TeacherControllerAuthorizationTest` vérifie la restriction
par rôle. Ces tests utilisent des émetteurs de test et des dépôts simulés.
La démonstration commune fournit les résultats de bout en bout.
