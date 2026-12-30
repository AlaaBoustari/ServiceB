# Comprendre le socle (Sprint 0)

À lire par les six membres : l'oral du Sprint 0 porte sur ce contenu.

## Les trois programmes

| Programme | Rôle | Image simple |
|---|---|---|
| `discovery-service` | Annuaire Eureka : chaque service y inscrit son adresse | L'annuaire téléphonique |
| `gateway-service` | Entrée unique, envoie chaque requête au bon service | Le standard |
| `user-service` | Clients, agents, administrateurs, mots de passe | Le bureau qui travaille |

## Le parcours d'une requête

Exemple : un agent crée un client avec `POST /api/users`.

1. **Gateway** : `CorrelationIdFilter` ajoute un identifiant de corrélation, puis la route `/api/users/**` désigne `lb://user-service`.
2. **Eureka** : la gateway connaît grâce à lui l'adresse réelle de `user-service`.
3. **Filtre du service** : l'identifiant est placé dans le contexte de log. Il apparaît alors sur chaque ligne.
4. **`UserController`** : Spring transforme le JSON en `CreateUserRequest`. `@Valid` vérifie le format.
5. **`CurrentUserProvider`** : cherche l'appelant avec `X-User-Id`, vérifie qu'il n'est pas bloqué. `requireAnyRole` contrôle ensuite son rôle.
6. **`UserService`** : applique les règles, dans une transaction (`@Transactional`).
7. **`UserRepository`** : Spring Data JPA écrit dans PostgreSQL.
8. **Retour** : `UserMapper` produit un DTO, sans mot de passe ni CIN. En cas d'erreur, `GlobalExceptionHandler` renvoie un format standard avec un `code`.

## Pourquoi X-User-Id n'est pas sûr

L'appelant écrit lui-même qui il est, sans rien prouver. C'est comme dire « je suis le directeur » à l'accueil et être cru sur parole.

**Vérifié sur le service lancé** : avec seulement l'identifiant de l'administrateur, sans mot de passe, `GET /api/users` renvoie 200 et la liste de tous les utilisateurs.

Un **JWT** corrige cela : le serveur signe un jeton après la connexion. Si quelqu'un change un caractère, la signature ne correspond plus.

## Ce qui a été trouvé dans le socle

Résultats obtenus en lançant réellement `user-service`.

| Constat | Résultat observé | Correction prévue |
|---|---|---|
| **Bug volontaire** : un AGENT peut créer un AGENT | 201 au lieu de 403 | Phase 1 |
| Nombre de connexions illimité | 10 échecs, puis connexion acceptée | Phase 1 : blocage après 5 échecs |
| On peut deviner quels numéros existent | Environ 280 ms si le numéro existe, 9 ms sinon | Phase 1 : même calcul dans les deux cas |
| Un utilisateur bloqué peut changer son mot de passe | 204 au lieu de 403 | Phase 1 |

### Le bug volontaire

Fichier `user-service/.../service/UserService.java`, méthode `checkCreationAllowed` :

```java
if (creatorRole == Role.AGENT && requestedRole == Role.ADMIN) {
```

Le commentaire de la classe dit qu'un agent crée **uniquement des CLIENT**. Le code interdit seulement ADMIN, donc AGENT passe. La condition correcte :

```java
if (creatorRole == Role.AGENT && requestedRole != Role.CLIENT) {
```

**À retenir** : on écrit ce qui est autorisé, pas la liste de ce qui est interdit. Sinon, chaque nouveau rôle est autorisé par oubli.

### Le piège du blocage après 5 échecs

`AuthService.login` est en `@Transactional(readOnly = true)` et lance une exception quand le mot de passe est faux. Spring annule alors la transaction. Un simple `user.incrementFailures()` avant l'exception serait donc **perdu**, et le compte ne se bloquerait jamais.

Il faut une transaction en écriture qui n'est pas annulée par cette exception :

```java
@Transactional(noRollbackFor = InvalidCredentialsException.class)
```

C'est un cas réel de « `@Transactional` sans effet », cité dans les pénalités.

## Cinq questions probables

**1. À quoi sert Eureka ?**
À retrouver l'adresse des services sans l'écrire en dur dans la gateway.

**2. Pourquoi des DTO et pas directement l'entité `User` ?**
Pour ne jamais exposer le hash du mot de passe ou la CIN, et pour changer la base sans casser l'API.

**3. Pourquoi BCrypt ?**
Il est lent exprès et ajoute un sel. Une base volée est donc très longue à attaquer.

**4. À quoi sert `@Version` dans `User` ?**
Si deux personnes modifient le même utilisateur, la seconde écriture est rejetée au lieu d'effacer la première. La même idée protégera le solde.

**5. La gateway vérifie-t-elle l'identité ?**
Non, pas dans cette version. Et même plus tard, chaque service devra vérifier le jeton, car on peut l'appeler directement sur son port.
