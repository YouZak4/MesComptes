package com.mescomptes.backend.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Virement entre deux comptes de l'utilisateur : sa sortie sur le compte de départ et son entrée sur le compte d'arrivée.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class DtoVirement {
    private Long id;
    // Commun aux deux côtés
    private BigDecimal montant;
    private DtoOperation sortie;
    private DtoOperation entree;
}
