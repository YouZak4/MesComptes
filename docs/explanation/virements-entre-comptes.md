---
derniere_relecture: 2026-12-11
---

# Virements entre ses propres comptes

Cette page cadre les virements entre deux comptes d'un même utilisateur avant tout développement : le besoin, les règles métier, l'effet sur les soldes et le tableau de bord, le lien avec l'import des relevés, le découpage en lots et les critères de réussite. Le choix de modèle est dans l'[ADR 0011](../adr/0011-virement-en-deux-operations-liees.md). Le reste de l'application est décrit dans la [conception](conception-mescomptes.md), l'import dans [Import de relevés bancaires](import-releves-bancaires.md).

**Statut : proposée le 2026-12-11, à valider.** Les questions ouvertes sont dans [Questions](#questions) ; on y répond en écrivant « (ma réponse : …) ».

## Besoin

Mettre 500 € du compte courant sur le Livret A ne fait rien perdre : l'argent change de compte, il n'est pas dépensé. Aujourd'hui MesComptes ne sait l'écrire que de deux façons fausses :

- une **dépense** « Épargne » sur le compte courant et un **revenu** « Virement interne » sur le livret : le tableau de bord « Tous les comptes » compte 500 € de dépenses et 500 € de revenus qui n'existent pas ;
- une dépense seule sur le compte courant : le solde du livret est faux.

Le test sur les relevés réels de juin à novembre l'a montré : 16 lignes sur 217 sont des virements entre ses comptes (livret, PEA, autre compte), saisies faute de mieux en « Épargne » et « Virement interne ». L'import attend aussi les virements pour corriger son badge « Virement ? » ([règle 9 de l'import](import-releves-bancaires.md#9-virements-entre-ses-propres-comptes)).

## Périmètre

| Inclus | Exclu |
|---|---|
| Virement entre deux comptes du même utilisateur, saisi à la main | Virement vers un tiers ou vers un compte d'un autre utilisateur : c'est une dépense |
| Virement récurrent (« 100 € sur le livret le 1er du mois ») | Frais de virement : une dépense à part si la banque en prend |
| Effet sur les soldes et le tableau de bord | Devises, virements entre deux devises |
| Reconnaissance des virements à l'import d'un relevé | Objectifs d'épargne, intérêts calculés |
| Transformation d'une dépense et d'un revenu déjà saisis en virement | |

## Ce qu'est un virement

Un virement retire un montant d'un compte (le compte **de départ**) et l'ajoute à un autre (le compte **d'arrivée**). Ce n'est ni une dépense ni un revenu : il déplace de l'argent sans en créer ni en faire disparaître.

Dans MesComptes, un virement est **deux opérations liées** ([ADR 0011](../adr/0011-virement-en-deux-operations-liees.md)) :

- une **sortie** sur le compte de départ ;
- une **entrée** sur le compte d'arrivée ;
- de même montant, rattachées au même virement.

```mermaid
flowchart LR
    V[Virement 500 €]
    S["Sortie − 500 €<br/>Compte courant, 02/10"]
    E["Entrée + 500 €<br/>Livret A, 02/10"]
    V --- S
    V --- E
```

Chaque côté reste une opération : il a son compte, sa date, sa note, et s'il vient d'un relevé son identifiant et son libellé bancaires. C'est ce qui permet à chaque relevé de retrouver sa ligne, et aux deux dates de différer quand la banque met un jour ou deux à créditer l'autre compte.

## Règles métier

### 1. Saisie

- La saisie rapide gagne un troisième choix à côté de « Dépense » et « Revenu » : **« Virement »**. Il demande le montant, le compte de départ, le compte d'arrivée, la date et une note facultative. Pas de catégorie ni de libellé.
- Les deux comptes sont différents, non archivés, et appartiennent à l'utilisateur. Un compte d'un autre utilisateur répond 404 comme partout.
- Le montant suit les règles d'une opération : positif, au centime. Les deux côtés ont toujours le même montant.
- Les deux côtés prennent la date saisie. Une date d'arrivée différente se règle ensuite sur l'opération d'entrée (cas du virement vers une autre banque, crédité deux jours plus tard).
- Avec un seul compte non archivé, le choix « Virement » est grisé avec une explication (« Ajoutez un second compte dans Réglages »).

### 2. Modification et suppression

- Modifier le **montant** d'un côté modifie l'autre : un virement n'a qu'un montant.
- La **date** et la **note** se modifient côté par côté.
- Les **comptes** se modifient depuis le virement (changer le compte d'arrivée déplace l'entrée) ; ils restent différents.
- **Supprimer** un côté supprime le virement entier, après confirmation (« Ce virement sera supprimé des deux comptes »).
- **Dissocier** rend deux opérations ordinaires : la sortie devient une dépense et l'entrée un revenu, et l'utilisateur leur choisit une catégorie. C'est la sortie de secours d'un virement reconnu à tort.

### 3. Soldes des comptes

Rien ne change dans le calcul : solde = solde initial + entrées − sorties datées à partir de la date du solde initial. La sortie compte comme une somme qui quitte le compte, l'entrée comme une somme qui y arrive. Le compte courant baisse de 500 €, le livret monte de 500 €, et la somme des deux soldes ne bouge pas.

Si le compte d'arrivée a une date de solde initial postérieure à l'entrée, l'entrée ne compte pas dans son solde, exactement comme une opération ordinaire : les deux côtés suivent chacun la règle de leur compte.

### 4. Tableau de bord

Le virement n'est ni une dépense ni un revenu : il **n'entre pas** dans les revenus, les dépenses ni les totaux par catégorie.

- **Tous les comptes** : les deux côtés s'annulent ; le virement n'apparaît pas dans les chiffres. Revenus, dépenses et solde de la période ne parlent que de l'argent qui entre dans le patrimoine ou en sort.
- **Un seul compte** : une ligne **« Virements »** donne le net de la période (par exemple « − 500 € vers vos autres comptes »), sous les trois chiffres. Le solde de la période reste revenus − dépenses ; le solde prévu en fin de période, qui est le solde du compte, compte les virements.
- Les dernières opérations affichent les deux côtés avec une puce « Virement » (icône de flèches, couleur neutre de la charte) et le nom de l'autre compte : « Vers Livret A », « Depuis Compte courant ».
- Les virements récurrents à venir entrent dans le solde prévu du compte, comme les autres récurrences.

### 5. Écran Opérations

- Un côté de virement s'affiche avec la puce « Virement » à la place de la catégorie, et « Vers … » ou « Depuis … » à la place du libellé.
- Le filtre par catégorie gagne une entrée « Virements ».
- Le filtre par compte montre le côté qui concerne ce compte ; sans filtre de compte, les deux côtés apparaissent, chacun sur sa ligne.

### 6. Virements récurrents

- Une récurrence peut être un virement : même fréquence, jour, date de début et de fin qu'une autre, avec un compte de départ et un compte d'arrivée à la place de la catégorie.
- Chaque occurrence crée un virement complet (sortie et entrée à la même date), une seule fois par date comme les autres occurrences.
- Modifier une occurrence générée ne modifie que celle-ci ; la règle 2 s'applique.
- L'assistant de première connexion peut proposer « Épargne mensuelle » parmi les récurrences courantes si l'utilisateur a créé deux comptes.

### 7. Transformer des opérations existantes en virement

Pour reprendre les « Épargne » et « Virement interne » déjà saisis ou importés :

- Sur une dépense ou un revenu, l'action **« C'est un virement »** demande l'autre compte.
- L'application cherche sur ce compte une opération de sens contraire, de même montant, à 5 jours au plus, qui n'est pas déjà un virement. Si elle la trouve, elle propose de **lier les deux** : aucune opération n'est créée, chaque côté garde sa date, sa note et ses données bancaires, et perd sa catégorie et son libellé. Sinon, elle **crée le côté manquant** à la même date.
- Une liste « Virements possibles » (dans Opérations ou Réglages) propose toutes les paires trouvées de cette façon, à valider une par une ou toutes ensemble. Voir [question 3](#questions).

### 8. Import d'un relevé

La règle 9 de l'import est remplacée par celle-ci.

**Reconnaître un virement.** Une ligne est proposée comme virement quand son libellé bancaire contient :

- le numéro bancaire d'un autre compte de l'utilisateur, en entier ou par ses 6 derniers chiffres au moins (les banques abrègent : « VIR 10278…806 ») ;
- ou le nom d'un autre compte (« LIVRET BLEU ») ;
- ou, au lot 3 de l'import, un motif mémorisé par une règle (« VIR M DUPONT » → virement vers « Compte joint »).

Commencer par « VIR » ne suffit plus : 16 des 32 lignes « VIR » des relevés réels étaient un salaire, la CAF ou des remboursements. Ces lignes redeviennent des opérations ordinaires, cochées par défaut.

**Sur l'écran de vérification**, une ligne reconnue montre « Virement vers Livret A » (ou « depuis ») à la place de la catégorie, cochée par défaut. L'utilisateur peut changer le compte, ou repasser la ligne en dépense ou revenu ordinaire. Toute ligne peut aussi être passée en virement à la main.

**À l'enregistrement**, pour une ligne virement :

1. Si le compte importé a déjà une opération de virement du même sens, du même montant, à 5 jours au plus et sans identifiant bancaire (saisie à la main, ou créée par une récurrence de virement), la ligne est **rapprochée** de ce côté, comme le prévoit la [règle 8 de l'import](import-releves-bancaires.md#8-rapprochement-avec-les-opérations-existantes).
2. Sinon, un virement complet est créé : le côté du compte importé avec les données bancaires, l'autre côté à la même date, sans données bancaires.
3. Quand on importera ensuite le relevé de l'autre compte, sa ligne sera rapprochée de cet autre côté par la même règle 1. Chaque virement n'existe donc qu'une fois, quel que soit l'ordre des imports.

Le rapprochement de la règle 8 de l'import ne lie jamais une ligne ordinaire à un côté de virement, ni l'inverse : le sens de l'opération seul ne suffit plus, il faut aussi la même nature.

### 9. Comptes suivis et comptes extérieurs

Un virement relie deux comptes de MesComptes. Pour mettre de l'argent sur un compte qu'on ne suit pas (un PEA dont on ne veut pas saisir les achats), deux choix, voir [question 1](#questions) :

- créer ce compte dans MesComptes et n'y saisir que les virements : son solde dit ce qu'on y a versé ;
- ou garder une dépense ordinaire « Épargne » : l'argent sort du patrimoine suivi.

## Impact technique prévu

Indicatif : la référence ([objets du back](../reference/back/objets-back.md), [API](../reference/api/README.md), [front](../reference/front/architecture-front.md)) sera mise à jour avec le code.

**Base de données** (une migration Flyway, `V6__virements.sql`) :

| Changement | Détail |
|---|---|
| table `virement` | `id`, `utilisateur_id` (`fk_virement_utilisateur`) |
| `operation.virement_id` | facultatif, `fk_operation_virement`, index `idx_operation_virement` |
| `operation.categorie_id` | devient facultatif : `ck_operation_categorie_ou_virement` impose une catégorie à toute opération qui n'est pas un côté de virement, et aucune à un côté de virement |
| `recurrence.compte_arrivee_id` | facultatif, `fk_recurrence_compte_arrivee` ; `recurrence.categorie_id` facultatif avec la même contrainte croisée |

`operation.type` garde `DEPENSE` pour la sortie et `REVENU` pour l'entrée : le sens et le calcul des soldes ne changent pas. Les totaux et le tableau de bord filtrent `virement_id IS NULL`. Le service vérifie qu'un virement a exactement deux côtés, un de chaque sens, sur deux comptes différents du même utilisateur, de même montant.

**API** (sous `/api`, JWT, données de l'utilisateur seulement, 404 pour celles d'un autre) :

| Route | Rôle |
|---|---|
| `POST /virements` | Crée un virement : montant, compte de départ, compte d'arrivée, date, note |
| `PUT /virements/{id}` | Modifie montant et comptes ; dates et notes se modifient par `PUT /operations/{id}` |
| `DELETE /virements/{id}` | Supprime les deux côtés (204) |
| `POST /virements/{id}/dissocier` | Rend deux opérations ordinaires, avec les catégories reçues |
| `POST /virements/lier` | Transforme une ou deux opérations existantes en virement ([règle 7](#7-transformer-des-opérations-existantes-en-virement)) |
| `GET /virements/possibles` | Paires dépense/revenu qui ressemblent à un virement |

`DtoOperation` gagne `virementId` et `compteLie` (id et nom de l'autre compte). `DELETE /operations/{id}` sur un côté supprime le virement entier. Les récurrences gagnent `compteArriveeId`. L'import gagne, par ligne, `compteVirementId` à l'analyse (proposition) et à l'enregistrement (choix).

**Front** : le choix « Virement » dans la saisie rapide et le formulaire de récurrence, la puce « Virement » (icône Lucide `arrow-left-right`), la ligne « Virements » du tableau de bord sur un compte, l'action « C'est un virement » dans Opérations, la colonne virement de l'écran d'import.

**Sécurité** : les deux comptes vérifiés par `utilisateurId` (404) à chaque route, y compris les comptes reçus à l'import ; une opération liée par `POST /virements/lier` vérifiée de même ; aucun virement possible vers un compte archivé.

## Découpage en lots

Chaque lot est une branche `feat/…`, livrable seule, avec ses tests et sa campagne.

| Lot | Contenu | Valeur pour l'utilisateur |
|---|---|---|
| A. Virements saisis | Modèle, saisie rapide, modification, suppression, dissociation, Opérations, soldes, tableau de bord | Un virement ne compte plus comme une dépense |
| B. Reprise et récurrences | « C'est un virement », liste des virements possibles, virements récurrents | Reprendre les « Épargne » déjà importés ; l'épargne mensuelle se saisit seule |
| C. Import | Reconnaissance par numéro ou nom de compte, colonne virement de l'écran de vérification, création et rapprochement des côtés ; fin du badge « Virement ? » | Les virements d'un relevé s'importent justes, dans n'importe quel ordre |

Le lot C ouvre la voie au lot 2 de l'import (contrôle du solde, recul du solde initial), qui a besoin de soldes justes sur chaque compte.

## Critères de réussite

### Lot A

1. Un virement de 500 € du compte courant vers le livret : le solde du compte courant baisse de 500 €, celui du livret monte de 500 €.
2. Tableau de bord « Tous les comptes » : revenus, dépenses et totaux par catégorie sont les mêmes avant et après ce virement.
3. Tableau de bord du compte courant : revenus et dépenses inchangés, ligne « Virements − 500 € », solde prévu en baisse de 500 €.
4. Modifier le montant d'un côté à 450 € met l'autre à 450 €.
5. Supprimer un côté supprime les deux.
6. Dissocier donne une dépense et un revenu, avec les catégories choisies.
7. Un virement d'un compte vers lui-même, vers un compte archivé, ou d'un montant nul est refusé (422 ou 400) ; vers un compte d'un autre utilisateur, 404.

### Lot B

1. Une dépense « Épargne » de 100 € le 02/10 sur le compte courant et un revenu de 100 € le 03/10 sur le livret apparaissent dans les virements possibles ; les lier donne un virement, sans nouvelle opération.
2. « C'est un virement » sur une dépense sans contrepartie crée l'entrée sur l'autre compte.
3. Une récurrence de virement mensuelle crée chaque mois une sortie et une entrée, une seule fois.

### Lot C

1. Une ligne « VIR LIVRET BLEU » (nom d'un compte) ou portant les 6 derniers chiffres du numéro du livret est proposée comme virement vers le livret, cochée.
2. Une ligne « VIR CAF » est une opération ordinaire, cochée.
3. Importer le relevé du compte courant puis celui du livret : un seul virement, avec les données bancaires des deux côtés. Dans l'ordre inverse, même résultat.
4. Un virement créé par une récurrence le 01 et passé par la banque le 03 est rapproché.

## Questions

À trancher avant le lot A. Une recommandation accompagne chaque question.

| # | Question | Recommandation |
|---|---|---|
| 1 | Un compte qu'on ne suit pas (PEA, compte d'une autre banque) : le créer dans MesComptes pour y verser, ou garder une dépense « Épargne » ? ([règle 9](#9-comptes-suivis-et-comptes-extérieurs)) | Le créer : le virement reste juste et son solde montre ce qu'on y a mis. (ma réponse : …) |
| 2 | Sur « Tous les comptes », faut-il un chiffre « Mis de côté ce mois » (net des virements vers les livrets) ? Il faudrait marquer certains comptes comme comptes d'épargne. | Pas au lot A ; à rajouter si le besoin se confirme à l'usage. (ma réponse : …) |
| 3 | Reprise des virements déjà importés (juin à novembre) : liste des virements possibles à valider en bloc, ou action une par une ? ([règle 7](#7-transformer-des-opérations-existantes-en-virement)) | Les deux : la liste pour la reprise, l'action pour un oubli ponctuel. (ma réponse : …) |
| 4 | Les virements récurrents : dans le lot B, ou plus tard ? | Lot B : une épargne mensuelle est le cas le plus courant. (ma réponse : …) |
| 5 | Ordre des travaux : virements (A, B, C) avant le reste du lot 2 de l'import ? | Oui : le contrôle du solde suppose des soldes justes sur chaque compte. (ma réponse : …) |
