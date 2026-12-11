---
derniere_relecture: 2026-12-11
---

# Architecture du front

Le front est une application Vue 3 + TypeScript, construite avec Vite et Pinia. Les composants n'appellent jamais l'API eux-mêmes : ils passent par les services, qui passent par une instance axios unique.

```mermaid
flowchart LR
    V[views/ et components/] --> S[services/]
    V --> ST[stores/ Pinia]
    V --> C[composables/]
    C --> S
    ST --> S
    S --> A[api.ts : axios + JWT]
    A --> B[(API du back /api)]
```

## Dossiers de `src/`

| Dossier | Rôle |
|---|---|
| `views/` | Écrans routés, nommés `xxxView.vue` (camelCase) |
| `components/` | Composants nommés `XxxComponent.vue` ; sous-dossiers `reglages/`, `assistant/` |
| `services/` | Appels HTTP : `api.ts` (instance axios, JWT, gestion du 401), `comptesService.ts`, `utilisateurService.ts`, `importService.ts` (analyse et import d'un relevé OFX) |
| `stores/` | Stores Pinia en syntaxe setup (`defineStore("nom", () => { … })`) |
| `composables/` | `useReferentiels` : comptes, catégories et libellés partagés entre les écrans |
| `types/` | Types TypeScript alignés sur les DTO du back (`comptes.ts`, `utilisateur.ts`, `imports.ts`) |
| `utils/` | Formatage (`format.ts`), messages d'erreur (`erreurs.ts`), validation (`validation.ts`), lignes de l'écran d'import (`import.ts`), virements (`virements.ts`)… |
| `styles/` | `theme.css` : variables CSS de la charte « Sapin » |

## Import d'un relevé

L'écran `importView.vue` (route `/import`, `?compte=` pour présélectionner un compte) suit les trois temps de l'[import des relevés](../../explanation/import-releves-bancaires.md) :

1. **Fichier** : le relevé est envoyé à `POST /imports/analyse`. Le fichier reste dans le navigateur : si l'utilisateur change de compte, il est renvoyé pour une nouvelle analyse, qui repère les lignes déjà importées sur ce compte. Le classement déjà choisi pour une ligne est gardé.
2. **Vérification** : une ligne par opération (`LigneImportComponent.vue`), avec sa case, ses badges, sa catégorie et son libellé. Filtre « À compléter » (lignes encore en « Autres dépenses » ou « Autres revenus », sans libellé) et actions groupées sur les lignes cochées affichées. Les règles (totaux, actions groupées, lignes envoyées) sont dans `utils/import.ts`, testées seules.
3. **Récapitulatif** : opérations créées et lignes écartées, avec un lien vers la période des opérations importées.

Sur cet écran, le pied (totaux et bouton « Importer ») est collant, et le bouton « Nouvelle opération » n'est pas affiché : la route porte `meta.sansSaisieRapide`, lu par `App.vue`.

Un libellé tapé qui n'existe pas encore est créé avec la catégorie de sa ligne, juste avant l'import. Le libellé bancaire s'affiche toujours en texte, jamais par `v-html`.

## Virements entre comptes

Un [virement](../../explanation/virements-entre-comptes.md) arrive au front comme deux opérations, chacune avec `virementId` et `compteLie` ; `utils/virements.ts` les reconnaît et les nomme (« Vers Livret A », « Depuis Compte courant »).

- **Saisie rapide** (`SaisieRapideComponent.vue`) : un choix « Dépense ou revenu » / « Virement » en tête de la fenêtre. « Virement » demande deux comptes non archivés ; sinon il est grisé et explique d'ajouter un compte dans Réglages. Modifier un côté rouvre la fenêtre en virement : un changement de compte passe par `PUT /virements/{id}`, puis la date, la note et le montant par `PUT /operations/{id}`.
- **Pastille** : un côté de virement n'a pas de catégorie ; `PastilleCategorieComponent` (prop `virement`) affiche les flèches `ArrowLeftRight` dans le couple neutre.
- **Opérations** : entrée « Virements » dans le filtre des catégories (`?categorie=virements` dans l'URL, `virements=true` vers l'API), côtés exclus des revenus et dépenses du résumé, suppression confirmée « des deux comptes », action « Dissocier » qui demande une catégorie de dépense et une de revenu.
- **Tableau de bord** : ligne « Virements » sous les indicateurs d'un compte ; quatrième indicateur « Mis de côté » (ou « Repris sur l'épargne ») sur « Tous les comptes » si l'utilisateur a un compte d'épargne.
- **Réglages** : case « Compte d'épargne » sur chaque compte, et badge « Épargne » dans la liste.

## Appels à l'API

- `services/api.ts` crée l'instance axios. L'URL de l'API y est écrite en dur (`http://localhost:8085/api`) ; la variable `VITE_BACK_URL` du `.env` n'est pas utilisée.
- L'instance ajoute le JWT à chaque requête (`Authorization: Bearer …`).
- Un intercepteur déconnecte l'utilisateur sur toute réponse 401. C'est pourquoi le back répond 422 à un mot de passe actuel faux (voir [ADR 0005](../../adr/0005-mot-de-passe-actuel-faux-en-422.md)).
- Les types de `types/` reprennent les DTO du back décrits dans [Les objets du back](../back/objets-back.md). Les ids sont des nombres, sauf l'id utilisateur, qui est un UUID en chaîne.

## Configuration

- `.env` et `.env.*` sont ignorés par Git ; le modèle est `.env.example`. `VITE_FRONT_PORT` règle le port du serveur de développement (5173 par défaut).
- L'alias `@` désigne `src/`.

Les conventions de code et de test du front sont dans [`CONTRIBUTING.md`](../../../CONTRIBUTING.md#conventions-du-front).
