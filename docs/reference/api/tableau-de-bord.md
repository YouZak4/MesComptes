---
derniere_relecture: 2026-12-11
---

# Tableau de bord

Synthèse d'une période pour un compte ou tous : revenus, dépenses, totaux par catégorie comparés à la période précédente, virements, récurrences à venir et soldes prévus.

Les [virements](virements.md) entre comptes de l'utilisateur ne sont ni des revenus ni des dépenses : ils n'entrent pas dans `revenus`, `depenses`, `solde` ni `parCategorie`. Sur un compte, ils sont résumés par `virements` ; sur tous les comptes, par `misDeCote`. Ils comptent dans `soldeComptesFinPeriode`, qui est le solde des comptes.

| Méthode | Route | Rôle |
|---|---|---|
| `GET` | `/tableau-de-bord` | Construit le tableau de bord d'une période |

## `GET /tableau-de-bord`

| Paramètre | Sens |
|---|---|
| `periodeId` (facultatif) | Période affichée. Vide : celle qui contient aujourd'hui, sinon la dernière. |
| `compteId` (facultatif) | Compte affiché. Vide : tous les comptes, archivés compris. |

```text
GET /api/tableau-de-bord?periodeId=7&compteId=3
```

- **200** : `DtoTableauDeBord`.
- **404** : période ou compte introuvable, ou d'un autre utilisateur.
- **422** : l'utilisateur n'a encore aucune période. Le front s'en sert pour lancer l'assistant de première connexion.

## Le tableau de bord (`DtoTableauDeBord`)

```json
{
  "periode": { "id": 7, "nom": "Octobre 2026", "dateDebut": "2026-09-25", "dateFin": "2026-10-24" },
  "periodePrecedenteId": 6,
  "periodeSuivanteId": null,
  "compteId": null,
  "revenus": 2100,
  "depenses": 1234.5,
  "solde": 865.5,
  "virements": null,
  "misDeCote": 400,
  "parCategorie": [
    { "categorieId": 1, "nom": "Logement", "type": "DEPENSE", "icone": "🏠", "couleur": "#8D6E63",
      "total": 650, "totalPrecedent": 650, "ecart": 0 }
  ],
  "aVenir": [
    { "recurrenceId": 9, "date": "2026-10-20", "compteId": 3, "type": "DEPENSE", "montant": 15.99,
      "categorieId": 4, "libelleId": 12, "note": null }
  ],
  "soldePrevu": 849.51,
  "soldeComptesFinPeriode": 3210.4,
  "dernieresOperations": []
}
```

| Champ | Sens |
|---|---|
| `periodePrecedenteId`, `periodeSuivanteId` | Pour naviguer d'une période à l'autre ; `null` aux extrémités. |
| `compteId` | Compte affiché ; `null` pour tous les comptes. |
| `revenus`, `depenses` | Sommes des opérations de la période, virements exclus. |
| `solde` | `revenus − depenses`. |
| `virements` | Un seul compte : entrées − sorties de virement de la période (`-500` : 500 € partis vers ses autres comptes). `null` sur tous les comptes, où les deux côtés s'annulent. |
| `misDeCote` | Tous les comptes : virements d'un compte ordinaire vers un compte d'épargne, moins ceux d'un compte d'épargne vers un compte ordinaire, comptés à la date de la sortie. Négatif : repris sur l'épargne. `null` sur un seul compte, ou si l'utilisateur n'a aucun compte d'épargne (archivés compris). |
| `parCategorie` | Totaux par catégorie (`DtoTotalCategorie`), du plus gros au plus petit. Une catégorie à zéro sur la période mais présente sur la précédente apparaît aussi, pour l'écart. |
| `totalPrecedent`, `ecart` | Total de la période précédente (0 s'il n'y en a pas) et `total − totalPrecedent`. |
| `aVenir` | Occurrences de récurrences pas encore générées d'ici la fin de la période (`DtoOccurrence`). |
| `soldePrevu` | Solde de la période une fois les occurrences à venir passées. |
| `soldeComptesFinPeriode` | Solde du ou des comptes à la fin de la période, virements et occurrences à venir compris. |
| `dernieresOperations` | Les 10 dernières opérations de la période (`DtoOperation`, voir [Opérations](operations.md)). |
