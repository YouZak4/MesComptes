# Campagne du 2026-12-10 (8) : `feat/import-ofx`

Légende et autres campagnes : [cahier de test](../cahier-de-test.md).

Changements testés : lot 1 de l'[import des relevés OFX](../../explanation/import-releves-bancaires.md). Back : migration `V4` (numéro bancaire du compte, identifiant et libellé bancaires de l'opération) ; lecteur `LecteurOfx` ; routes `POST /imports/analyse` et `POST /imports` ; numéro bancaire dans `/comptes` ; libellé bancaire dans `/operations` et son filtre `q` ; fichiers reçus limités à 1 Mo et gardés en mémoire (`MultipartConfig`). Front : écran « Importer un relevé » (`/import`), bouton d'accès dans Opérations et sur chaque compte de Réglages, numéro bancaire dans le formulaire des comptes, libellé bancaire dans la liste des opérations et dans sa recherche. Risque d'effet de bord : saisie et modification des opérations, modification des comptes, soldes, tableau de bord, création des périodes, en-tête de l'écran Opérations.

Environnement : Java 21.0.13, PostgreSQL 16, base neuve (migrations V1 à V4), Node 22.23 (le projet demande Node 26 : seule version disponible sur le poste de test), pnpm 11.23. Back lancé sur la branche (`java -cp`, avec `spring-boot-devtools` sur le chemin de classes, comme en développement). Appels faits avec `curl` et un jeton obtenu par `POST /auth/login`. Deux utilisateurs de test créés en base, avec deux comptes « Compte courant » et « Livret » pour le premier. Relevés : les fichiers fabriqués de `back/src/test/resources/ofx/` (données inventées). Front lancé par `pnpm vite --port 5555`, piloté par Playwright (Chromium sans interface), fenêtre 1280 × 900 puis 390 × 844.

## Contrôles automatiques

