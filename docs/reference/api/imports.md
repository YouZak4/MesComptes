---
derniere_relecture: 2026-12-11
---

# Imports

Import d'un relevé bancaire OFX en deux temps : l'**analyse** lit le fichier et prépare l'écran de vérification sans rien enregistrer, puis l'**import** crée les opérations des lignes retenues, ou complète les opérations existantes qu'elles rapprochent. Les règles métier sont dans la page [Import de relevés bancaires](../../explanation/import-releves-bancaires.md).

| Méthode | Route | Rôle |
|---|---|---|
| `POST` | `/imports/analyse` | Lit un relevé OFX et renvoie ses lignes, avec leur état |
| `POST` | `/imports` | Crée ou rapproche les opérations des lignes retenues, toutes ou aucune |

Le fichier est lu en mémoire puis oublié : il n'est ni écrit sur disque ni journalisé ([ADR 0010](../../adr/0010-fichier-importe-non-conserve.md)). Le back ne garde pas non plus le résultat de l'analyse : le front le garde le temps de la vérification et renvoie les lignes retenues.

## `POST /imports/analyse`

Requête `multipart/form-data` :

| Partie | Type | Obligatoire | Règle |
|---|---|---|---|
| `fichier` | fichier | Oui | Relevé OFX 1 (SGML) ou OFX 2 (XML), 1 Mo au plus |
| `compteId` | id | Non | Compte choisi. Absent : le compte est reconnu par son [numéro bancaire](comptes.md) |

```bash
curl -H "Authorization: Bearer $JETON" -F fichier=@releve.ofx http://localhost:8085/api/imports/analyse
```

Sans `compteId` et sans compte reconnu, `compteId` vaut `null` et aucune ligne n'est « Déjà importée » : l'utilisateur choisit le compte et le front relance l'analyse avec `compteId`.

**200** : `DtoAnalyseImport`.

```json
{
  "compteId": 3,
  "compteReconnu": true,
  "numeroBancaire": "99999000011111111111",
  "dateDebut": "2026-09-01",
  "dateFin": "2026-09-30",
  "lignes": [
    {
      "rang": 1,
      "identifiantBancaire": "FAB0000000001",
      "date": "2026-09-02",
      "type": "DEPENSE",
      "montant": 60.33,
      "libelleBancaire": "SUPERMARCHE DU CENTRE 31/08 CARTE",
      "etat": "NOUVELLE",
      "erreur": null,
      "virement": false,
      "avantSoldeInitial": false,
      "cochee": true,
      "categorieId": 11,
      "rapprochement": null
    },
    {
      "rang": 3,
      "identifiantBancaire": "FAB0000000003",
      "date": "2026-09-05",
      "type": "DEPENSE",
      "montant": 750.00,
      "libelleBancaire": "PRLV SEPA LOYER RÉSIDENCE ÉTÉ",
      "etat": "RAPPROCHEE",
      "erreur": null,
      "virement": false,
      "avantSoldeInitial": false,
      "cochee": true,
      "categorieId": 11,
      "rapprochement": {
        "operationId": 42,
        "date": "2026-09-01",
        "montant": 750.00,
        "nom": "Loyer",
        "recurrence": true
      }
    }
  ]
}
```

| Champ | Sens |
|---|---|
| `compteReconnu` | Vrai si le compte a été trouvé par son numéro bancaire (et non choisi) |
| `numeroBancaire` | `ACCTID` du relevé, sans espaces, à renvoyer à l'import pour le mémoriser |
| `rang` | Position de la ligne dans le fichier, à partir de 1. Les lignes à 0 € sont ignorées. |
| `identifiantBancaire` | `FITID` de la ligne, ou empreinte `EMPREINTE-…` (date, montant, libellé, rang parmi les lignes identiques) s'il manque |
| `date` | `DTPOSTED`, date de comptabilisation par la banque |
| `type`, `montant` | Déduits du signe de `TRNAMT` ; montant positif |
| `libelleBancaire` | `NAME`, complété par `MEMO` s'il apporte du texte ; espaces multiples réduits ; 255 caractères au plus |
| `etat` | `NOUVELLE` ; `RAPPROCHEE` (correspond à une opération déjà sur le compte, voir `rapprochement`) ; `DEJA_IMPORTEE` (identifiant déjà sur le compte, ou plus haut dans le fichier) ; `ERREUR` (date ou montant absent ou illisible, voir `erreur`) |
| `virement` | « Virement ? » : le libellé commence par `VIR`, ou contient le numéro ou le nom d'un autre compte de l'utilisateur |
| `avantSoldeInitial` | Datée avant la date du solde initial du compte : importable, mais hors du solde |
| `cochee` | Proposée cochée : `RAPPROCHEE`, ou `NOUVELLE` et pas un virement |
| `categorieId` | « Autres dépenses » ou « Autres revenus », selon le type |
| `rapprochement` | Pour une ligne `RAPPROCHEE`, l'opération existante qu'elle complèterait : son id, sa date, son montant actuel, le nom de son libellé (à défaut de sa catégorie), et `recurrence` si une récurrence l'a créée. `null` sinon. |

