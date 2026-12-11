package com.mescomptes.backend.model.dto;

import com.mescomptes.backend.model.enums.TypeOperation;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class DtoOperation {
    private Long id;
    private Long compteId;
    private LocalDate date;
    private TypeOperation type;
    // Toujours positif : le type donne le sens
    private BigDecimal montant;
    private Long categorieId;
    private Long libelleId;
    private String note;
    // Renseigné si l'opération a été générée par une récurrence
    private Long recurrenceId;
    // Texte de la banque, si l'opération vient d'un relevé importé
    private String libelleBancaire;
    // Renseignés si l'opération est un côté de virement : le virement, et l'autre compte (« Vers … » ou « Depuis … »)
    private Long virementId;
    private DtoCompteLie compteLie;
}
