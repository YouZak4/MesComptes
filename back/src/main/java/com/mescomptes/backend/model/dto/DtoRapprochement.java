package com.mescomptes.backend.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

// Opération déjà sur le compte qu'une ligne du relevé viendrait compléter au lieu d'en créer une autre
@Data
@AllArgsConstructor
@NoArgsConstructor
public class DtoRapprochement {
    private Long operationId;
    private LocalDate date;
    // Montant actuel : s'il diffère de celui de la ligne (récurrence), celui de la banque le remplacera
    private BigDecimal montant;
    // Nom du libellé de l'opération, à défaut celui de sa catégorie
    private String nom;
    // Générée par une récurrence
    private boolean recurrence;
}
