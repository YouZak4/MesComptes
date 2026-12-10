package com.mescomptes.backend.model.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

// Enregistrement des lignes retenues d'un relevé
@Data
public class DtoImportSaisie {
    @NotNull(message = "Le compte est obligatoire.")
    private Long compteId;
    // Renseigné : ce numéro est mémorisé sur le compte (« Reconnaître ce relevé la prochaine fois »)
    @Size(max = 50, message = "Le numéro bancaire ne doit pas dépasser 50 caractères.")
    private String numeroBancaire;
    @NotEmpty(message = "Aucune opération à importer.")
    @Size(max = 10000, message = "Un import ne peut pas dépasser 10 000 opérations.")
    private List<@Valid @NotNull(message = "Ligne vide.") DtoLigneImportSaisie> lignes;
}
