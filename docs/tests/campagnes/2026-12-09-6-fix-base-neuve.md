# Campagne du 2026-12-09 (6) : `fix/base-neuve`

Légende et autres campagnes : [cahier de test](../cahier-de-test.md).

Changements testés : migration `V2__role_utilisateur` (le rôle `ROLE_UTILISATEUR` manquait sur une base neuve, valider une inscription échouait), migration `V3__collation_francaise_des_noms` (collation `fr-x-icu` sur le nom des comptes, catégories et libellés), nouveau workflow `.github/workflows/tests.yml`. Risque d'effet de bord : inscription, listes triées par nom (comptes, catégories, libellés, autocomplétion de la saisie rapide), démarrage du back sur une base existante.

Environnement : Java 21.0.13, Node 26.14, pnpm 11.23, PostgreSQL 16. Back lancé sur la branche (`./mvnw spring-boot:run`) sur une base neuve en collation `C.UTF-8`, mails reçus par un serveur SMTP de test ; front de `develop` (inchangé par la branche) sur `http://localhost:5555`, Chromium sans interface (Playwright).

## Contrôles automatiques

| Contrôle | Résultat |
|---|---|
| `./mvnw test` (back) | ✅ base neuve en `C.UTF-8` : 101 tests, 0 échec, 1 ignoré (export OpenAPI) ; nouveau : inscription validée par son code avec le rôle `ROLE_UTILISATEUR`. Sur `develop`, la même base donnait 2 échecs (rôle absent, tri de l'autocomplétion) |
| `./mvnw test` sur une base existante | ✅ base en collation `fr-FR` déjà migrée en V1 et V2 : V3 jouée au démarrage, 101 tests, 0 échec |
| `pnpm test` | ✅ 121 tests (front inchangé) |
| `pnpm lint`, `pnpm build` | ✅ |
| `docs/reference/api/openapi.json` | ✅ régénéré, inchangé (API non modifiée) |

## Cas fonctionnels

| # | Écran / route | Étapes | Attendu | Obtenu | Résultat |
|---|---|---|---|---|---|
| 1 | API `POST /auth/register` | Inscription de `testeur1` sur la base neuve | 202 avec un jeton, un mail avec le code | Conforme | ✅ |
| 2 | API `POST /auth/register/verify` | Jeton et code du mail | 201, `roles` = `["ROLE_UTILISATEUR"]` (500 sur `develop`) | Conforme | ✅ |
| 3 | API `POST /auth/login` | `testeur1` et son mot de passe | Jeton JWT | Conforme | ✅ |
| 4 | API `GET /libelles?q=pr` | Sans opération | Ordre français : Prêt auto, Prêt moto, Prévoyance, Prime… | Conforme (« Prime » en tête sur `develop`) | ✅ |
| 5 | API `GET /comptes` | Créer « Épargne », « Livret A », « Compte joint » | Compte courant, Compte joint, Épargne, Livret A | Conforme | ✅ |
| 6 | API `GET /categories` | Lire les dépenses fournies | Triées par nom, « Autres dépenses » après « Assurances » | Conforme | ✅ |
| 7 | Saisie rapide | Se connecter, touche N, taper « pr » dans Libellé | Suggestions dans l'ordre du cas 4 | Conforme | ✅ |
| 8 | `/bienvenue` puis `/` | Première connexion, puis période créée | Assistant, puis tableau de bord de « Décembre 2026 » | Conforme | ✅ |

## Bilan

Aucune régression constatée. Les données de test (utilisateur `testeur1`, comptes, période) sont restées dans une base jetable, supprimée après la campagne.
