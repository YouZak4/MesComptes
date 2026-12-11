package com.mescomptes.backend.service;

import com.mescomptes.backend.model.entities.Operation;
import com.mescomptes.backend.model.enums.TypeOperation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rapprochement d'une ligne de relevé avec une opération déjà sur le compte (règle 8 de
 * docs/explanation/import-releves-bancaires.md) : opération saisie à la main ou générée par une récurrence,
 * sans identifiant bancaire, de même sens, datée à {@value #ECART_JOURS} jours au plus de la ligne, et
 * <ul>
 *     <li>de même montant ;</li>
 *     <li>ou, pour une opération de récurrence, d'un montant à {@code 20 %} au plus (salaire, allocation qui varient) :
 *     le montant de la banque la corrige.</li>
 * </ul>
 */
public final class RapprochementImport {

    public static final int ECART_JOURS = 5;
    private static final BigDecimal TOLERANCE_RECURRENCE = new BigDecimal("0.20");

    private RapprochementImport() {
    }

    // Une ligne du relevé à rapprocher, repérée par sa position
    public record Ligne(int index, LocalDate date, TypeOperation type, BigDecimal montant) {
    }

    /**
     * Vrai si l'opération peut être rapprochée de cette ligne.
     */
    public static boolean correspond(LocalDate date, TypeOperation type, BigDecimal montant, Operation operation) {
        if (operation.getIdentifiantBancaire() != null || operation.getType() != type) return false;
        if (Math.abs(ChronoUnit.DAYS.between(operation.getDate(), date)) > ECART_JOURS) return false;
        BigDecimal ecart = montant.subtract(operation.getMontant()).abs();
        if (ecart.signum() == 0) return true;
        return operation.getRecurrence() != null
                && ecart.compareTo(operation.getMontant().multiply(TOLERANCE_RECURRENCE)) <= 0;
    }

    /**
     * Associe chaque ligne à au plus une opération, et chaque opération à au plus une ligne.
     * Les paires de même montant passent d'abord, puis les plus proches en date, puis les plus proches en montant.
     *
     * @return l'opération retenue pour chaque ligne rapprochée, par index de ligne
     */
    public static Map<Integer, Operation> associer(List<Ligne> lignes, List<Operation> candidates) {
        record Paire(Ligne ligne, Operation operation, boolean exact, long jours, BigDecimal ecart) {
        }
        List<Paire> paires = new ArrayList<>();
        for (Ligne ligne : lignes) {
            for (Operation operation : candidates) {
                if (!correspond(ligne.date(), ligne.type(), ligne.montant(), operation)) continue;
                BigDecimal ecart = ligne.montant().subtract(operation.getMontant()).abs();
                paires.add(new Paire(ligne, operation, ecart.signum() == 0,
                        Math.abs(ChronoUnit.DAYS.between(operation.getDate(), ligne.date())), ecart));
            }
        }
        paires.sort(Comparator.comparing((Paire p) -> !p.exact())
                .thenComparingLong(Paire::jours)
                .thenComparing(Paire::ecart)
                .thenComparingInt(p -> p.ligne().index())
                .thenComparing(p -> p.operation().getId()));

        Map<Integer, Operation> retenues = new HashMap<>();
        Set<Long> prises = new HashSet<>();
        for (Paire paire : paires) {
            if (retenues.containsKey(paire.ligne().index()) || prises.contains(paire.operation().getId())) continue;
            retenues.put(paire.ligne().index(), paire.operation());
            prises.add(paire.operation().getId());
        }
        return retenues;
    }
}
