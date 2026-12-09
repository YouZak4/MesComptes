# Campagne du 2026-12-09 (7) : `chore/rangement`

Légende et autres campagnes : [cahier de test](../cahier-de-test.md).

Changements testés : un seul `.gitattributes` à la racine (LF partout, CRLF pour `*.cmd` et `*.bat`) à la place de ceux de `back/` et `front/` ; `back/mvnw` exécutable ; couleurs écrites en dur remplacées par les variables de la charte (`--sur-sombre`, `--sur-sombre-doux`, `--encre-pale`, `--encre-estompee`, `--halo-focus`, `--blanc`, couple `NEUTRE`). Risque d'effet de bord : barre de menu, carte « Solde de la période », champs (texte indicatif et focus), calendrier, libellés de la catégorie, regroupement « Autres » du tableau de bord.

Environnement : Java 21.0.13, Node 26.14, pnpm 11.23, PostgreSQL 16. Back lancé sur `fix/base-neuve` (aucun fichier du back modifié ici hors fins de ligne), front de `develop` puis de la branche sur `http://localhost:5555`, Chromium sans interface (Playwright), fenêtre 1280 × 900.

## Contrôles automatiques

| Contrôle | Résultat |
|---|---|
| `./mvnw test` (back) | ⚠️ base neuve : 100 tests, 2 échecs, 1 ignoré. Ce sont les deux échecs déjà présents sur `develop`, corrigés par `fix/base-neuve` (campagne 6) ; aucun nouvel échec. `./mvnw` se lance directement, sans `sh` |
| `pnpm test` | ✅ 121 tests |
| `pnpm lint`, `pnpm build` | ✅ (Prettier attend du LF) |
| `docs/reference/api/openapi.json` | ✅ inchangé (API non modifiée) |
| Fins de ligne | ✅ `git ls-files --eol` : tout en LF dans le dépôt et la copie de travail, sauf `back/mvnw.cmd` en CRLF |

## Cas fonctionnels

Chaque écran est capturé sur `develop` puis sur la branche, et les deux captures sont comparées pixel par pixel. Les couleurs calculées par le navigateur sont relevées sur la branche.

| # | Écran / route | Étapes | Attendu | Obtenu | Résultat |
|---|---|---|---|---|---|
| 1 | `/login` | Ouvrir la page | Capture identique à `develop` | Aucun pixel différent | ✅ |
| 2 | `/login` | Lire la couleur du texte indicatif, donner le focus au mot de passe | `#7B8B82` ; halo `0 0 0 3px #1B5C4226`, bordure Sapin | `rgb(123, 139, 130)` ; `rgba(27, 92, 66, 0.15) 0 0 0 3px`, `rgb(27, 92, 66)` | ✅ |
| 3 | `/bienvenue` | Première connexion | Capture identique à `develop` | Aucun pixel différent | ✅ |
| 4 | `/` | Tableau de bord de « Décembre 2026 » | Capture identique ; barre `#E3F0E9` sur Sapin, marque blanche, carte Forêt en blanc avec libellé `#B9D6C6` | Aucun pixel différent ; couleurs conformes | ✅ |
| 5 | Saisie rapide | Touche N | Capture identique à `develop` (champ date, focus du montant) | Aucun pixel différent | ✅ |

## Bilan

Aucune régression constatée : les écrans sont identiques au pixel près. Le regroupement « Autres » et le calendrier hors période n'ont pas pu être affichés avec les données de test (moins de 7 catégories de dépenses, calendrier non ouvert) ; leur couleur vient des mêmes valeurs, désormais dans `NEUTRE` et `--encre-estompee`.
