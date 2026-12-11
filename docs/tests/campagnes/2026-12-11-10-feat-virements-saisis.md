# Campagne du 2026-12-11 (10) : `feat/virements-saisis`

Légende et autres campagnes : [cahier de test](../cahier-de-test.md).

Changements testés : lot A des [virements entre ses propres comptes](../../explanation/virements-entre-comptes.md). Back : migration `V6__virements` (table `virement`, `operation.virement_id`, `operation.categorie_id` facultatif avec `ck_operation_categorie_ou_virement`, `compte.epargne`) ; routes `/virements` (créer, lire, modifier montant et comptes, supprimer, dissocier) ; `PUT` et `DELETE /operations/{id}` sur un côté de virement ; filtre `virements` de `GET /operations` ; `epargne` dans les comptes ; tableau de bord sans les virements dans les revenus et dépenses, avec `virements` (un compte) et `misDeCote` (tous les comptes) ; rapprochement de l'import qui ignore les côtés de virement. Front : choix « Virement » dans la saisie rapide, pastille « Virement », filtre et actions dans Opérations (modifier, supprimer des deux comptes, dissocier), ligne « Virements » et indicateur « Mis de côté » du tableau de bord, case « Compte d'épargne » dans Réglages. Risque d'effet de bord : saisie et modification d'une dépense ou d'un revenu, soldes des comptes, totaux du tableau de bord, compte proposé par défaut à la saisie, rapprochement à l'import.

Environnement : Java 21.0.13, PostgreSQL 16.15, base de développement (migrations V1 à V6), Node 22.23 (le projet demande Node 26 : seule version disponible sur le poste de test), pnpm 11.23. Back lancé par `./mvnw spring-boot:run`, front par `vite --port 5555`, pilotés par Playwright (Chromium sans interface, 1280 × 900). Un utilisateur de test créé en base avec un « Compte courant » (1 000 € au 25/11), la période « Décembre 2026 » (25/11 au 24/12), un salaire de 2 000 € le 28/11 et des courses de 100 € le 05/12.

## Contrôles automatiques

