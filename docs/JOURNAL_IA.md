# Journal d'usage de l'IA

Livrable demandé par le cahier des charges. **Chaque membre complète ce fichier avec ses propres entrées**, surtout la colonne « Corrigé et pourquoi ».

| Date | Qui | Demandé à l'IA | Gardé | Corrigé et pourquoi |
|---|---|---|---|---|
| 2026-12-22 | Claude (phase 0) | Analyse du socle, contrats OpenAPI, règles communes, hypothèses, infrastructure locale | À compléter après relecture | À compléter après relecture |
| 2026-12-22 | Claude (phase 1) | Routage par BIN, journal, règles anti-fraude, appel de la banque | À compléter après relecture | Anti-fraude avancée à l'étape du code SMS, sinon un code partait pour rien. À compléter par l'équipe |
| 2026-12-23 | Claude (phase 2) | Reversal en base, renvois, disjoncteur, mode panne et sa page | À compléter après relecture | Premier essai : la route d'annulation de B manquait, trouvée par les tests. À compléter par l'équipe |
| 2026-12-23 | Claude (phase 3) | Relais des captures et remboursements, clôture, fichier de compensation, annonce RabbitMQ | À compléter après relecture | Annonce écrite en base avec le fichier, sinon un arrêt de RabbitMQ la perdait. À compléter par l'équipe |
| 2026-12-23 | Claude (phase 5) | Service de jetons, cryptogrammes, anti-rejeu, paiement par jeton | À compléter après relecture | Un faux cryptogramme ne consomme pas le compteur, sinon un inconnu bloquerait les paiements d'un client. À compléter par l'équipe |
