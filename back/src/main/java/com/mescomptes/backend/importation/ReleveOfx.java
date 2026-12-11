package com.mescomptes.backend.importation;

import java.time.LocalDate;
import java.util.List;

/**
 * Contenu utile d'un relevé OFX, tel que lu dans le fichier, sans aucune règle métier.
 *
 * @param numeroCompte numéro du compte à la banque (ACCTID), null s'il manque
 * @param devise       devise du relevé (CURDEF), null si elle manque
 * @param dateDebut    début de la plage couverte (DTSTART), null si elle manque ou est illisible
 * @param dateFin      fin de la plage couverte (DTEND), null si elle manque ou est illisible
 * @param lignes       opérations, dans l'ordre du fichier
 */
public record ReleveOfx(String numeroCompte, String devise, LocalDate dateDebut, LocalDate dateFin, List<LigneOfx> lignes) {
}