| Contrôle | Résultat |
|---|---|
| `./mvnw test` (back) | ✅ 174 tests, 0 échec (156 avant : 17 de `VirementControllerTests`, qui couvrent les 9 critères du lot A, et 1 de rapprochement à l'import) |
| `pnpm test` | ✅ 152 tests (144 avant : 7 de `utils/virements.ts`, 1 de `useReferentiels`) |
| `pnpm lint`, `pnpm build` | ✅ |
| `docs/reference/api/openapi.json` | ✅ régénéré : routes `/virements`, `DtoVirement`, `DtoVirementSaisie`, `DtoVirementModification`, `DtoDissociationSaisie`, `DtoOperationsDissociees`, `DtoCompteLie`, `virementId`, `compteLie`, `epargne`, `virements`, `misDeCote` ; les `operationId` de springdoc sont renumérotés par l'ajout du contrôleur |
| markdownlint, lychee hors ligne | ✅ 0 erreur |

## Cas fonctionnels

| # | Écran / route | Étapes | Attendu | Obtenu | Résultat |
|---|---|---|---|---|---|
| 1 | Saisie rapide | Avec un seul compte, appuyer sur N puis cliquer sur « Virement » | Choix grisé, explication | Grisé, info-bulle « Ajoutez un second compte dans Réglages » ; au clic : « Un virement demande deux comptes : ajoutez un second compte dans Réglages. » | ✅ |
| 2 | `/reglages` | Ajouter « Livret A » et « PEA » cochés « Compte d'épargne », « Compte joint » sans ; modifier le Livret A sans toucher à la case | Badge « Épargne » sur les deux comptes d'épargne ; case gardée | Conforme | ✅ |
| 3 | Saisie rapide | Choisir « Virement » | De : compte proposé par défaut ; Vers : un compte d'épargne ; compte de départ grisé dans « Vers » | « Compte courant » vers « Livret A », « Compte courant » grisé dans « Vers » | ✅ |
| 4 | `/` tous les comptes | Virement de 500 € du compte courant vers le Livret A (critères 1 et 2) | Revenus 2 000 €, dépenses 100 €, solde 1 900 € inchangés ; « Mis de côté 500 € » | Conforme | ✅ |
| 5 | `/` tous les comptes | 100 € vers le PEA, 200 € du Livret A vers le compte courant, puis 50 € du Livret A vers le PEA (critère 8) | « Mis de côté 400 € », inchangé par le virement entre deux comptes d'épargne | 400 € puis 400 € | ✅ |
| 6 | `/` tous les comptes | Dernières opérations | Les deux côtés de chaque virement, pastille à flèches, « Vers … » et « Depuis … » | Conforme, avec le compte et la note en méta | ✅ |
| 7 | `/?compte=` | Compte courant, puis Livret A (critère 3) | Revenus et dépenses inchangés ; ligne « Virements » ; solde en fin de période avec les virements | Courant : « Virements −400,00 € vers vos autres comptes », compte en fin de période 2 500 € (1 000 + 2 000 − 100 − 400) ; Livret A : « +250,00 € depuis vos autres comptes », 250 € | ✅ |
| 8 | `/operations` | Résumé, puis filtre « Virements », puis compte « Livret A » | Côtés hors revenus et dépenses ; filtre dans l'URL ; filtre de libellé retiré | « 10 opérations · 2 000 € de revenus · 100 € de dépenses · 8 côtés de virement » ; `?categorie=virements` ; « 8 opérations · 8 côtés de virement » ; 3 côtés du Livret A | ✅ |
| 9 | `/operations` | Modifier « Vers Livret A » : montant 450 € (critère 4) | Fenêtre « Modifier le virement », sans choix de nature ; les deux côtés à 450 € | Conforme, avec l'aide « Le montant et les comptes changent les deux côtés… » | ✅ |
| 10 | `/operations` | Modifier l'entrée : compte d'arrivée « Compte joint » | L'entrée passe sur le compte joint, la sortie devient « Vers Compte joint » | Conforme | ✅ |
| 11 | `/operations` | « Dissocier » le virement de 100 € vers le PEA, en « Autres dépenses » et « Autres revenus » (critère 6) | Une dépense et un revenu ordinaires, comptés dans les totaux | « Autres dépenses −100 € » sur le compte courant, « Autres revenus +100 € » sur le PEA ; revenus 2 100 €, dépenses 200 € | ✅ |
| 12 | `/operations` | Supprimer « Depuis Livret A » de 50 € (critère 5) | Confirmation « des deux comptes », les deux côtés disparaissent | « Ce virement sera supprimé des deux comptes. » ; 4 côtés de virement restants après rechargement | ✅ |
| 13 | `/` tous les comptes | Plus de virements depuis l'épargne que vers elle | « Repris sur l'épargne » | « Repris sur l'épargne 200,00 € » (200 € repris, 450 € versés sur le compte joint, qui n'est pas d'épargne) | ✅ |
| 14 | Saisie rapide | Non-régression : saisir une dépense de 12,50 € en « Courses », la modifier à 13 € | Fenêtre « Modifier l'opération » avec sa catégorie ; « Répéter chaque mois » proposé, absent sur un virement | Conforme | ✅ |
| 15 | `/import`, `/reglages` | Non-régression : ouvrir l'import ; relire les soldes | Écran d'import inchangé ; soldes avec les virements | Compte courant 2 550 €, Compte joint 450 €, Livret A −200 €, PEA 87 € : conformes aux opérations restantes | ✅ |

Les critères 7 (virement refusé vers le même compte, un compte archivé, un montant nul, ou un compte d'un autre utilisateur) et 9 (pas de « Mis de côté » sans compte d'épargne) sont couverts par `VirementControllerTests`. Aucune erreur dans la console du navigateur pendant la campagne.

## Bilan

Aucune régression constatée. Après la campagne, à la demande de Romain, le choix « Dépense ou revenu / Virement » a été refait en choix segmenté selon la [charte](../../reference/visuel/charte-graphique.md#713-choix-segmenté) (option choisie pleine Sapin, libellé « Type ») ; rendu revérifié dans les deux états. Un ajustement pendant la campagne : le résumé de l'écran Opérations n'affiche plus « 0,00 € de revenus · 0,00 € de dépenses » quand la liste ne contient que des virements. Remarque : au cas 14, le compte proposé était le PEA, parce que le revenu obtenu par la dissociation du cas 11 est la dernière opération saisie ; c'est la règle actuelle du compte proposé par défaut. Données de test laissées dans la base de développement du poste de test, qui n'est pas celle de Romain.
