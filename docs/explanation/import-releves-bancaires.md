---
derniere_relecture: 2026-12-11
---

# Import de relevés bancaires (OFX)

Cette page cadre l'import des relevés bancaires avant tout développement : le besoin, le périmètre, les parcours, les règles métier, le découpage en lots et les critères de réussite. Les choix techniques structurants sont dans les ADR [0009](../adr/0009-import-des-releves-au-format-ofx.md) et [0010](../adr/0010-fichier-importe-non-conserve.md). Le reste de l'application est décrit dans la [conception](conception-mescomptes.md).

**Statut : validée le 2026-12-09.** Les choix faits sur les questions de départ sont résumés dans [Décisions](#décisions).

## Besoin

Saisir chaque opération à la main reste la principale contrainte de MesComptes. Deux situations la rendent pénible :

- **le rattrapage** : après une ou deux semaines sans saisie, il faut retrouver chaque dépense sur le site de la banque ;
- **l'arrivée tardive** : un utilisateur qui commence en cours d'année veut reprendre ses derniers mois sans les ressaisir.

Toutes les banques françaises permettent de télécharger un relevé d'opérations. L'import lit ce fichier, montre ce qu'il contient, et crée les opérations que l'utilisateur a vérifiées.

## Périmètre

| Inclus | Exclu |
|---|---|
| Fichiers OFX 1.x (texte SGML) et OFX 2.x (XML), extension `.ofx` ou `.qfx` | CSV : prévu plus tard comme solution de secours (lot 4) |
| Relevés de compte courant et de livret (`BANKMSGSRSV1`) | QIF, CMI (CyberGestion), Excel |
| Rattachement du relevé à un compte de l'utilisateur | Connexion directe à la banque (agrégation DSP2) |
| Écran de vérification avant enregistrement | Relevés de carte à débit différé (`CREDITCARDMSGSRSV1`) : à étudier au lot 4 |
| Détection des opérations déjà présentes | Devises autres que l'euro |
| Proposition de libellé et de catégorie (lot 3) | Virements entre comptes, absents de la V1 (voir [règle 9](#9-virements-entre-ses-propres-comptes)) |

Le fichier importé n'est jamais conservé ([ADR 0010](../adr/0010-fichier-importe-non-conserve.md)).

## Ce que contient un relevé OFX

L'OFX est une norme : la structure est la même d'une banque à l'autre, seuls des détails changent. Un fichier réel (OFX 1.0.2, Windows-1252, 73 opérations sur un mois) a servi à écrire cette page. Ce qu'on y lit, et ce que l'import en fait :

| Balise OFX | Exemple | Utilisation |
|---|---|---|
| `ACCTID` (dans `BANKACCTFROM`) | numéro du compte | Retrouver le compte de l'utilisateur |
| `CURDEF` | `EUR` | Refuser une autre devise |
| `DTSTART`, `DTEND` | `20260825000000` | Afficher la plage couverte |
| `STMTTRN` | une opération | Une ligne de l'écran de vérification |
| `TRNAMT` | `-60.33` | Montant (valeur absolue) et sens (signe) |
| `DTPOSTED` | `20260825` | Date de l'opération (date de comptabilisation) |
| `DTUSER` | `20260825` | Non utilisé (voir [règle 4](#4-date)) |
| `FITID` | `AB12CD34EF` | Identifiant unique, pour les doublons |
| `NAME` | `SUPERMARCHE EXEMPLE VILLE SU 21/0` | Libellé bancaire, **coupé à 32 caractères** |
| `MEMO` | absent dans ce fichier | Complète `NAME` quand la banque le fournit |
| `TRNTYPE` | `DEBIT`, `CREDIT` | Affichage seulement : le signe de `TRNAMT` fait foi |
| `LEDGERBAL` | solde en fin de relevé | Contrôle du solde après import (lot 2) |

Observations sur ce fichier, qui guident les règles :

- `DTUSER` existe mais vaut toujours `DTPOSTED`. La vraie date d'un paiement par carte n'apparaît que dans le libellé (« … 21/08 CARTE »), à la manière de cette banque.
- Le libellé du CSV de la même banque est complet (« … 21/08 CARTE X258 »), celui de l'OFX est tronqué : l'OFX reste préférable pour ses identifiants, ses dates et son montant signé.
- Les `FITID` sont tous différents et **stables** : trois exports de la même période, faits le 2026-12-09 et deux fois le 2026-12-10, donnent les mêmes 73 identifiants. Seuls `DTSERVER` et `TRNUID` (date de l'export) changent.

Ce qui peut varier d'une banque à l'autre, et que le lecteur doit accepter : la version (1.x ou 2.x), l'encodage (Windows-1252 ou UTF-8), les balises fermantes absentes en OFX 1, les dates avec heure et fuseau (`20260825120000[+1:CET]`), la présence de `MEMO`, une virgule comme séparateur décimal.

## Parcours utilisateur

```mermaid
flowchart TD
    A[Opérations ou Réglages › Comptes : « Importer un relevé »] --> B[Choisir le fichier .ofx]
    B --> C{Fichier lisible ?}
    C -- non --> E[Message clair, rien n'est créé]
    C -- oui --> D{Compte reconnu par son numéro ?}
    D -- oui --> F[Compte présélectionné]
    D -- non --> G[L'utilisateur choisit le compte, numéro mémorisé s'il le veut]
    F --> H[Écran de vérification]
    G --> H
    H --> I[Ajuster libellés, catégories, décocher des lignes]
    I --> J[« Importer N opérations »]
    J --> K[Récapitulatif : créées, ignorées, rapprochées]
```

1. **Point d'entrée** : un bouton « Importer un relevé » sur l'écran Opérations, et dans Réglages pour chaque compte.
2. **Dépôt** : l'utilisateur choisit un fichier, ou le glisse dans la zone prévue. Le fichier est envoyé au back, lu en mémoire, puis oublié.
3. **Compte** : s'il est reconnu par son numéro, il est présélectionné. Sinon l'utilisateur le choisit, et une case « Reconnaître ce relevé la prochaine fois » mémorise le numéro sur le compte.
4. **Vérification** : un tableau d'une ligne par opération (voir [Écran de vérification](#écran-de-vérification)).
5. **Validation** : un seul bouton crée toutes les lignes cochées, en une fois. Si une ligne est refusée, aucune n'est créée et l'erreur est affichée sur la ligne.
6. **Récapitulatif** : nombre d'opérations créées, déjà présentes, rapprochées, ignorées ; lien vers la période concernée.

### Cas d'erreur

| Situation | Réponse |
|---|---|
| Fichier vide, illisible ou qui n'est pas un relevé OFX | « Ce fichier n'est pas un relevé OFX lisible. » ; rien n'est créé |
| Fichier trop gros (plus de 1 Mo, soit plusieurs années d'opérations) | « Le fichier dépasse 1 Mo. Exportez une période plus courte. » |
| Devise autre que l'euro | « Seuls les relevés en euros sont acceptés. » |
| Fichier qui contient plusieurs comptes | « Ce fichier contient plusieurs comptes. Exportez un compte à la fois. » |
| Aucune opération dans le relevé | « Ce relevé ne contient aucune opération. » |
| Toutes les opérations déjà présentes | L'écran s'affiche, toutes les lignes « Déjà importée », bouton désactivé |
| Compte archivé choisi | Refusé, comme pour la saisie |
| Compte d'un autre utilisateur (appel forgé) | 404, comme partout ([ADR 0002](../adr/0002-404-pour-les-donnees-d-un-autre-utilisateur.md)) |

## Écran de vérification

L'écran est le filet de sécurité : rien n'est enregistré avant que l'utilisateur l'ait vu.

- **En-tête** : compte, plage du relevé, nombre de lignes, total des dépenses et des revenus cochés.
- **Une ligne par opération** : case à cocher, date, libellé bancaire complet, montant coloré selon le sens, libellé MesComptes (autocomplétion de la saisie rapide), catégorie, et un badge d'état :
  - **Nouvelle** : cochée par défaut ;
  - **Déjà importée** : même identifiant déjà présent, décochée et grisée ;
  - **Rapprochée** : correspond à une opération déjà saisie ou générée par une récurrence, qui sera complétée au lieu d'être dupliquée ; cochée par défaut, l'opération existante est rappelée sous la ligne, avec un bouton « Créer une autre opération » pour refuser ;
  - **Virement ?** : ressemble à un virement entre comptes (voir [règle 9](#9-virements-entre-ses-propres-comptes)).
- **Actions groupées** : sélectionner plusieurs lignes et leur appliquer un libellé ou une catégorie.
- **Filtres** : « À compléter » (lignes encore en catégorie « Autres »), « Tout ».
- Le visuel suit la [charte « Sapin »](../reference/visuel/charte-graphique.md).

## Règles métier

### 1. Formats et lecture

- OFX 1.x et 2.x sont acceptés ; la version se lit dans l'en-tête (`OFXHEADER:100` ou `<?OFX …?>`).
- L'encodage vient de l'en-tête (`CHARSET:1252`, `encoding="UTF-8"`) ; à défaut, Windows-1252.
- Le lecteur est **tolérant** : balises non fermées, espaces, majuscules et minuscules dans les noms de balises, dates avec ou sans heure ni fuseau, virgule ou point décimal.
- Une opération à laquelle il manque la date ou le montant est signalée en erreur sur sa ligne et ne peut pas être importée ; les autres lignes restent importables.

### 2. Rattachement au compte

- Un compte reçoit un champ facultatif **numéro bancaire**, renseigné à la main dans Réglages ou mémorisé lors d'un import.
- Si l'`ACCTID` du relevé correspond au numéro d'un compte non archivé de l'utilisateur, ce compte est présélectionné. Sinon, l'utilisateur choisit.
- Deux comptes d'un même utilisateur ne peuvent pas avoir le même numéro bancaire.
- Un import porte sur **un seul compte**. Un fichier qui en contient plusieurs (plusieurs `STMTRS`) est refusé : l'utilisateur exporte un fichier par compte depuis sa banque.

### 3. Montant et sens

- Montant de l'opération = valeur absolue de `TRNAMT`, arrondie au centime. Un montant nul est ignoré.
- Négatif = dépense, positif = revenu. `TRNTYPE` n'est pas utilisé pour décider.
- La catégorie choisie doit avoir le type qui correspond au sens : une ligne négative ne peut pas recevoir « Salaire ». Les remboursements (positifs) vont dans une catégorie de revenu, comme « Remboursements ».

### 4. Date

- Date de l'opération = `DTPOSTED`, la date à laquelle la banque a comptabilisé l'opération. Seule la partie date compte.
- `DTUSER` n'est pas utilisé, et la date d'achat écrite dans le libellé (« 21/08 CARTE ») n'est pas lue : elle dépend de chaque banque. Un achat par carte du 21/08 comptabilisé le 25/08 est donc daté du 25/08, et un achat fait juste avant la fin d'une période peut tomber dans la suivante. C'est aussi la date du relevé de la banque, ce qui facilite la comparaison des soldes.
- La période se déduit de la date ([ADR 0001](../adr/0001-periode-deduite-de-la-date.md)) ; les périodes manquantes sont créées comme pour la saisie.

### 5. Libellé bancaire

- Le libellé bancaire = `NAME`, complété par `MEMO` quand celui-ci est plus long ou apporte du texte absent de `NAME`. Les espaces multiples sont réduits.
- Il est conservé sur l'opération dans un nouveau champ **libellé bancaire** (255 caractères), affiché dans la liste des opérations et cherché par le filtre texte. La note reste à l'utilisateur.

### 6. Catégorie et libellé MesComptes

- La catégorie est obligatoire, le libellé facultatif, comme pour la saisie.
- Lot 1 : chaque ligne part avec « Autres dépenses » ou « Autres revenus » selon son sens ; l'utilisateur corrige ligne par ligne ou en lot.
- Un libellé tapé qui n'existe pas encore est créé par l'import lui-même, avec la catégorie de sa ligne. S'il existe déjà sous une autre écriture (majuscules, accents, espaces), le libellé existant est repris.
- Lot 3 : l'application propose, dans cet ordre :
  1. une **règle mémorisée** par l'utilisateur (« un libellé bancaire qui contient AUCHAN → libellé Supermarché ») ;
  2. un libellé dont le nom apparaît dans le libellé bancaire (« NETFLIX » → Netflix) ;
  3. à défaut, « Autres dépenses » ou « Autres revenus ».
- Lot 3 : quand l'utilisateur change le libellé d'une ligne, l'écran propose « Toujours classer ainsi les opérations qui contiennent … », avec un motif prérempli et modifiable. Les règles se gèrent ensuite dans Réglages.
- La proposition est toujours visible et modifiable avant import ; rien n'est classé en silence.

### 7. Doublons

- Une opération importée garde l'**identifiant bancaire** (`FITID`) de sa ligne. Un même identifiant ne peut exister qu'une fois par compte.
- Une ligne dont l'identifiant existe déjà sur le compte est « Déjà importée » : on peut importer deux fois le même mois, ou deux relevés qui se chevauchent, sans créer de doublon.
- Sans `FITID` dans le fichier, l'identifiant est remplacé par une empreinte calculée sur la date, le montant signé et le libellé bancaire. Deux lignes identiques le même jour (deux cafés à 2 €) sont alors distinguées par leur ordre dans le fichier.
- Les doublons sont revérifiés au moment de l'enregistrement, pas seulement à l'analyse.

### 8. Rapprochement avec les opérations existantes

Les récurrences créent déjà le loyer, le salaire ou les abonnements, et l'utilisateur a pu saisir certaines dépenses à la main. Les importer à nouveau les compterait deux fois.

- Une ligne est rapprochée d'une opération existante **sans identifiant bancaire**, sur le même compte, de même sens, datée à 5 jours au plus d'écart, et de même montant. Exemple : un loyer créé par sa récurrence le 05/09 et prélevé par la banque le 08/09 est rapproché.
- Une opération **créée par une récurrence** est aussi rapprochée si son montant s'écarte de 20 % au plus de celui de la banque : un salaire ou une allocation varie d'un mois à l'autre (114,02 € prévus, 109,23 € versés). Une opération saisie à la main doit avoir le même montant : deux dépenses de montants voisins sont souvent deux dépenses différentes.
- Chaque opération n'est rapprochée que d'une ligne, et chaque ligne d'une opération. Le même montant passe d'abord, puis la date la plus proche.
- Un écart plus large confondrait des dépenses différentes de même montant (deux pleins à 60 € à une semaine d'intervalle) ; un écart plus court laisserait passer les prélèvements décalés par un week-end ou un jour férié.
- Rapprocher = l'opération existante reçoit l'identifiant et le libellé bancaires, et le montant de la banque s'il diffère ; sa date, son libellé, sa catégorie et sa note ne changent pas. Aucune opération n'est créée. La récurrence elle-même n'est pas modifiée.
- L'utilisateur peut refuser un rapprochement : la ligne est alors créée comme une nouvelle opération, avec sa catégorie et son libellé.
- À l'enregistrement, le rapprochement est revérifié : une opération modifiée ou rapprochée entre-temps fait refuser l'import, qui est à relancer.

### 9. Virements entre ses propres comptes

Les virements entre comptes ne sont pas dans la V1. Un relevé en contient pourtant (vers un livret, depuis un autre compte de l'utilisateur). Importés comme une dépense et un revenu ordinaires, ils gonfleraient les totaux du tableau de bord.

- La ligne reçoit le badge « Virement ? » quand son libellé bancaire contient le numéro bancaire ou le nom d'un autre compte de l'utilisateur, ou commence par « VIR ».
- Une ligne « Virement ? » est **décochée par défaut** : elle n'est pas importée, sauf si l'utilisateur la coche pour l'importer comme une dépense ou un revenu ordinaire.
- Le vrai traitement (un virement qui débite un compte et crédite l'autre, hors des totaux) viendra avec les virements entre comptes. Il est cadré dans [Virements entre ses propres comptes](virements-entre-comptes.md#8-import-dun-relevé), dont la règle 8 remplacera celle-ci au lot C.

### 10. Solde du compte

- Une ligne datée avant la date du solde initial du compte est importable mais ne compte pas dans le solde ; l'écran l'indique.
- Lot 2 : pour l'arrivée tardive, quand des lignes sont antérieures à la date du solde initial, l'écran propose (sans l'imposer) de reculer cette date au début du relevé et de recalculer le solde initial à partir du `LEDGERBAL` : solde initial = solde de la banque − revenus + dépenses du compte entre la nouvelle date et la date du `LEDGERBAL`, lignes importées comprises.
- Lot 2 : après import, si le relevé fournit `LEDGERBAL`, le récapitulatif compare le solde de la banque et celui de l'application à la même date et affiche l'écart.

### 11. Enregistrement

- Tout ou rien : les lignes cochées sont créées ou rapprochées, et les nouveaux libellés créés, dans une seule transaction. Si une ligne est refusée, rien ne reste, pas même un libellé.
- Une opération importée est ensuite une opération comme les autres : modifiable et supprimable. La supprimer libère son identifiant, elle pourra être réimportée.
- Un import entier ne s'annule pas d'un coup : aucune trace des imports n'est gardée. Une opération importée par erreur se supprime comme les autres. À revoir si le besoin apparaît.

### 12. Données personnelles

- Le fichier est lu en mémoire et n'est ni écrit sur disque ni journalisé ([ADR 0010](../adr/0010-fichier-importe-non-conserve.md)).
- Le résultat de l'analyse n'est pas gardé par le back : le front le garde le temps de la vérification et renvoie les lignes retenues à la validation.
- Les libellés bancaires contiennent des noms de tiers (« VIR INST … ») : ils sont stockés comme les notes, visibles du seul propriétaire, et jamais écrits dans les journaux du serveur.
- Les fichiers réels ne sont jamais commités. Les jeux de tests sont des fichiers **fabriqués** à partir de la structure de vrais relevés, avec des noms, numéros et montants inventés.

## Impact technique prévu

Indicatif : la référence ([objets du back](../reference/back/objets-back.md), [API](../reference/api/README.md), [front](../reference/front/architecture-front.md)) sera mise à jour avec le code, lot par lot.

**Base de données** (migrations Flyway, [marche à suivre](../how-to/back/ecrire-une-migration-flyway.md)) :

| Lot | Changement |
|---|---|
| 1 | `compte.numero_bancaire` (facultatif), unique par utilisateur : `uk_compte_utilisateur_numero_bancaire` |
| 1 | `operation.identifiant_bancaire` et `operation.libelle_bancaire` (facultatifs), unique `(compte_id, identifiant_bancaire)` : `uk_operation_compte_identifiant_bancaire` |
| 3 | table `regle_import` : utilisateur, motif, libellé, catégorie |

**API** (sous `/api`, JWT, données de l'utilisateur seulement) :

| Route | Rôle |
|---|---|
| `POST /imports/analyse` | Reçoit le fichier (multipart) et un `compteId` facultatif ; renvoie le compte reconnu et les lignes avec leur état et leurs propositions. N'écrit rien. |
| `POST /imports` | Reçoit le compte et les lignes retenues (identifiant, date, montant, libellé bancaire, catégorie, libellé, rapprochement) ; crée ou rapproche en une transaction ; renvoie le récapitulatif. |
| `GET/POST/PUT/DELETE /regles-import` | Lot 3 : gestion des règles de classement |

**Back** : un paquet `importation` (`import` est un mot réservé en Java) avec le lecteur `LecteurOfx`, sans dépendance à Spring et testé seul sur des fichiers de test, et un `ImportService` dans `service/`. Le lecteur produit des lignes brutes ; les règles métier (doublons, rapprochement, propositions) restent dans le service. Le lecteur n'est pas un parseur XML : un seul lecteur de balises tolérant sert pour l'OFX 1 et l'OFX 2, et n'interprète ni DTD ni entité, ce qui écarte le XXE par construction. Routes livrées au lot 1 : [référence de l'API](../reference/api/imports.md).

**Front** : un écran `ImportView.vue`, un service `importService.ts`, un composant de ligne. Les libellés bancaires s'affichent en texte, jamais par `v-html`.

**Sécurité** : taille maximale du fichier ; analyse XML sans DTD ni entités externes (XXE) ; longueur bornée de chaque champ lu ; compte vérifié par `utilisateurId` (404) à l'analyse comme à l'enregistrement ; doublons et types de catégorie revérifiés à l'enregistrement, sans faire confiance au front.

## Découpage en lots

Chaque lot est une branche `feat/…`, livrable seule, avec ses tests et sa campagne.

| Lot | Contenu | Valeur pour l'utilisateur |
|---|---|---|
| 1. Import OFX | Lecteur OFX 1 et 2, rattachement au compte, écran de vérification, doublons par identifiant, catégorie choisie à la main ou en lot, enregistrement | Rattraper un mois en quelques minutes au lieu d'une heure |
| 2. Rapprochement | Rapprochement avec les opérations saisies et récurrentes (livré avec les correctifs du lot 1), contrôle du solde, recul de la date du solde initial | Importer sans doubler le loyer ni le salaire |
| 3. Propositions | Règles mémorisées, recherche du libellé dans le texte bancaire, écran des règles | Un relevé du mois classé presque tout seul |
| 4. Plus tard | CSV avec choix des colonnes, relevés de carte à débit différé | Banques ou comptes sans OFX |

## Critères de réussite

Un lot est terminé quand ses critères sont vérifiés dans la campagne de tests de sa branche.

### Lot 1

1. Un relevé OFX 1 (Windows-1252) et un relevé OFX 2 (XML, UTF-8) contenant les mêmes opérations donnent le même écran de vérification, accents compris.
2. Un relevé dont le numéro est mémorisé présélectionne le bon compte ; sinon l'utilisateur choisit et peut mémoriser le numéro.
3. Importer deux fois le même fichier ne crée aucune opération la seconde fois : toutes les lignes sont « Déjà importée ».
4. Deux relevés qui se chevauchent d'une semaine : seules les opérations nouvelles sont créées.
5. Les montants, dates et sens des opérations créées correspondent au relevé ; les totaux du tableau de bord changent d'autant.
6. Une ligne en catégorie de mauvais type est refusée et rien n'est créé.
7. Un fichier texte quelconque, un fichier vide, un relevé en dollars, un relevé à deux comptes et un fichier de 2 Mo sont refusés avec leur message.
8. Une ligne « VIR » vers un autre compte de l'utilisateur est décochée par défaut.
9. La date des opérations créées est celle de `DTPOSTED`.
10. Un `compteId` d'un autre utilisateur répond 404 à l'analyse et à l'enregistrement.
11. Un fichier OFX 2 contenant une entité externe (XXE) n'est pas interprété.
12. Aucun fichier ni libellé bancaire n'apparaît sur le disque ou dans les journaux du serveur après un import.

### Lot 2

1. Un loyer créé par une récurrence le 05 et prélevé le 08 est « Rapprochée » ; prélevé le 11, il est « Nouvelle ».
2. Un loyer rapproché : après import, il n'existe qu'une opération, avec son identifiant bancaire.
3. Refuser le rapprochement crée une seconde opération.
4. Une allocation créée par une récurrence à 114,02 € et versée 109,23 € est rapprochée, et passe à 109,23 € ; une saisie à la main de montant différent ne l'est pas.
5. Des lignes antérieures à la date du solde initial déclenchent la proposition de recul ; acceptée, le solde de l'application égale celui de la banque.
6. Le récapitulatif affiche le solde de la banque, celui de l'application et l'écart.

### Lot 3

1. Après avoir classé « AUCHAN » en Supermarché avec mémorisation, le relevé suivant propose Supermarché sur toutes les lignes AUCHAN.
2. Une proposition se modifie avant import, et une règle se supprime dans Réglages.

### Jeux de tests à fabriquer

À placer dans `back/src/test/resources/ofx/`, avec des données inventées : OFX 1 en Windows-1252 avec accents ; le même en OFX 2 UTF-8 ; un relevé sans `FITID` ; un relevé avec `MEMO` plus long que `NAME` ; deux relevés qui se chevauchent ; un relevé à deux comptes ; des dates avec heure et fuseau ; des balises fermées et non fermées mélangées ; un fichier XML avec entité externe.

## Décisions

Questions de départ tranchées par Romain le 2026-12-09.

| # | Question | Décision |
|---|---|---|
| 1 | Virements vers ou depuis ses propres comptes ([règle 9](#9-virements-entre-ses-propres-comptes)) | Badge « Virement ? » et ligne décochée par défaut ; le vrai traitement viendra avec les virements |
| 2 | Où garder le libellé bancaire ([règle 5](#5-libellé-bancaire)) | Nouveau champ « libellé bancaire », la note reste à l'utilisateur |
| 3 | Date des paiements par carte ([règle 4](#4-date)) | `DTPOSTED`, date de comptabilisation par la banque |
| 4 | Recalcul du solde initial à partir du relevé ([règle 10](#10-solde-du-compte)) | Oui, proposé et non imposé, au lot 2 |
| 5 | Annuler un import entier ([règle 11](#11-enregistrement)) | Non, pas pour le moment |
| 6 | Écart de date du rapprochement ([règle 8](#8-rapprochement-avec-les-opérations-existantes)) | 5 jours |
| 7 | Fichier à plusieurs comptes ([règle 2](#2-rattachement-au-compte)) | Un import par compte ; un fichier à plusieurs comptes est refusé |

Décidé par Romain le 2026-12-11, après le test sur ses vrais relevés : une opération de récurrence est rapprochée à 20 % de montant près, et prend le montant de la banque ([règle 8](#8-rapprochement-avec-les-opérations-existantes)).

Vérifié le 2026-12-10 : les `FITID` de sa banque sont stables d'un export à l'autre (voir [Ce que contient un relevé OFX](#ce-que-contient-un-relevé-ofx)).
