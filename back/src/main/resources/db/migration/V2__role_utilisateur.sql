-- Rôle donné à chaque utilisateur à la validation de son inscription (AuthService).
--
-- V1 crée la table role sans la remplir : sur une base neuve, valider une inscription échouait
-- faute de ROLE_UTILISATEUR. Les bases créées avant l'ADR 0008 ont déjà ce rôle, d'où le
-- ON CONFLICT qui laisse la ligne existante en place.
INSERT INTO role (nom)
VALUES ('ROLE_UTILISATEUR')
ON CONFLICT ON CONSTRAINT uk_role_nom DO NOTHING;
