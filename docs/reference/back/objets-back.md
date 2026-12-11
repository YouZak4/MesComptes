---
derniere_relecture: 2026-12-11
---

# Les objets du back MesComptes

Référence des objets de `back/src/main/java/com/mescomptes/backend/model/`. Ce document décrit le code tel qu'il est et se met à jour dans le même commit que lui. Les règles métier qui les justifient sont dans la [conception](../../explanation/conception-mescomptes.md).

## Vue d'ensemble

Le back sépare deux familles d'objets :

- **Les entités** (`model/entities`) sont les tables de la base PostgreSQL. Le schéma est créé par les migrations Flyway ; Hibernate vérifie au démarrage que les entités lui correspondent (`ddl-auto=validate`). Elles ne sortent jamais telles quelles de l'API.
- **Les DTO** (`model/dto`) sont ce qui circule en JSON entre le front et le back. Il y a deux sortes de DTO :
  - les DTO de **lecture** (`DtoCompte`, `DtoOperation`…), renvoyés par l'API ;
  - les DTO de **saisie** (`DtoCompteSaisie`, `DtoOperationSaisie`…), reçus de l'API, avec leurs règles de validation (`@NotNull`, `@Size`…) et leurs messages d'erreur en français.

La conversion entité vers DTO est écrite à la main dans chaque service, par une méthode qui fait `new DtoXxx(...)` (par exemple `CompteService.java:185`, `OperationService.java:179`).

Le schéma des liens :

```text
Utilisateur ──< Compte ──< Operation >── Categorie (sauf côté de virement)
     │                        │   ├──── Libelle ──> Categorie (par défaut)
     │                        │   └──── Virement (si côté de virement, 2 opérations par virement)
     ├──< Periode             └──── Recurrence (si générée)
     ├──< Virement
     ├──< Recurrence ──> Compte, Categorie, Libelle
     ├──< Categorie (perso) / Libelle (perso)
     ├──< Masquage (masque une catégorie ou un libellé fourni)
     └──<> Role
InscriptionEnAttente (isolée, avant la création de l'Utilisateur)
```

## 1. Les entités

### Utilisateur (`utilisateurs`)

L'utilisateur connecté. Son `id` est un UUID généré par l'application, pour qu'un id exposé par l'API ne révèle ni le nombre d'inscrits ni leur ordre. Il a un `nom` obligatoire (qui peut servir de pseudo) et un `prenom` facultatif, affichés tels quels, un `identifiant` (pour se connecter) et un `email`, tous deux uniques, et un `motDePasse` haché. Ses rôles sont reliés par une table de jointure `utilisateur_roles` (relation plusieurs à plusieurs avec `Role`).

Toutes les autres données (comptes, périodes, catégories perso…) pointent vers lui, ce qui permet de limiter chaque requête à ses propres données.

### Role (`role`)

Un simple nom de rôle unique (ex. `ROLE_UTILISATEUR`). Il sert à Spring Security : `CustomUserDetails` transforme les rôles de l'utilisateur en autorisations. Le rôle `ROLE_UTILISATEUR`, donné à chaque inscription, est posé par la migration `V2__role_utilisateur.sql`.

### InscriptionEnAttente (`inscriptions_en_attente`)

Une inscription pas encore confirmée par le code reçu par mail. Elle garde tout ce qu'il faut pour créer l'utilisateur ensuite (nom, prénom, identifiant, email, mot de passe **déjà haché**) plus la mécanique de vérification :

- `jeton` : identifiant opaque envoyé au front à la place de l'email ;
- `codeHash` : le code de vérification, haché, jamais stocké en clair ;
- `expiration`, `tentatives`, `dernierEnvoi` : limitent la durée de validité, le nombre d'essais (5) et la fréquence des renvois (60 s) ;
- `compteExistant` : si l'email est déjà utilisé, le back fait comme si l'inscription se passait normalement mais envoie un mail d'alerte au lieu d'un code. Ça empêche de deviner quels emails sont inscrits.

Un traitement planifié (`NettoyageInscriptionService`) supprime toutes les heures les inscriptions trop vieilles.

### Compte (`compte`)

