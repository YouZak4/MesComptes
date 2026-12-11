-- Unicité des noms de catégories et de libellés sans tenir compte des accents.
--
-- Jusqu'ici, nom_normalise ignorait la casse et les espaces en trop, mais pas les accents :
-- « Equipement moto » (personnel) et « Équipement moto » (fourni) pouvaient coexister.
-- nom_normalise perd maintenant ses accents, comme Noms.normaliser côté Java : décomposition
-- NFD puis retrait des diacritiques combinants (U+0300 à U+036F).
--
-- Les doublons qui apparaissent sont fusionnés, sans rien perdre :
--   - un élément personnel qui double un élément fourni est fusionné dans le fourni ;
--   - deux éléments personnels d'un même utilisateur : le plus ancien (plus petit id) reste.
-- Les opérations, récurrences et libellés pointent vers l'élément gardé ; une opération garde
-- sa catégorie quand seul son libellé est fusionné. Si l'utilisateur avait masqué l'élément
-- fourni gardé, le masquage est retiré : ses opérations y sont maintenant rattachées.
-- Deux catégories de sens différents ne se fusionnent pas : la personnelle garde son nom,
-- complété par son numéro, par exemple « Epargne (21) ».

CREATE FUNCTION pg_temp.sans_accents(texte TEXT) RETURNS TEXT AS $$
    SELECT regexp_replace(normalize(texte, NFD), '[̀-ͯ]', '', 'g')
$$ LANGUAGE SQL IMMUTABLE;

-- Catégories -------------------------------------------------------------------------------------

CREATE TEMPORARY TABLE fusion_categorie AS
SELECT c.id AS ancien_id, cible.id AS nouvel_id, c.utilisateur_id
FROM categorie c
JOIN LATERAL (
    SELECT autre.id
    FROM categorie autre
    WHERE pg_temp.sans_accents(autre.nom_normalise) = pg_temp.sans_accents(c.nom_normalise)
      AND autre.type = c.type
      AND (autre.utilisateur_id IS NULL OR (autre.utilisateur_id = c.utilisateur_id AND autre.id < c.id))
    -- Le fourni d'abord, sinon le plus ancien
    ORDER BY autre.utilisateur_id NULLS FIRST, autre.id
    LIMIT 1
) cible ON TRUE
WHERE c.utilisateur_id IS NOT NULL;

UPDATE operation o SET categorie_id = f.nouvel_id FROM fusion_categorie f WHERE o.categorie_id = f.ancien_id;
UPDATE recurrence r SET categorie_id = f.nouvel_id FROM fusion_categorie f WHERE r.categorie_id = f.ancien_id;
UPDATE libelle l SET categorie_id = f.nouvel_id FROM fusion_categorie f WHERE l.categorie_id = f.ancien_id;
DELETE FROM masquage m USING fusion_categorie f
WHERE m.type_element = 'CATEGORIE' AND m.element_id = f.nouvel_id AND m.utilisateur_id = f.utilisateur_id;
DELETE FROM categorie c USING fusion_categorie f WHERE c.id = f.ancien_id;

-- Même nom qu'une fournie ou qu'une plus ancienne, mais de l'autre sens : la catégorie prend son numéro en suffixe
UPDATE categorie c
SET nom = left(c.nom, 50 - length(' (' || c.id || ')')) || ' (' || c.id || ')',
    nom_normalise = lower(left(c.nom, 50 - length(' (' || c.id || ')')) || ' (' || c.id || ')')
WHERE c.utilisateur_id IS NOT NULL
  AND EXISTS (
    SELECT 1 FROM categorie autre
    WHERE (autre.utilisateur_id IS NULL OR (autre.utilisateur_id = c.utilisateur_id AND autre.id < c.id))
      AND pg_temp.sans_accents(autre.nom_normalise) = pg_temp.sans_accents(c.nom_normalise));

UPDATE categorie SET nom_normalise = pg_temp.sans_accents(nom_normalise);

-- Libellés ---------------------------------------------------------------------------------------

CREATE TEMPORARY TABLE fusion_libelle AS
SELECT l.id AS ancien_id, cible.id AS nouvel_id, l.utilisateur_id
FROM libelle l
JOIN LATERAL (
    SELECT autre.id
    FROM libelle autre
    WHERE pg_temp.sans_accents(autre.nom_normalise) = pg_temp.sans_accents(l.nom_normalise)
      AND (autre.utilisateur_id IS NULL OR (autre.utilisateur_id = l.utilisateur_id AND autre.id < l.id))
    ORDER BY autre.utilisateur_id NULLS FIRST, autre.id
    LIMIT 1
) cible ON TRUE
WHERE l.utilisateur_id IS NOT NULL;

UPDATE operation o SET libelle_id = f.nouvel_id FROM fusion_libelle f WHERE o.libelle_id = f.ancien_id;
UPDATE recurrence r SET libelle_id = f.nouvel_id FROM fusion_libelle f WHERE r.libelle_id = f.ancien_id;
DELETE FROM masquage m USING fusion_libelle f
WHERE m.type_element = 'LIBELLE' AND m.element_id = f.nouvel_id AND m.utilisateur_id = f.utilisateur_id;
DELETE FROM libelle l USING fusion_libelle f WHERE l.id = f.ancien_id;

UPDATE libelle SET nom_normalise = pg_temp.sans_accents(nom_normalise);

DROP TABLE fusion_categorie;
DROP TABLE fusion_libelle;
DROP FUNCTION pg_temp.sans_accents(TEXT);
