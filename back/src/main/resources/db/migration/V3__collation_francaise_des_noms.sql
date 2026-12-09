-- Tri des noms dans l'ordre alphabétique français, quelle que soit la collation de la base.
--
-- Les listes de comptes, de catégories et de libellés sont triées par nom (ORDER BY nom).
-- Sans collation sur la colonne, PostgreSQL suit celle de la base : en C.UTF-8 (Linux, CI),
-- « Prime » passait avant « Prêt auto », car « i » se range avant « é ». La collation ICU
-- fr-x-icu donne le même ordre partout, sous Windows comme sous Linux.
ALTER TABLE compte    ALTER COLUMN nom TYPE VARCHAR(255) COLLATE "fr-x-icu";
ALTER TABLE categorie ALTER COLUMN nom TYPE VARCHAR(50)  COLLATE "fr-x-icu";
ALTER TABLE libelle   ALTER COLUMN nom TYPE VARCHAR(255) COLLATE "fr-x-icu";
