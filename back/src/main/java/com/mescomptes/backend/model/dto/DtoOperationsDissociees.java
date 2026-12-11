package com.mescomptes.backend.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Les deux opérations ordinaires issues d'un virement dissocié.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class DtoOperationsDissociees {
    private DtoOperation depense;
    private DtoOperation revenu;
}
