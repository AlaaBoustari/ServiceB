# Déploiement du switch au Sprint 1

Le démarrage local du switch et de son service de tokenisation est décrit dans
le [README de ServiceB](../README.md#démarrer). Le switch écoute sur le port
`8090`. Sur une instance locale démarrée, `curl --fail http://localhost:8090/actuator/health`
interroge Spring Actuator.

Le dépôt d’intégration orchestre le parcours acquéreur → switch → émetteur.
Son workflow publie l’image `ghcr.io/alaaboustari/cartatigigarepo/switch:<SHA>`,
puis lance le déploiement AWS de la même révision sur l’environnement commun.
Voir le [guide d’intégration](https://github.com/AlaaBoustari/CartatiGigaRepo/blob/930f271fe9b921dc6c9b61f3109eb0a866ef6ae9/HOW_TO_RUN.MD)
et le [workflow d’intégration](https://github.com/AlaaBoustari/CartatiGigaRepo/blob/930f271fe9b921dc6c9b61f3109eb0a866ef6ae9/.github/workflows/integration.yml).

## Publication de l’image ServiceB

Sur un push de branche, le workflow de ServiceB vérifie les contrats et les
tests, puis publie `ghcr.io/alaaboustari/serviceb/switch:<SHA>`. La sortie du
job `publish-switch` indique le digest confirmé par le registre.

## Preuves pour CFL-45

Le [run de référence](https://github.com/AlaaBoustari/CartatiGigaRepo/actions/runs/51604568865)
a passé les scénarios d’acceptation. GHCR a accepté `discovery` et `user`, puis
a refusé `issuer` avec `error from registry: denied`. La publication s’est
arrêtée avant `switch` et le job de déploiement a été ignoré.

À joindre à [CFL-45](https://uca-team-pw5xzasm.atlassian.net/browse/CFL-45)
après un déploiement réussi de la même révision sur l’environnement commun.

- Lien GHCR de l’image du switch et tag SHA effectivement déployé.
- Lien vers le run GitHub Actions avec le job `deploy` réussi.
- Résultat HTTP 200 et statut `UP` de `/actuator/health` sur l’instance du switch déployée.

Le jalon [CFL-33](https://uca-team-pw5xzasm.atlassian.net/browse/CFL-33) exige
ensuite une autorisation acceptée et un refus avec OTP sur l’environnement partagé,
avec les identifiants de transaction correspondants dans A, B et C.
