---
derniere_relecture: 2026-12-11
---

# Comptes

Les comptes de l'utilisateur (« Compte courant », « Livret A »…). Un premier compte « Compte courant » est créé à l'inscription.

| Méthode | Route | Rôle |
|---|---|---|
| `GET` | `/comptes` | Liste les comptes, archivés compris, avec leur solde |
| `POST` | `/comptes` | Crée un compte |
| `PUT` | `/comptes/{id}` | Modifie un compte (ou le désarchive) |
| `DELETE` | `/comptes/{id}` | Retire un compte |

## Le compte (`DtoCompte`)

```json
{
  "id": 3,
  "nom": "Compte courant",
  "soldeInitial": 250.0,
  "dateSoldeInitial": "2026-09-25",
  "archive": false,
  "solde": 135.5,
  "dernierUtilise": true,
  "numeroBancaire": "99999000011111111111",
  "epargne": false
}
```

| Champ | Sens |
|---|---|
| `solde` | Solde initial + revenus − dépenses datés **à partir de** `dateSoldeInitial`, côtés de [virement](virements.md) compris (entrée en plus, sortie en moins). Le solde initial est celui du matin de cette date : les opérations du jour même comptent. |
| `dernierUtilise` | Compte de la dernière dépense ou du dernier revenu saisi : à proposer par défaut à la saisie. Les virements n'y entrent pas. |
| `epargne` | Compte d'épargne (livret, PEA, assurance vie) : les virements vers lui comptent dans le chiffre « Mis de côté » du [tableau de bord](tableau-de-bord.md). |
| `archive` | N'est plus proposé à la saisie ; l'historique reste. |
| `numeroBancaire` | Numéro du compte à la banque, sans espaces : reconnaît le compte d'un [relevé importé](imports.md). `null` s'il n'est pas renseigné. |

## `GET /comptes`

**200** : liste de `DtoCompte`, archivés compris, triée par nom dans l'ordre alphabétique français.

## `POST /comptes`

| Champ | Type | Obligatoire | Règle |
|---|---|---|---|
| `nom` | texte | Oui | 100 caractères au plus |
| `soldeInitial` | montant | Oui | Peut être négatif (découvert) ; 2 décimales au plus |
| `dateSoldeInitial` | date | Oui | |
| `archive` | booléen | Non | Ignoré à la création ; voir la modification |
| `numeroBancaire` | texte | Non | 50 caractères au plus ; espaces retirés, lettres mises en majuscules |
| `epargne` | booléen | Non | Compte d'épargne ; absent = faux |

```json
{ "nom": "Livret A", "soldeInitial": 1200, "dateSoldeInitial": "2026-10-01" }
```

- **201** : `DtoCompte` créé.
- **409** : un autre compte de l'utilisateur a déjà ce numéro bancaire.

## `PUT /comptes/{id}`

Mêmes champs que la création, tous renvoyés. `archive` est facultatif : `true` archive le compte, `false` le désarchive, et absent, l'état actuel est gardé. `numeroBancaire` aussi : absent, il est gardé ; vide (`""`), il est retiré. `epargne` aussi : absent, il est gardé.

- **200** : `DtoCompte` modifié, avec son solde recalculé.
- **409** : un autre compte de l'utilisateur a déjà ce numéro bancaire.

## `DELETE /comptes/{id}`

- **204** : compte supprimé (il n'avait aucune opération).
- **200** : compte archivé (il a des opérations), renvoyé avec `"archive": true`.
