# 0009 – Les relevés s'importent au format OFX, par un lecteur unique et tolérant

- **Date :** 2026-12-09
- **Statut :** Accepté

## Contexte

L'import de relevés bancaires doit éviter la saisie à la main lors d'un rattrapage ou d'une arrivée tardive ([conception de l'import](../explanation/import-releves-bancaires.md)). Les banques françaises proposent plusieurs formats d'export : CSV, Excel, QIF, OFX (souvent en plusieurs variantes : « Money 2003 et suivants », « Quicken 2000 »…) et parfois des formats propres (CMI / CyberGestion).

Le CSV et l'Excel n'ont pas de structure commune : chaque banque choisit ses colonnes, son séparateur, son format de date et son sens des montants. Ils n'ont pas non plus d'identifiant d'opération, ce qui rend les doublons difficiles à repérer. Le QIF est ancien, sans identifiant ni numéro de compte, avec des dates ambiguës (jour et mois inversés selon les logiciels).

L'OFX est une norme publique, suivie par les banques qui le proposent. Un relevé OFX donne le numéro du compte (`ACCTID`), un identifiant unique par opération (`FITID`), un montant signé et des dates sans ambiguïté. Il existe en deux versions : OFX 1.x en texte proche du SGML (balises fermantes facultatives) et OFX 2.x en XML. Les banques s'en écartent sur des détails : encodage, balises facultatives comme `MEMO`, format de date, balises mal fermées. Un relevé réel examiné le 2026-12-09 (OFX 1.0.2) a confirmé ces points et montré que `NAME` y est coupé à 32 caractères.

## Décision

MesComptes importe les relevés au format **OFX**, versions 1.x et 2.x, par **un seul lecteur générique et tolérant**, sans code propre à une banque.

- Le lecteur accepte les écarts courants à la norme (balises non fermées, encodage Windows-1252 ou UTF-8, dates avec heure et fuseau, virgule décimale) plutôt que de refuser le fichier.
- Les règles générales (prendre `MEMO` s'il complète `NAME`, dater par `DTPOSTED`, empreinte de secours sans `FITID`) remplacent les cas particuliers.
- Un écran de vérification précède tout enregistrement et rattrape ce que le lecteur aurait mal compris.
- Un traitement propre à une banque ne s'ajoute qu'en dernier recours, quand un relevé réel l'exige et qu'aucune règle générale ne suffit ; il fera alors l'objet d'un nouvel ADR.
- Le CSV, avec un réglage des colonnes par l'utilisateur, viendra plus tard comme solution de secours pour les banques sans OFX. QIF, Excel et CMI ne sont pas pris en charge.

Le lecteur est écrit dans le projet plutôt que repris d'une bibliothèque : la partie utile de la norme (en-tête, `BANKACCTFROM`, `STMTTRN`, `LEDGERBAL`) est petite, et les bibliothèques Java connues (OFX4J notamment) ne sont plus guère maintenues. Ce choix sera confirmé au début du lot 1.

## Conséquences

- Un seul lecteur à écrire, à tester et à maintenir, quelle que soit la banque.
- Les doublons se détectent de façon fiable par `FITID`, et le compte se retrouve par `ACCTID`.
- Le libellé bancaire peut être tronqué : la catégorie et le libellé MesComptes restent à choisir ou à proposer, et la vraie date d'un paiement par carte peut manquer.
- Les utilisateurs dont la banque ne fournit pas d'OFX attendront l'import CSV.
- La robustesse dépend des jeux de tests : chaque relevé réel qui pose problème devient un fichier de test anonymisé (données inventées, même structure) avant d'être corrigé.
- Le lecteur XML doit être configuré contre les entités externes (XXE).
