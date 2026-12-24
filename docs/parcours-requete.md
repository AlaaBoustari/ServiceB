# CFL-14 · Parcours d’une requête dans Bankati

Le client appelle la gateway Spring Cloud sur le port 8080. Pour les routes
`/api/auth/**` et `/api/users/**`, la gateway consulte Eureka pour trouver
`user-service` et lui transmet la requête. Le contrôleur du service reçoit
l’appel, puis la logique métier utilise le dépôt JPA pour lire ou modifier les
utilisateurs dans PostgreSQL. La réponse revient au client via la gateway.

## Identification via X-User-Id

Le login vérifie le mot de passe avec BCrypt. Sur les routes utilisateurs, le
socle lit l’en-tête `X-User-Id` et charge le compte correspondant pour déterminer
ses rôles. Cet identifiant est fourni par l’appelant et n’est pas lié à une
session authentifiée. Le service ne peut donc pas s’en servir comme preuve de
l’identité de l’appelant. La suite du projet prévoit une identité issue d’un
JWT vérifié côté serveur.

## Vérification du parcours

Le socle original a été lancé avec PostgreSQL 16, Eureka, la gateway et le
service utilisateurs. Un appel à `POST /api/auth/login` via la gateway a renvoyé
HTTP 200. Ce résultat vérifie le parcours de connexion. L’analyse de
`X-User-Id` ci-dessus repose sur la lecture du code du socle.
