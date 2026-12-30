# Tickets de l'équipe B

B1 et B2 désignent les deux membres. Dans Jira : composant `Equipe-B`, clé du ticket dans chaque branche, commit et Pull Request.

**Phases 1 à 5 : code écrit et vérifié en local.** Reste à faire par l'équipe : le relire, le comprendre et le pousser.

| Phase | Membre | Ticket | Bloqué par |
|---|---|---|---|
| 1 | B1 | Créer switch-service, journal des transactions, vérification du JWT | JWT (C) |
| 1 | B1 | Routage par BIN vers la banque émettrice | Autorisation (C) |
| 1 | B2 | Règles anti-fraude : fréquence, montant, pays | - |
| 2 | B1 | Timeout, reversal enregistré en base et renvois | Annulation (C) |
| 2 | B1 | Circuit breaker, et reprise des demandes interrompues par un arrêt | - |
| 2 | B2 | Mode panne et journal réservés au rôle ENSEIGNANT, avec leur page | Rôles (C) |
| 3 | B1 | Relais des captures et remboursements avec journée de compensation | Captures (C) |
| 3 | B2 | Clôture, fichier de compensation et annonce RabbitMQ (outbox) | - |
| 3 | B2 | Partie « Compensation » de la page de l'enseignant | - |
| 5 | B2 | tokenization-service : jetons, cryptogrammes, anti-rejeu | - |
| 5 | B1 | Paiement par jeton dans le switch : vérifier avant d'appeler la banque | tokenization-service (B2) |

## À faire, pas commencé

| Qui | Ticket | Pourquoi |
|---|---|---|
| Référents DevOps des 3 équipes | Traçage distribué avec Zipkin : retrouver un paiement chez A, B et C grâce à son identifiant | Demandé à la soutenance |
| Référents DevOps des 3 équipes | Mesures avec Prometheus et tableaux Grafana | Demandé par le cahier |

B1 relit les Pull Requests de B2, et inversement. **Chacun doit pouvoir expliquer le code de l'autre** : l'étudiant interrogé est tiré au hasard.
