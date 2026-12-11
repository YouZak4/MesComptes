---
derniere_relecture: 2026-12-11
---

# Virements

Un virement déplace de l'argent d'un compte de l'utilisateur vers un autre de ses comptes. Ce n'est ni une dépense ni un revenu : il compte dans le solde des deux comptes, pas dans les revenus, les dépenses ni les totaux par catégorie du [tableau de bord](tableau-de-bord.md).

Un virement est **deux [opérations](operations.md) liées** ([ADR 0011](../../adr/0011-virement-en-deux-operations-liees.md)) : une **sortie** (`type` `DEPENSE`) sur le compte de départ et une **entrée** (`type` `REVENU`) sur le compte d'arrivée, de même montant, sans catégorie ni libellé. Règles métier : [Virements entre ses propres comptes](../../explanation/virements-entre-comptes.md).

| Méthode | Route | Rôle |
|---|---|---|
| `POST` | `/virements` | Crée un virement |
| `GET` | `/virements/{id}` | Lit un virement et ses deux côtés |
| `PUT` | `/virements/{id}` | Modifie le montant et les comptes |
| `DELETE` | `/virements/{id}` | Supprime le virement et ses deux côtés |
| `POST` | `/virements/{id}/dissocier` | En fait une dépense et un revenu ordinaires |

Chaque côté se lit aussi dans `GET /operations` : il y porte `virementId` et `compteLie`. `PUT /operations/{id}` en modifie la date et la note, `DELETE /operations/{id}` supprime le virement entier (voir [Opérations](operations.md#côtés-de-virement)).

## Le virement (`DtoVirement`)

```json
{
  "id": 12,
  "montant": 500.0,
  "sortie": {
    "id": 301, "compteId": 3, "date": "2026-10-02", "type": "DEPENSE", "montant": 500.0,
    "categorieId": null, "libelleId": null, "note": "Épargne d'octobre", "recurrenceId": null,
    "libelleBancaire": null, "virementId": 12, "compteLie": { "id": 5, "nom": "Livret A" }
  },
  "entree": {
    "id": 302, "compteId": 5, "date": "2026-10-02", "type": "REVENU", "montant": 500.0,
    "categorieId": null, "libelleId": null, "note": "Épargne d'octobre", "recurrenceId": null,
    "libelleBancaire": null, "virementId": 12, "compteLie": { "id": 3, "nom": "Compte courant" }
  }
}
```

| Champ | Sens |
|---|---|
| `montant` | Commun aux deux côtés |
| `sortie`, `entree` | Les deux côtés (`DtoOperation`) ; `compteLie` y donne l'autre compte |

## `POST /virements`

| Champ | Type | Obligatoire | Règle |
|---|---|---|---|
| `compteDepartId` | id | Oui | Compte de l'utilisateur, non archivé |
| `compteArriveeId` | id | Oui | Compte de l'utilisateur, non archivé, différent du compte de départ |
| `montant` | montant | Oui | Positif ; arrondi au centime, au moins 0,01 € |
| `date` | date | Non | Vide = aujourd'hui ; les deux côtés la prennent |
| `note` | texte | Non | 255 caractères au plus ; les deux côtés la prennent |

```json
{ "compteDepartId": 3, "compteArriveeId": 5, "montant": 500, "date": "2026-10-02" }
```

Comme pour une opération, les périodes manquantes sont créées pour couvrir la date.

- **201** : `DtoVirement` créé.
- **400** : compte ou montant manquant, montant nul ou négatif.
- **404** : un des comptes est introuvable ou d'un autre utilisateur.
- **422** : même compte au départ et à l'arrivée, compte archivé, ou montant arrondi à 0.

## `GET /virements/{id}`

- **200** : `DtoVirement`.
- **404** : virement introuvable ou d'un autre utilisateur.

## `PUT /virements/{id}`

| Champ | Type | Obligatoire | Règle |
|---|---|---|---|
| `compteDepartId` | id | Oui | Comme à la création ; un compte archivé reste accepté s'il est déjà celui du côté |
| `compteArriveeId` | id | Oui | Idem |
| `montant` | montant | Oui | Comme à la création ; change les deux côtés |

Changer un compte déplace le côté correspondant. La date et la note de chaque côté ne changent pas : elles se modifient par `PUT /operations/{id}`. Un côté qui vient d'un relevé importé ne change pas de compte.

- **200** : `DtoVirement` modifié.
- **404** : virement ou compte introuvable, ou d'un autre utilisateur.
- **422** : comme à la création.

## `DELETE /virements/{id}`

- **204** : virement supprimé, avec ses deux côtés.
- **404** : virement introuvable ou d'un autre utilisateur.

## `POST /virements/{id}/dissocier`

Sortie de secours d'un virement saisi ou reconnu à tort : la sortie devient une dépense et l'entrée un revenu, dans les catégories choisies. Chaque opération garde son compte, sa date, son montant, sa note et ses données bancaires.

| Champ | Type | Obligatoire | Règle |
|---|---|---|---|
| `categorieSortieId` | id | Oui | Catégorie de dépense, visible et non archivée |
| `categorieEntreeId` | id | Oui | Catégorie de revenu, visible et non archivée |

- **200** : `{ "depense": DtoOperation, "revenu": DtoOperation }`.
- **400** : une catégorie manque.
- **404** : virement ou catégorie introuvable, ou d'un autre utilisateur.
- **422** : catégorie archivée, ou du mauvais sens (une catégorie de revenu pour la sortie…).