Un compte bancaire de l'utilisateur. Il a un `nom`, un `soldeInitial` (qui peut être négatif) et une `dateSoldeInitial`. Seules les opérations datées **à partir de** cette date comptent dans le solde (le solde initial est celui du matin : les opérations du jour même comptent) : on part du solde réel à une date donnée sans avoir à saisir tout l'historique.

`archive` : un compte archivé n'est plus proposé à la saisie mais son historique reste consultable.

`numeroBancaire` (facultatif) : le numéro du compte à la banque, sans espaces et en majuscules. Il reconnaît le compte d'un relevé importé (balise `ACCTID`). Deux comptes d'un même utilisateur ne peuvent pas avoir le même numéro (`uk_compte_utilisateur_numero_bancaire`).

`epargne` : compte d'épargne (livret, PEA, assurance vie), faux par défaut. Les virements vers un compte d'épargne comptent dans le chiffre « Mis de côté » du tableau de bord.

### Periode (`periode`)

Un cycle de budget (en général un mois) **commun à tous les comptes** de l'utilisateur, avec `dateDebut`, `dateFin` et un `nom` (par défaut le mois de la date de fin, par exemple « Février 2026 », modifiable).

Points importants :

- les opérations ne pointent **pas** vers une période : une opération appartient à la période qui contient sa date ;
- deux périodes d'un même utilisateur ne peuvent pas commencer le même jour, et la base vérifie que `date_fin >= date_debut` ;
- l'enchaînement des périodes (la fin d'une période est la veille du début de la suivante) est garanti par `PeriodeService`, pas par la base.

### Categorie (`categorie`)

Le classement d'une opération (Courses, Salaire…). Elle a un `type` (`DEPENSE` ou `REVENU`), une `icone` et une `couleur` (#RRGGBB).

Il y en a deux sortes :

- **fournie** (`utilisateur` vide) : fait partie de la liste par défaut, est commune à tous, n'est pas modifiable mais peut être masquée ;
- **personnelle** (`utilisateur` renseigné) : créée par l'utilisateur, modifiable. Si elle est déjà utilisée, elle est archivée plutôt que supprimée.

Unicité du nom : avant chaque enregistrement, `nom` est nettoyé (espaces en trop retirés) et `nomNormalise` est calculé en minuscules et sans accents. La contrainte `(utilisateur_id, nom_normalise)` empêche d'avoir « Courses » et « courses  » chez le même utilisateur ; le service refuse en plus un nom déjà pris par un élément fourni (« Vehicule » à cause de « Véhicule »). C'est la classe utilitaire `Noms` qui fait ce nettoyage. La migration `V5__noms_uniques_sans_accents.sql` a fusionné les doublons d'accent existants : un élément personnel dans le fourni de même nom, deux personnels dans le plus ancien.

### Libelle (`libelle`)

Le « quoi » d'une opération (Loyer, Netflix, Salle de sport…). Il fonctionne comme la catégorie (fourni ou personnel, nom normalisé et unique, archivage) et a en plus une `categorieParDefaut` : quand on choisit ce libellé à la saisie, sa catégorie est proposée automatiquement, et on peut la changer sur l'opération.

### Masquage (`masquage`)

Permet à un utilisateur de cacher une catégorie ou un libellé **fourni** qu'il n'utilise pas. `typeElement` (`CATEGORIE` ou `LIBELLE`) dit de quoi il s'agit et `elementId` donne son id. Comme cet id peut pointer vers deux tables différentes, il n'y a pas de clé étrangère : la cohérence est gérée par `MasquageService`.

### Operation (`operation`)

Le cœur de l'application : une dépense ou un revenu, ou un côté de virement.

