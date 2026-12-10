# Relevés OFX de test

Fichiers **fabriqués** pour les tests de `LecteurOfx` et de l'import : noms, numéros de compte, identifiants (`FAB…`) et montants sont inventés. Aucun relevé réel ne doit être ajouté ici.

| Fichier | Contenu |
|---|---|
| `ofx1-windows-1252.ofx` | OFX 1.0.2 en Windows-1252, fins de ligne CRLF, accents, 5 opérations dont un « VIR » |
| `ofx2-utf-8.ofx` | Les mêmes opérations en OFX 2 (XML, UTF-8), dates avec heure et fuseau |
| `sans-fitid.ofx` | Aucun `FITID`, dont deux lignes identiques le même jour |
| `memo.ofx` | `MEMO` plus long que `NAME`, et `MEMO` qui complète `NAME` |
| `chevauchement-1.ofx`, `chevauchement-2.ofx` | Deux relevés qui partagent deux opérations |
| `deux-comptes.ofx` | Deux comptes dans le même fichier |
| `dollars.ofx` | Relevé en dollars |
| `balises-melangees.ofx` | Minuscules, fermantes mélangées, fuseaux, virgule décimale, lignes sans date, sans montant lisible ou à 0 |
| `xxe.ofx` | XML avec une entité externe, qui ne doit pas être interprétée |
