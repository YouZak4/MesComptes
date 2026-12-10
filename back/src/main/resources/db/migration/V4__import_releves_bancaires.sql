-- Import des relevés bancaires OFX, lot 1 (docs/explanation/import-releves-bancaires.md).
--
-- Numéro bancaire du compte : reconnaît le compte d'un relevé (balise ACCTID). Facultatif,
-- unique par utilisateur ; plusieurs comptes sans numéro restent possibles (NULL distincts).
ALTER TABLE compte ADD COLUMN numero_bancaire VARCHAR(50);
ALTER TABLE compte ADD CONSTRAINT uk_compte_utilisateur_numero_bancaire UNIQUE (utilisateur_id, numero_bancaire);

-- Identifiant bancaire (FITID, ou empreinte s'il manque) : une ligne de relevé n'est importée
-- qu'une fois par compte. Libellé bancaire : texte de la banque, distinct de la note.
ALTER TABLE operation ADD COLUMN identifiant_bancaire VARCHAR(255);
ALTER TABLE operation ADD COLUMN libelle_bancaire     VARCHAR(255);
ALTER TABLE operation ADD CONSTRAINT uk_operation_compte_identifiant_bancaire UNIQUE (compte_id, identifiant_bancaire);