- `compte` : sur quel compte ; l'utilisateur propriétaire se retrouve à travers le compte ;
- `date` : détermine aussi la période ;
- `montant` : **toujours positif** (la base le vérifie), arrondi au centime ;
- `type` : `DEPENSE` ou `REVENU`, **déduit de la catégorie** (côté de virement : `DEPENSE` pour la sortie, `REVENU` pour l'entrée), c'est lui qui donne le sens du montant ;
- `categorie`, `libelle` (facultatif), `note` (texte libre). La catégorie est obligatoire, sauf pour un côté de virement, qui n'a ni catégorie ni libellé (`ck_operation_categorie_ou_virement`) ;
- `virement` : renseigné si l'opération est un côté de virement ; elle compte alors dans le solde de son compte mais pas dans les revenus, les dépenses ni les totaux par catégorie ;
- `recurrence` : renseignée si l'opération a été créée automatiquement par une récurrence ;
- `identifiantBancaire` et `libelleBancaire` : renseignés si l'opération vient d'un relevé importé. L'identifiant est le `FITID` de la ligne, ou une empreinte (`EMPREINTE-…`) s'il manque ; le libellé bancaire est le texte de la banque. Ni l'un ni l'autre ne se modifient ; la note reste à l'utilisateur.

Un index sur `(compte_id, date)` accélère les listes et les calculs de solde, un autre sur `virement_id` la recherche de l'autre côté d'un virement. La contrainte unique `(recurrence_id, date)` empêche qu'une récurrence crée deux fois la même opération le même jour, et `(compte_id, identifiant_bancaire)` qu'une ligne de relevé soit importée deux fois sur le même compte.

### Virement (`virement`)

Un virement entre deux comptes d'un même utilisateur ([ADR 0011](../../adr/0011-virement-en-deux-operations-liees.md)). La table ne porte que l'`id` et l'`utilisateur` propriétaire ; le virement relie deux opérations (`cotes`, par `operation.virement_id`) : une **sortie** `DEPENSE` sur le compte de départ et une **entrée** `REVENU` sur le compte d'arrivée, de même montant. Montant, dates, notes et comptes restent sur les opérations : les deux dates peuvent différer. `VirementService` garantit les deux côtés, sur deux comptes différents de l'utilisateur, de même montant.

### Recurrence (`recurrence`)

Un modèle d'opération qui revient tout seul : loyer, salaire, abonnements. Elle reprend les champs d'une opération (compte, type, montant, catégorie, libellé, note) et y ajoute un calendrier :

- `frequence` : `MENSUELLE` ou `ANNUELLE` ;
- `jour` : de 1 à 31. Si le jour n'existe pas dans le mois (31 avril), c'est le dernier jour du mois qui est utilisé ;
- `dateDebut` et `dateFin` (facultative, par exemple la fin d'un prêt ; elle est aussi remplie quand on arrête la récurrence) ;
- `prochaineOccurrence` : un **curseur**. Chaque nuit à 0h05, `GenerateurRecurrences` crée les opérations dont la date est arrivée puis fait avancer ce curseur. Comme le curseur ne revient jamais en arrière, une opération générée qu'on supprime ou dont on change la date n'est pas recréée.

### Les enums

- `TypeOperation` : `DEPENSE`, `REVENU`.
- `Frequence` : `MENSUELLE`, `ANNUELLE`.
- `TypeElement` : `CATEGORIE`, `LIBELLE` (pour le masquage).
- `EtatLigneImport` : `NOUVELLE`, `DEJA_IMPORTEE`, `RAPPROCHEE`, `ERREUR` (une ligne de relevé à l'analyse).

### Classes d'appui

- `Noms` : nettoie les noms (`nettoyer`), les met en forme pour l'unicité (`normaliser`) et prépare un texte de recherche sûr pour un `LIKE` (`motifRecherche`).
- `importation.LecteurOfx` : lit un relevé OFX 1 ou 2 et rend un `ReleveOfx` (compte, devise, plage) et ses `LigneOfx` brutes, sans règle métier ni dépendance à Spring. Ce n'est pas un parseur XML : il n'interprète ni DTD ni entité externe.
- `CustomUserDetails` : enveloppe un `Utilisateur` pour Spring Security. Elle expose son identifiant de connexion, son mot de passe haché, ses rôles et son `id`, que les contrôleurs utilisent pour ne servir que ses données.

## 2. Les DTO

### Authentification et utilisateur

| DTO | Sens | Rôle |
|---|---|---|
| `DtoRegister` | reçu | Inscription : nom, prénom (facultatif), identifiant, mot de passe, email (email valide). Identifiant et mot de passe suivent les règles de `ReglesSaisie`, partagées avec `DtoMotDePasseSaisie` et reprises par le front (`utils/validation.ts`). Le mot de passe est aussi borné à 72 octets UTF-8 par `@OctetsMax` (BCrypt ne lit pas au-delà). |
| `DtoInscriptionEnAttente` | renvoyé | Réponse à l'inscription : le `jeton`, l'email **masqué** (jamais l'adresse complète) et `secondesAvantRenvoi` pour afficher le décompte, même après un rafraîchissement. |
| `DtoVerification` | reçu | Le `jeton` et le `code` reçu par mail pour valider l'inscription. |
| `DtoRenvoiCode` | reçu | Le `jeton` pour redemander un code. |
| `DtoLogin` | reçu | Identifiant et mot de passe pour la connexion. |
| `DtoUtilisateur` | renvoyé | L'utilisateur connecté (id UUID, nom, prénom, email, rôles), renvoyé après vérification et par « moi ». |
| `DtoApiError` | renvoyé | Format unique de toutes les erreurs : date, code HTTP, type d'erreur, message, chemin appelé. Construit par `GlobalExceptionHandler`. |

Le parcours : `DtoRegister` → `DtoInscriptionEnAttente` → (mail) → `DtoVerification` → `DtoUtilisateur`, puis `DtoLogin` pour se connecter et obtenir le jeton JWT.

### Comptes et périodes

- `DtoCompteSaisie` : nom (100 caractères max), solde initial (2 décimales max), date du solde initial. `archive` est ignoré à la création et sert à désarchiver. `numeroBancaire` (50 max) : absent, il est gardé ; vide, il est retiré. `epargne` : absent, faux à la création et gardé en modification.
- `DtoCompte` : reprend l'entité (dont `numeroBancaire` et `epargne`) et ajoute deux valeurs calculées : `solde` (solde initial + revenus − dépenses datées à partir de la date du solde initial, côtés de virement compris) et `dernierUtilise` (le compte de la dernière dépense ou du dernier revenu saisi, virements exclus, proposé par défaut au front).
- `DtoPeriodeSaisie` : tout est facultatif. Sans nom, le nom par défaut est utilisé. Sans dates, `PeriodeService` les déduit des périodes existantes (la nouvelle période suit la précédente).
- `DtoPeriode` : id, nom, dates.

### Catégories et libellés

- `DtoCategorieSaisie` : nom (50 max), type obligatoire, icône (16 max), couleur au format #RRGGBB, `archive` pour désarchiver.
- `DtoCategorie` : ajoute `fournie` (liste par défaut, non modifiable) et `masquee` (cachée par l'utilisateur via un `Masquage`). Le front sait ainsi quoi afficher et quoi rendre modifiable.
- `DtoLibelleSaisie` : nom (100 max), catégorie par défaut obligatoire, `archive`.
- `DtoLibelle` : ajoute `categorieId` (catégorie proposée), `fourni` et `masque`.

### Opérations

- `DtoOperationSaisie` : compte et montant obligatoires, montant strictement positif. Pas de champ `type` : il vient de la catégorie. Raccourcis : date vide = aujourd'hui, catégorie vide = catégorie par défaut du libellé (il faut l'un des deux). Note limitée à 255 caractères.
- `DtoOperation` : l'opération avec des **ids** à la place des objets liés (`compteId`, `categorieId`, `libelleId`, `recurrenceId`, `virementId`), et son `libelleBancaire` si elle a été importée. Le front retrouve les noms dans les listes qu'il a déjà chargées. Un côté de virement porte aussi `compteLie` (`DtoCompteLie` : id et nom de l'autre compte).
- `FiltreOperations` : un `record` (objet immuable) qui regroupe les filtres facultatifs et combinables de `GET /operations` : période, compte, catégorie, libellé, un texte `q` cherché dans la note, le libellé et le libellé bancaire, et `virements` (seulement les côtés de virement). Il est traduit en requête par `OperationSpecifications`.

### Virements

- `DtoVirementSaisie` : comptes de départ et d'arrivée et montant obligatoires (montant strictement positif), date (vide = aujourd'hui) et note (255 max), prises par les deux côtés.
- `DtoVirementModification` : comptes de départ et d'arrivée et montant ; la date et la note se modifient côté par côté par `DtoOperationSaisie`.
- `DtoVirement` : `id`, `montant` commun et les deux côtés, `sortie` et `entree` (`DtoOperation`).
- `DtoDissociationSaisie` : `categorieSortieId` (catégorie de dépense) et `categorieEntreeId` (catégorie de revenu), obligatoires.
- `DtoOperationsDissociees` : la `depense` et le `revenu` obtenus.

### Import de relevés

- `DtoAnalyseImport` : le résultat de `POST /imports/analyse`. `compteId` (choisi, ou reconnu par son numéro : `compteReconnu`), `numeroBancaire` lu dans le relevé, plage `dateDebut`/`dateFin` et `lignes`.
- `DtoLigneAnalysee` : une ligne de l'écran de vérification. `rang` dans le fichier, `identifiantBancaire`, `date`, `type` (déduit du signe), `montant` positif, `libelleBancaire`, `etat`, `erreur`, `virement` (« Virement ? »), `avantSoldeInitial`, `cochee` (rapprochée, ou nouvelle et pas un virement), `categorieId` proposée (« Autres dépenses » ou « Autres revenus ») et `rapprochement`.
- `DtoRapprochement` : l'opération existante qu'une ligne rapprochée complèterait : `operationId`, `date`, `montant` actuel, `nom` (son libellé, à défaut sa catégorie) et `recurrence`.
- `DtoImportSaisie` : le compte, un `numeroBancaire` à mémoriser (facultatif) et les `lignes` retenues (1 à 10 000).
- `DtoLigneImportSaisie` : une ligne retenue, telle que l'analyse l'a donnée (identifiant, date, type, montant, libellé bancaire), avec la catégorie et le libellé choisis, ou `nouveauLibelle` (libellé tapé, créé avec l'import), ou `operationRapprocheeId` (opération existante à compléter).
- `DtoResultatImport` : le récapitulatif : `creees`, `dejaPresentes`, `rapprochees`, et la plage `dateMin`/`dateMax` des opérations créées ou rapprochées.

### Récurrences

- `DtoRecurrenceSaisie` : les champs d'une opération + fréquence (obligatoire), jour (1 à 31 ; vide = jour de la date de début), date de début (obligatoire) et date de fin (facultative). Le type vient là aussi de la catégorie.
- `DtoRecurrence` : l'entité, plus `active` (faux une fois la date de fin passée) et `prochaineOccurrence`.
- `DtoOccurrence` : une opération **pas encore générée** qu'une récurrence va créer à une date donnée. Elle n'existe pas en base : elle est calculée pour le tableau de bord.

### Tableau de bord

- `DtoTableauDeBord` : tout ce qu'affiche l'écran d'une période, pour un compte ou pour tous (`compteId` vide) :
  - `periode`, avec `periodePrecedenteId` et `periodeSuivanteId` pour naviguer ;
  - `revenus`, `depenses`, `solde` : l'équivalent des GAINS, PERTES et BENEFICES de l'Excel d'origine, virements exclus ;
  - `virements` : sur un compte, entrées − sorties de virement de la période ; vide sur tous les comptes ;
  - `misDeCote` : sur tous les comptes, virements vers les comptes d'épargne moins ceux qui en reviennent, à la date de la sortie ; vide sur un compte ou sans compte d'épargne ;
  - `parCategorie` : liste de `DtoTotalCategorie`, de la plus grosse à la plus petite ;
  - `aVenir` : les `DtoOccurrence` des récurrences restant à passer dans la période ;
  - `soldePrevu` : le solde de la période une fois ces occurrences passées ;
  - `soldeComptesFinPeriode` : le solde du ou des comptes en fin de période, virements et occurrences à venir compris ;
  - `dernieresOperations`.
- `DtoTotalCategorie` : le total d'une catégorie sur la période (avec son nom, son icône et sa couleur pour l'affichage), son total sur la période précédente (zéro s'il n'y en a pas) et l'`ecart` entre les deux.
