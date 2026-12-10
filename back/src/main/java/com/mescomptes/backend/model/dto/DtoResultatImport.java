package com.mescomptes.backend.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

// Récapitulatif d'un import
@Data
@AllArgsConstructor
@NoArgsConstructor
public class DtoResultatImport {
    // Opérations créées
    private int creees;
    // Lignes écartées car déjà présentes sur le compte (importées entre l'analyse et l'enregistrement, ou en double)
    private int dejaPresentes;
    // Plage des opérations créées, pour ouvrir la période concernée ; null si aucune
    private LocalDate dateMin;
    private LocalDate dateMax;
}
