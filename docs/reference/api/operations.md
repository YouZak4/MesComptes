---
derniere_relecture: 2026-12-11
---

# Opérations

Une opération est une dépense ou un revenu sur un compte, à une date. Son type n'est pas saisi : il est déduit de sa catégorie. Sa période n'est pas enregistrée non plus : elle se déduit de sa date.

Une opération peut aussi être un **côté de [virement](virements.md)** : la sortie (`DEPENSE`) ou l'entrée (`REVENU`) d'un virement entre deux comptes de l'utilisateur. Elle n'a alors ni catégorie ni libellé (voir [Côtés de virement](#côtés-de-virement)).

| Méthode | Route | Rôle |
|---|---|---|
| `GET` | `/operations` | Liste les opérations, filtrées |
| `POST` | `/operations` | Crée une opération |
| `PUT` | `/operations/{id}` | Modifie une opération |
| `POST` | `/operations/{id}/repeter` | Transforme une opération en récurrence (« Répéter chaque mois ») |
| `DELETE` | `/operations/{id}` | Supprime une opération |

## L'opération (`DtoOperation`)

```json
{
  "id": 58,
  "compteId": 3,
  "date": "2026-10-12",
  "type": "DEPENSE",
  "montant": 23.9,
  "categorieId": 2,
  "libelleId": 15,
  "note": "courses de la semaine",
  "recurrenceId": null,
  "libelleBancaire": null,
  "virementId": null,
  "compteLie": null
}
```

| Champ | Sens |
|---|---|
| `montant` | Toujours positif : `type` donne le sens |
| `libelleId`, `note` | Facultatifs (`null`) |
| `recurrenceId` | Renseigné si l'opération a été générée par une [récurrence](recurrences.md) |
| `libelleBancaire` | Texte de la banque, renseigné si l'opération vient d'un [relevé importé](imports.md) ; ne se modifie pas |
| `categorieId` | `null` pour un côté de virement |
| `virementId` | Renseigné si l'opération est un côté de [virement](virements.md) |
| `compteLie` | Côté de virement : l'autre compte (`{ "id": 5, "nom": "Livret A" }`), pour afficher « Vers Livret A » ou « Depuis Compte courant » ; `null` sinon |

## `GET /operations`

Filtres facultatifs et combinables, en paramètres de requête :

| Paramètre | Sens |
|---|---|
| `periodeId` | Opérations datées dans cette période |
| `compteId` | Opérations de ce compte |
| `categorieId` | Opérations de cette catégorie |
| `libelleId` | Opérations de ce libellé |
| `q` | Texte contenu dans la note, le nom du libellé ou le libellé bancaire, sans tenir compte des majuscules |
| `virements` | `true` : seulement les côtés de virement |

```text
GET /api/operations?periodeId=7&categorieId=2&q=courses
```

- **200** : liste de `DtoOperation`, des plus récentes aux plus anciennes (date, puis ordre de saisie).
- **404** : un filtre désigne une période, un compte, une catégorie ou un libellé introuvable, ou d'un autre utilisateur. Une catégorie ou un libellé fourni est un filtre valable.

## `POST /operations`

| Champ | Type | Obligatoire | Règle |
|---|---|---|---|
| `compteId` | id | Oui | Compte non archivé |
| `date` | date | Non | Vide = aujourd'hui |
| `montant` | montant | Oui | Positif ; arrondi au centime, au moins 0,01 € |
| `categorieId` | id | Voir règle | Vide = catégorie par défaut du libellé ; l'un des deux est obligatoire ; non archivée |
| `libelleId` | id | Non | Non archivé |
| `note` | texte | Non | 255 caractères au plus |

```json
{ "compteId": 3, "montant": 15.99, "libelleId": 12 }
```

Ici, la catégorie est celle de « Netflix » et la date est aujourd'hui. Si la date tombe après la dernière période ou avant la première, les périodes manquantes sont créées, d'un mois chacune.

- **201** : `DtoOperation` créée.
- **422** : compte, catégorie ou libellé archivé ; ni catégorie ni libellé ; montant arrondi à 0.

## `PUT /operations/{id}`

Mêmes champs que la création. Modifier une opération générée par une récurrence ne change qu'elle : le mois où la facture est à 17,99 € au lieu de 20,17 €.

- **200** : `DtoOperation` modifiée.
- **422** : comme à la création, date déplacée sur un jour où sa récurrence a déjà une opération, ou opération importée déplacée vers un compte où la même ligne de relevé est déjà importée.

## `POST /operations/{id}/repeter`

« Répéter chaque mois » : crée une [récurrence](recurrences.md) qui commence à la date de l'opération, avec ses compte, montant, catégorie, libellé et note. L'opération en devient la première occurrence.

| Paramètre | Valeurs |
|---|---|
| `frequence` (facultatif) | `MENSUELLE` (par défaut) ou `ANNUELLE` |

- **201** : la récurrence créée (`DtoRecurrence`).
- **422** : l'opération fait déjà partie d'une récurrence, ou c'est un côté de virement (les virements récurrents arrivent plus tard).

## `DELETE /operations/{id}`

**204** : opération supprimée. Une opération générée par une récurrence n'est pas recréée. Supprimer un côté de virement supprime le virement entier.

## Côtés de virement

Un côté de [virement](virements.md) se lit et se modifie comme une opération, avec ces différences :

- `PUT /operations/{id}` change le compte, la date et la note de **ce côté seulement**. Le montant est celui du virement : il change aussi l'autre côté. `categorieId` et `libelleId` doivent rester vides (sinon **422** : il faut d'abord [dissocier](virements.md#post-virementsiddissocier) le virement). Le compte reste différent de celui de l'autre côté et non archivé (**422**).
- `DELETE /operations/{id}` supprime les deux côtés et le virement.
- `POST /operations/{id}/repeter` est refusé (**422**).
- Les côtés de virement ne comptent pas dans les revenus, les dépenses ni les totaux par catégorie, mais comptent dans le solde de leur compte.
