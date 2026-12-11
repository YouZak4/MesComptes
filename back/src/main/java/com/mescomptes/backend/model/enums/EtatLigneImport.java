package com.mescomptes.backend.model.enums;

// État d'une ligne de relevé à l'analyse (écran de vérification)
public enum EtatLigneImport {
    // Absente du compte : proposée à l'import
    NOUVELLE,
    // Même identifiant bancaire déjà présent sur le compte, ou plus haut dans le fichier : non importable
    DEJA_IMPORTEE,
    // Correspond à une opération déjà saisie ou générée par une récurrence : la complète au lieu d'en créer une
    RAPPROCHEE,
    // Date ou montant manquant ou illisible : non importable
    ERREUR
}
