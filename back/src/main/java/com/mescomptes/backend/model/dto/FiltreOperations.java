package com.mescomptes.backend.model.dto;

/**
 * Filtres facultatifs et combinables de la liste des opérations (paramètres de GET /operations).
 *
 * @param q          texte cherché dans la note, le libellé et le libellé bancaire
 * @param virements  true : seulement les côtés de virement
 */
public record FiltreOperations(Long periodeId, Long compteId, Long categorieId, Long libelleId, String q, Boolean virements) {
}
