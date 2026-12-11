# 0011 – Un virement est deux opérations liées

- **Date :** 2026-12-11
- **Statut :** Proposé

## Contexte

Un virement entre deux comptes du même utilisateur déplace de l'argent sans le dépenser ([Virements entre ses propres comptes](../explanation/virements-entre-comptes.md)). Il faut le représenter en base de façon que :

- le solde de chaque compte reste juste ;
- le tableau de bord ne le compte ni en dépense ni en revenu ;
- l'import retrouve chaque côté dans le relevé de son compte : chaque côté a son propre identifiant bancaire, son libellé bancaire, et parfois sa propre date (crédit un ou deux jours plus tard dans une autre banque).

Trois modèles ont été envisagés :

1. **Une entité `virement` seule** (compte de départ, compte d'arrivée, date, montant), hors de la table `operation`. Le solde devient « opérations + virements entrants − virements sortants », les listes et filtres d'opérations doivent fusionner deux sources, et les données bancaires des deux côtés (deux identifiants, deux libellés, deux dates) doivent être dupliquées sur le virement.
2. **Deux opérations qui se désignent l'une l'autre** (`operation.contrepartie_id`). Pas de table en plus, mais une clé étrangère circulaire, difficile à créer et à supprimer proprement, et rien qui porte le virement lui-même.
3. **Deux opérations rattachées à une ligne `virement`** (`operation.virement_id`).

## Décision

Un virement est une ligne de la table `virement` et deux opérations qui la désignent par `operation.virement_id` : une sortie (`type = DEPENSE`) sur le compte de départ et une entrée (`type = REVENU`) sur le compte d'arrivée, de même montant, sans catégorie ni libellé. Le service garantit qu'un virement a exactement ces deux côtés.

## Conséquences

- Le calcul des soldes ne change pas : chaque côté est une opération dont le type donne le sens.
- Les totaux du tableau de bord et les totaux par catégorie excluent les opérations dont `virement_id` est renseigné.
- Chaque côté garde ses propres date, note, identifiant et libellé bancaires : l'import et le rapprochement existants s'appliquent à chaque côté sans cas particulier.
- `operation.categorie_id` devient facultatif ; une contrainte en base impose une catégorie aux opérations ordinaires et aucune aux côtés de virement. Le code qui suppose une catégorie partout (DTO, tableau de bord, filtres, front) doit être revu.
- Le montant est porté deux fois ; le service le garde égal des deux côtés.
- La table `virement` pourra recevoir plus tard ce qui appartient au virement lui-même (lien vers une récurrence de virement, motif).