Une ligne est rapprochée d'une opération du compte **sans identifiant bancaire** (saisie à la main ou créée par une récurrence), de même type, datée à 5 jours au plus d'écart, et de même montant ; pour une opération de récurrence, le montant peut s'écarter de 20 % au plus de celui de l'opération. Chaque opération n'est proposée qu'à une ligne : le même montant passe d'abord, puis la date la plus proche ([règle 8](../../explanation/import-releves-bancaires.md#8-rapprochement-avec-les-opérations-existantes)).

Erreurs :

| Statut | Message |
|---|---|
| **413** | « Le fichier dépasse 1 Mo. Exportez une période plus courte. » (refusé par le serveur avant lecture ; limite fixée par `MultipartConfig`, qui garde aussi le fichier en mémoire) |
| **422** | « Ce fichier n'est pas un relevé OFX lisible. » : fichier absent, vide, ou sans relevé de compte (`STMTRS`) |
| **422** | « Le fichier dépasse 1 Mo. Exportez une période plus courte. » |
| **422** | « Seuls les relevés en euros sont acceptés. » |
| **422** | « Ce fichier contient plusieurs comptes. Exportez un compte à la fois. » |
| **422** | « Ce relevé ne contient aucune opération. » |
| **422** | Compte choisi archivé |
| **404** | Compte introuvable ou d'un autre utilisateur |

## `POST /imports`

| Champ | Type | Obligatoire | Règle |
|---|---|---|---|
| `compteId` | id | Oui | Compte non archivé de l'utilisateur |
| `numeroBancaire` | texte | Non | Mémorisé sur le compte (« Reconnaître ce relevé la prochaine fois ») ; 50 caractères au plus |
| `lignes` | liste | Oui | 1 à 10 000 lignes |

Chaque ligne reprend les valeurs de l'analyse, avec le classement choisi :

| Champ | Type | Obligatoire | Règle |
|---|---|---|---|
| `identifiantBancaire` | texte | Oui | 255 caractères au plus |
| `date` | date | Oui | |
| `type` | `DEPENSE` ou `REVENU` | Oui | La catégorie doit être de ce type |
| `montant` | montant | Oui | Strictement positif |
| `libelleBancaire` | texte | Non | 255 caractères au plus |
| `categorieId` | id | Non* | Non archivée |
| `libelleId` | id | Non* | Non archivé. *Il faut une catégorie ou un libellé, comme pour la [saisie](operations.md). |
| `nouveauLibelle` | texte | Non | Libellé tapé qui n'existe pas encore, 100 caractères au plus. Il est créé avec l'import, une seule fois pour toutes les lignes qui le portent, avec la catégorie de la première ; s'il existe déjà (casse, accents et espaces ignorés), le libellé existant est repris. Exige `categorieId`, exclut `libelleId`. |
| `operationRapprocheeId` | id | Non | Opération proposée par l'analyse (`rapprochement.operationId`) : elle est complétée au lieu d'en créer une. `categorieId`, `libelleId` et `nouveauLibelle` sont alors ignorés. Absent sur une ligne `RAPPROCHEE` : le rapprochement est refusé, l'opération est créée. |

```json
{
  "compteId": 3,
  "numeroBancaire": "99999000011111111111",
  "lignes": [
    { "identifiantBancaire": "FAB0000000001", "date": "2026-09-02", "type": "DEPENSE",
      "montant": 60.33, "libelleBancaire": "SUPERMARCHE DU CENTRE 31/08 CARTE", "categorieId": 2 }
  ]
}
```

Tout est revérifié : compte, doublons, catégories, libellés et rapprochements. Une ligne dont l'identifiant est déjà sur le compte (ou en double dans la requête) est écartée et comptée dans `dejaPresentes`. Les périodes manquantes sont créées comme pour la saisie.

Rapprocher une opération lui donne l'identifiant et le libellé bancaires de la ligne, et le montant de la banque s'il diffère (récurrence) ; sa date, son libellé, sa catégorie et sa note ne changent pas.

Les nouveaux libellés sont créés dans la même transaction, une fois toutes les lignes vérifiées : si l'import échoue, aucun ne reste.

- **201** : `DtoResultatImport`, par exemple `{ "creees": 3, "dejaPresentes": 0, "rapprochees": 1, "dateMin": "2026-09-02", "dateMax": "2026-09-28" }`. `dateMin` et `dateMax` couvrent les opérations créées et rapprochées ; `null` si aucune.
- **400** : validation (aucune ligne, champ manquant…).
- **404** : compte, catégorie, libellé ou opération à rapprocher introuvable, d'un autre utilisateur ou (pour l'opération) d'un autre compte.
- **409** : numéro bancaire déjà pris par un autre compte de l'utilisateur, ou le même relevé importé au même moment.
- **422** : compte archivé, ou une ligne refusée : rien n'est créé. Le message nomme la ligne, par exemple « Ligne du 02/09/2026 de 60,33 € : la catégorie « Salaire » est réservée aux revenus. » Le libellé bancaire n'y figure pas, pour qu'il ne finisse pas dans les journaux du serveur. Autres refus d'une ligne : « choisissez un libellé existant ou un nouveau libellé, pas les deux. », « la catégorie d'un nouveau libellé est obligatoire. », « l'opération proposée au rapprochement ne lui correspond plus. Relancez l'analyse du fichier. » (modifiée ou rapprochée entre-temps).
