package com.mescomptes.backend.importation;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Une opération d'un relevé OFX (balise STMTTRN), telle que lue dans le fichier.
 *
 * @param rang         position dans le fichier, à partir de 1
 * @param fitid        identifiant de la banque (FITID), null s'il manque
 * @param date         date de comptabilisation (DTPOSTED), null si elle manque ou est illisible
 * @param montant      montant signé (TRNAMT) : négatif pour une dépense ; null s'il manque ou est illisible
 * @param nom          libellé de la banque (NAME), null s'il manque
 * @param memo         complément de libellé (MEMO), null s'il manque
 */
public record LigneOfx(int rang, String fitid, LocalDate date, BigDecimal montant, String nom, String memo) {
}
