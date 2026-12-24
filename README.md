# CARTATI · Service B

Socle Sprint 0 du switch interbancaire. Le point d'entrée de démonstration associe
un préfixe de carte (BIN) fictif à un émetteur. Il sera utilisé pour préparer le
routage entre l'acquéreur (A) et l'émetteur (C). Le contrat de paiement et le routage
des demandes d'autorisation restent à intégrer.

## Lancer en local

Prérequis : Java 21 et Maven.

```sh
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8090
```

```sh
curl -i http://localhost:8090/internal/issuer-routes/999999
```

La réponse de démonstration est `{"issuer":"cartati-emetteur-demo"}`. Un BIN
inconnu donne HTTP 404 et un format invalide donne HTTP 400. Utiliser le préfixe
fictif fourni pour les essais.

## Vérifier

```sh
mvn --batch-mode verify
```

GitHub Actions exécute la même commande avec Java 21 sur les pushes et les pull
requests. Les tests démarrent le service sur un port local disponible et couvrent
les trois réponses du point d'entrée.
