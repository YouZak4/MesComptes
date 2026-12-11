package com.mescomptes.backend.model.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;

/**
 * Modification d'un virement : son montant et ses deux comptes.
 * La date et la note se modifient côté par côté, par PUT /operations/{id}.
 */
@Data
public class DtoVirementModification {
    @NotNull(message = "Le compte de départ est obligatoire.")
    private Long compteDepartId;
    @NotNull(message = "Le compte d'arrivée est obligatoire.")
    private Long compteArriveeId;
    @NotNull(message = "Le montant est obligatoire.")
    @Positive(message = "Le montant doit être positif.")
    @DecimalMax(value = "9999999999.99", message = "Le montant est trop grand.")
    private BigDecimal montant;
}