| Contrôle | Résultat |
|---|---|
| `./mvnw test` (back) | ✅ 143 tests, 0 échec (101 avant la branche : 12 tests du lecteur, 30 tests d'API ajoutés) |
| `pnpm test` | ✅ 135 tests (121 avant la branche : 9 tests de `utils/import.ts`, 4 de `LigneImportComponent`, 1 de `useReferentiels`) |
| `pnpm lint`, `pnpm build` | ✅ |
| `docs/reference/api/openapi.json` | ✅ régénéré : `/imports`, `/imports/analyse`, `numeroBancaire`, `libelleBancaire` |
| markdownlint | ✅ 0 erreur sur les fichiers modifiés |

## Cas fonctionnels

Les numéros entre parenthèses renvoient aux [critères de réussite du lot 1](../../explanation/import-releves-bancaires.md#lot-1).

| # | Écran / route | Étapes | Attendu | Obtenu | Résultat |
|---|---|---|---|---|---|
| 1 | `POST /imports/analyse` | Relevé OFX 1 (Windows-1252), sans `compteId`, numéro inconnu | `compteId` nul, 5 lignes « NOUVELLE », la ligne « VIR » décochée | Conforme ; `numeroBancaire` = `ACCTID` du relevé | ✅ |
| 2 | `POST /imports/analyse` | Même relevé en OFX 1 et en OFX 2 (UTF-8) sur le même compte (1) | Lignes identiques, accents compris | JSON des lignes identique ; « CAFÉ », « RÉSIDENCE ÉTÉ », « SOCIÉTÉ » corrects | ✅ |
| 3 | `POST /imports` | Importer les 4 lignes cochées en mémorisant le numéro (2) | 201, 4 créées | `{"creees":4,"dejaPresentes":0,…}` | ✅ |
| 4 | `POST /imports/analyse` | Relevé OFX 2 sans `compteId` (2, 3) | Compte reconnu ; 4 lignes « DEJA_IMPORTEE », la ligne « VIR » « NOUVELLE » | Conforme | ✅ |
| 5 | `POST /imports` | Renvoyer les mêmes 4 lignes (3) | Rien de créé | `creees` 0, `dejaPresentes` 4 | ✅ |
| 6 | `GET /comptes`, `/tableau-de-bord`, `/operations` | Après l'import (5, 9) | Solde 1 000 + 2 100 − 814,53 ; dates = `DTPOSTED` ; libellé bancaire renvoyé | Solde 2 285,47 ; revenus 2 100, dépenses 814,53 ; dates du 02, 03, 05 et 28/09 | ✅ |
| 7 | `GET /operations?q=résidence` | Filtre texte sur le libellé bancaire | 1 opération | 1 opération | ✅ |
| 8 | `POST /imports/analyse` puis `POST /imports` | Deux relevés qui se chevauchent sur le Livret (4) | 3 créées, puis 2 « DEJA_IMPORTEE » et 1 créée | Conforme | ✅ |
| 9 | `POST /imports` | Une ligne de dépense classée en « Salaire » (6) | 422, rien de créé | « Ligne du 07/09/2026 de 12,00 € : la catégorie « Salaire » est réservée aux revenus. » ; aucune opération créée | ✅ |
| 10 | `POST /imports/analyse` | Fichier texte, fichier vide, sans fichier, relevé en dollars, à deux comptes (7) | 422 avec le message prévu | Messages conformes à la référence de l'API | ✅ |
| 11 | `POST /imports/analyse` | Fichiers de 2 Mo et de 1,01 Mo (7) | Refusés avec le message prévu | 413 `FILE_TOO_LARGE`, « Le fichier dépasse 1 Mo. Exportez une période plus courte. » | ✅ |
| 12 | `POST /imports/analyse` | Ligne « PRLV EPARGNE » contenant le numéro d'un autre compte (8) | « Virement ? » | `virement` vrai | ✅ |
| 13 | `POST /imports/analyse` | Relevé XML avec une entité externe `&xxe;` (11) | Entité non interprétée | Libellé « &xxe; » tel quel | ✅ |
| 14 | `/imports/analyse`, `/imports` | `compteId` du compte de l'autre utilisateur (10) | 404 aux deux routes | 404 « Ce compte n'existe pas. » | ✅ |
| 15 | `POST /imports/analyse` | Sans jeton | 401 | 401 `AUTH_REQUIRED` | ✅ |
| 16 | Disque du serveur | Envoyer un relevé de 900 Ko à 100 Ko/s en surveillant le dossier temporaire de Tomcat (12) | Aucun fichier écrit | Aucun fichier pendant l'envoi | ✅ |
| 17 | Journal du serveur | Chercher libellés, identifiants et numéro bancaire après tous les cas (12) | Absents | Absents (voir le bilan) | ✅ |
| 18 | `POST/PUT /operations` | Saisir puis modifier une opération manuelle ; modifier la catégorie et la note d'une opération importée | Comportement inchangé ; le libellé bancaire reste | Conforme | ✅ |
| 19 | `DELETE /operations/{id}` puis analyse | Supprimer une opération importée | Sa ligne redevient « NOUVELLE » | Conforme | ✅ |
| 20 | `PUT /comptes/{id}` | Sans `numeroBancaire` ; puis le numéro d'un autre compte | Numéro gardé ; 409 | Gardé ; 409 « Le compte « Compte courant » a déjà ce numéro bancaire. » | ✅ |
| 21 | `GET /operations` | En tant que l'autre utilisateur | Liste vide | `[]` | ✅ |

### Partie front

| # | Écran / route | Étapes | Attendu | Obtenu | Résultat |
|---|---|---|---|---|---|
| 22 | `/operations` | Bouton « Importer un relevé » | Ouvre `/import` (avec le compte filtré s'il y en a un) | Conforme | ✅ |
| 23 | `/import` | Déposer le relevé OFX 1, numéro inconnu | Encart « Ce relevé n'est rattaché à aucun de vos comptes » ; bouton d'import désactivé | Conforme | ✅ |
| 24 | `/import` | Choisir « Compte courant » | Analyse relancée ; 5 lignes ; ligne « VIR » décochée avec « Virement ? » ; « Reconnaître ce relevé la prochaine fois » coché ; pied « 814,53 € de dépenses · 2 100,00 € de revenus », « Importer 4 opérations » | Conforme | ✅ |
| 25 | `/import` | Catégorie « Courses » sur une ligne, libellé nouveau « Café du matin » sur une autre, filtre « À compléter » | 3 lignes à compléter (loyer, virement, salaire) | 3 lignes | ✅ |
| 26 | `/import` | « Importer 4 opérations » | Récapitulatif « 4 opérations importées sur « Compte courant » », 1 ligne décochée | Conforme | ✅ |
| 27 | `/operations` | « Voir les opérations » | Période de septembre filtrée sur le compte ; libellé « Café du matin » créé ; libellés bancaires sous chaque opération | Conforme | ✅ |
| 28 | `/import` | Déposer le même relevé en OFX 2 | « Compte reconnu par son numéro bancaire » ; 4 « Déjà importée » grisées ; seule la ligne « VIR » reste, décochée : « Aucune opération à importer » | Conforme | ✅ |
| 29 | `/import` | Déposer le relevé à deux comptes | Message du back affiché, on reste sur le dépôt | « Ce fichier contient plusieurs comptes. Exportez un compte à la fois. » | ✅ |
| 30 | `/reglages` | Bouton d'import du Livret, puis un relevé | `?compte=` du Livret, compte présélectionné | Conforme | ✅ |
| 31 | `/import` | Actions groupées : catégorie « Courses » puis libellé existant « Supermarché » (autocomplétion) sur les lignes cochées | « 3 lignes modifiées » deux fois ; chaque ligne en Courses / Supermarché ; import des 3 | Conforme | ✅ |
| 32 | `/import` | Relevé dont le numéro est mémorisé sur un autre compte, ouvert depuis le Livret | Avertissement, pas de case « Reconnaître » | Conforme après correction (voir le bilan) | ✅ |
| 33 | `/reglages` | Modifier le Livret avec le numéro du Compte courant, puis « fr76 1234 » | Erreur affichée dans le formulaire ; puis « N° FR761234 » | « Le compte « Compte courant » a déjà ce numéro bancaire. » ; puis conforme | ✅ |
| 34 | `/import` | Fenêtre de 390 px de large | Lignes, classement et pied lisibles, sur une colonne | Conforme | ✅ |
| 35 | `/import` | Libellé bancaire `<b>VIR</b> DUPONT` (test de composant) | Affiché en texte | Aucune balise interprétée | ✅ |

## Bilan

Aucune régression constatée sur la saisie, les comptes, les soldes et le tableau de bord.

Trois défauts trouvés pendant la campagne et corrigés sur la branche :

- Le message d'erreur d'une ligne reprenait son libellé bancaire. Avec `spring-boot-devtools`, Spring écrit chaque exception gérée dans le journal (« Resolved […] ») : le libellé s'y retrouvait. Le message nomme maintenant la ligne par sa date et son montant.
- Tomcat écrit par défaut chaque fichier reçu dans un dossier temporaire. `MultipartConfig` fixe le seuil d'écriture au-dessus de la taille maximale : le relevé reste en mémoire.
- Un relevé ouvert sur un compte alors que son numéro est mémorisé sur un autre proposait « Reconnaître ce relevé la prochaine fois », et l'import échouait sur un 409. L'écran avertit maintenant et ne propose plus de mémoriser le numéro.

Choix validé avec Romain : le bouton « Nouvelle opération » n'est pas affiché sur l'écran d'import (`meta.sansSaisieRapide` de la route), et le pied de l'écran de vérification (totaux et « Importer ») est collant en bas de la fenêtre. Vérifié : aucun bouton « Nouvelle opération » sur `/import`, toujours présent sur `/operations` ; le pied reste visible en descendant dans la liste.

Données de test : base de la campagne locale au poste de test, non conservée.
