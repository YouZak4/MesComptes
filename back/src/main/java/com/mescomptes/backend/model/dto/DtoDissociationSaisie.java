package com.mescomptes.backend.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * Dissociation d'un virement : la sortie devient une dépense et l'entrée un revenu, dans les catégories choisies.
 */
@Data
public class DtoDissociationSaisie {
    @NotNull(message = "La catégorie de la dépense est obligatoire.")
    private Long categorieSortieId;
    @NotNull(message = "La catégorie du revenu est obligatoire.")
    private Long categorieEntreeId;
}
