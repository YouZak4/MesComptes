package com.mescomptes.backend.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * L'autre compte d'un virement, vu depuis l'un de ses côtés.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class DtoCompteLie {
    private Long id;
    private String nom;
}
