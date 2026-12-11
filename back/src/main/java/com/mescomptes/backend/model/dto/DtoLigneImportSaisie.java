package com.mescomptes.backend.model.dto;

import com.mescomptes.backend.model.enums.TypeOperation;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

// Une ligne retenue sur l'écran de vérification, renvoyée telle que l'analyse l'a donnée avec le classement choisi
@Data
public class DtoLigneImportSaisie {
    @NotBlank(message = "L'identifiant bancaire de chaque ligne est obligatoire.")
    @Size(max = 255, message = "L'identifiant bancaire ne doit pas dépasser 255 caractères.")
    private String identifiantBancaire;
    @NotNull(message = "La date de chaque ligne est obligatoire.")
    private LocalDate date;
    // Sens lu dans le relevé : la catégorie doit être du même type
    @NotNull(message = "Le type de chaque ligne est obligatoire.")
    private TypeOperation type;
    @NotNull(message = "Le montant de chaque ligne est obligatoire.")
    @Positive(message = "Le montant de chaque ligne doit être positif ; le type donne le sens.")
    @DecimalMax(value = "9999999999.99", message = "Le montant est trop grand.")
    private BigDecimal montant;
    @Size(max = 255, message = "Le libellé bancaire ne doit pas dépasser 255 caractères.")
    private String libelleBancaire;
    // Vide : catégorie par défaut du libellé (l'un des deux est obligatoire, comme pour la saisie)
    private Long categorieId;
    private Long libelleId;
    // Libellé tapé qui n'existe pas encore : créé avec l'import, et avec la catégorie de la ligne. Exclusif de libelleId
    @Size(max = 100, message = "Le nom du libellé ne doit pas dépasser 100 caractères.")
    private String nouveauLibelle;
    // Opération existante à compléter au lieu d'en créer une (rapprochement proposé par l'analyse) ;
    // catégorie et libellés de la ligne sont alors ignorés
    private Long operationRapprocheeId;
}
