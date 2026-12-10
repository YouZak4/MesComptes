# Campagne du 2026-12-10 (8) : `feat/import-ofx`

Légende et autres campagnes : [cahier de test](../cahier-de-test.md).

Changements testés : lot 1 de l'[import des relevés OFX](../../explanation/import-releves-bancaires.md). Migration `V4` (numéro bancaire du compte, identifiant et libellé bancaires de l'opération) ; lecteur `LecteurOfx` ; routes `POST /imports/analyse` et `POST /imports` ; numéro bancaire dans `/comptes` ; libellé bancaire dans `/operations` et son filtre `q` ; fichiers reçus limités à 1 Mo et gardés en mémoire (`MultipartConfig`). Risque d'effet de bord : saisie et modification des opérations, modification des comptes, soldes, tableau de bord, création des périodes.

Environnement : Java 21.0.13, PostgreSQL 16, base neuve (migrations V1 à V4). Back lancé sur la branche (`java -cp`, avec `spring-boot-devtools` sur le chemin de classes, comme en développement). Appels faits avec `curl` et un jeton obtenu par `POST /auth/login`. Deux utilisateurs de test créés en base, avec deux comptes « Compte courant » et « Livret » pour le premier. Relevés : les fichiers fabriqués de `back/src/test/resources/ofx/` (données inventées).

Partie front : ⏳ à faire avec l'écran d'import.

## Contrôles automatiques

| Contrôle | Résultat |
|---|---|
| `./mvnw test` (back) | ✅ 143 tests, 0 échec (101 avant la branche : 12 tests du lecteur, 30 tests d'API ajoutés) |
| `pnpm test` | ⏳ partie front |
| `pnpm lint`, `pnpm build` | ⏳ partie front |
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

## Bilan

Aucune régression constatée sur la saisie, les comptes, les soldes et le tableau de bord.

Deux défauts trouvés pendant la campagne et corrigés sur la branche :

- Le message d'erreur d'une ligne reprenait son libellé bancaire. Avec `spring-boot-devtools`, Spring écrit chaque exception gérée dans le journal (« Resolved […] ») : le libellé s'y retrouvait. Le message nomme maintenant la ligne par sa date et son montant.
- Tomcat écrit par défaut chaque fichier reçu dans un dossier temporaire. `MultipartConfig` fixe le seuil d'écriture au-dessus de la taille maximale : le relevé reste en mémoire.

Données de test : base de la campagne locale au poste de test, non conservée.
