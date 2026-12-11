package com.mescomptes.backend.model.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Création d'un virement entre deux comptes de l'utilisateur. Les deux côtés prennent la date et la note saisies.
 */
@Data
public class DtoVirementSaisie {
    @NotNull(message = "Le compte de départ est obligatoire.")
    private Long compteDepartId;
    @NotNull(message = "Le compte d'arrivée est obligatoire.")
    private Long compteArriveeId;
    // Arrondi au centime à l'enregistrement
    @NotNull(message = "Le montant est obligatoire.")
    @Positive(message = "Le montant doit être positif.")
    @DecimalMax(value = "9999999999.99", message = "Le montant est trop grand.")
    private BigDecimal montant;
    // Vide : aujourd'hui
    private LocalDate date;
    @Size(max = 255, message = "La note ne doit pas dépasser 255 caractères.")
    private String note;
}
