# Comprendre la phase 5 : payer avec le téléphone

À lire par les six membres : à l'oral, l'étudiant interrogé est tiré au hasard. Ce fichier est le même dans les trois dépôts.

## L'idée

Le téléphone affiche un QR code, le commerçant le scanne. **Le numéro de carte n'est jamais dans le téléphone, ni dans le QR code, ni chez le commerçant.** À sa place, il y a un **jeton**.

Image : au vestiaire, on vous donne un ticket numéro 42. Le ticket ne dit rien sur votre manteau. Seul le vestiaire sait lequel c'est. Ici, le vestiaire est `tokenization-service`, chez B.

## Ajouter une carte au téléphone

1. Le client clique sur « Ajouter à ce téléphone » (http://localhost:4300/telephone).
2. C envoie le numéro au service de jetons, qui le garde **chiffré**.
3. Le téléphone reçoit deux choses, une seule fois : le **jeton** et une **clé secrète**.
4. Un SMS prévient le client. S'il n'a rien demandé, il bloque sa carte.

## Payer

Le QR code contient quatre informations :

| Information | Rôle |
|---|---|
| Jeton | Dit quelle carte, sans donner le numéro |
| Compteur | 1, 2, 3... Un numéro différent à chaque code |
| Date | Le code est valable 60 secondes |
| **Cryptogramme** | La « signature » des trois autres, faite avec la clé secrète |

Le chemin : terminal → A → B → service de jetons (vérifie et redonne le vrai numéro à B) → C, qui décide comme d'habitude.

## Ce qui arrive à un voleur

| Attaque | Réponse |
|---|---|
| Il photographie le QR code et l'utilise après vous | Compteur déjà utilisé : refus |
| Il change le compteur ou la date | La signature ne correspond plus : refus |
| Il attend plus d'une minute | Code expiré : refus |
| Il invente un jeton | Inconnu : refus |
| Il connaît le vrai numéro et se fait passer pour un téléphone | C voit que la carte n'est dans aucun téléphone : refus |
| Il vole la base du service de jetons | Numéros et clés chiffrés, illisibles sans la clé du serveur |

Le client et le commerçant voient toujours le même message, `SUSPICION_FRAUDE`. La vraie raison reste dans le journal du switch : il ne faut pas aider le voleur. **Ces refus n'arrivent jamais jusqu'à la banque C.**

## Rejeu ou simple répétition ?

| Situation | Réponse |
|---|---|
| Même QR code, **autre** achat | C'est un rejeu : refusé |
| Même QR code, **même** achat renvoyé (réseau coupé, double clic) | Même réponse que la première fois, un seul paiement |

La différence se fait grâce au `transactionId`.

## Bloquer sa carte

La carte sort du téléphone tout de suite chez C. Ensuite, C demande à B d'effacer le numéro et la clé. Si B est arrêté, C redemande jusqu'à ce que ce soit fait. Débloquer la carte ne la remet pas dans le téléphone.

## Démonstration en 3 minutes

1. Compte CLIENT, page « Téléphone » : ajouter la carte, puis **Payer**.
2. Compte COMMERCANT, terminal : montant, **Téléphone**, puis scanner. Sur un seul ordinateur : « Copier le contenu », puis coller.
3. Coller **le même contenu** pour un nouvel achat : « Paiement bloqué par sécurité ».
4. La page de l'enseignant montre `CRYPTOGRAMME_REJOUE`, sans aucun appel à la banque.

## Ce que nous avons vérifié pour de vrai

| Essai | Résultat |
|---|---|
| Image du QR code lue par le terminal | Paiement accepté |
| Le même QR code sur 4 terminaux en même temps | 1 accepté, 3 refusés |
| La même demande envoyée 4 fois en même temps | Un seul paiement |
| Compteur, date ou clé modifiés, jeton inventé, code de 62 secondes | Tous refusés avant la banque |
| Ajouter et bloquer la carte en même temps | Jamais bloquée **et** dans un téléphone |
| Service de jetons arrêté | Refus en moins d'une seconde. La carte normale marche toujours |
| Banque muette pendant un paiement par téléphone | Annulé partout, rien de réservé |

## Où regarder dans le code

| Équipe | Fichier | Ce qu'il montre |
|---|---|---|
| B | `TokenStore` | Les quatre contrôles, dans l'ordre |
| B | `TokenCrypto` | Chiffrement et vérification du cryptogramme |
| B | `V1__jetons.sql` | L'index unique qui bloque le rejeu |
| B | `PaymentRelay`, méthode `payByPhone` | Vérifier avant d'appeler la banque |
| C | `WalletStore`, `WalletService` | Ajouter, retirer, effacer |
| C | `phone-wallet.ts` | Le « téléphone » : clé, compteur, QR code |
| A | `qr-reader.ts` | Lire le QR code : caméra, image ou texte |

## Ce qu'il faut savoir

- Le navigateur joue le rôle du téléphone. La clé y est « non extractible » : le code peut s'en servir, mais pas la lire. Un vrai téléphone utilise une puce sécurisée.
- La lecture par **caméra** est écrite, mais nous ne l'avons pas essayée avec une vraie caméra. La lecture d'une image et le collage sont vérifiés.
- Le cahier parle d'une version mobile (Ionic, Capacitor) : elle n'est pas faite. La page web s'adapte à la taille d'un téléphone.

## Cinq questions probables

**1. Quelle différence entre un jeton et un numéro chiffré ?**
Un numéro chiffré se déchiffre avec la clé. Un jeton est tiré au hasard : aucun calcul ne permet de retrouver la carte. Il faut demander au service, qui choisit à qui il répond.

**2. Comment empêchez-vous le rejeu, même si deux copies arrivent au même instant ?**
Par un index unique en base sur (jeton, compteur). La base n'accepte qu'une seule ligne. La deuxième demande échoue et reçoit « rejoué ».

**3. Un faux cryptogramme utilise-t-il le compteur ?**
Non. Sinon, un inconnu qui connaît le jeton pourrait bloquer les paiements du client en envoyant des faux.

**4. Pourquoi C vérifie-t-il encore, si B a déjà tout contrôlé ?**
Un paiement par téléphone n'a pas de CVV. Sans ce contrôle, une erreur chez B suffirait pour payer avec un simple numéro. Deux serrures valent mieux qu'une.

**5. Que se passe-t-il si je perds mon téléphone ?**
Vous bloquez la carte ou vous l'ajoutez à un nouveau téléphone. Dans les deux cas, l'ancien jeton est effacé et ne sert plus à rien.
