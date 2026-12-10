package com.mescomptes.backend.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

// Résultat de l'analyse d'un relevé : rien n'est encore enregistré
@Data
@AllArgsConstructor
@NoArgsConstructor
public class DtoAnalyseImport {
    // Compte choisi ou reconnu par son numéro ; null si aucun : l'utilisateur le choisit et relance l'analyse
    private Long compteId;
    // Vrai si le compte a été reconnu par son numéro bancaire
    private boolean compteReconnu;
    // Numéro du compte lu dans le relevé (ACCTID), à mémoriser sur le compte si l'utilisateur le veut
    private String numeroBancaire;
    // Plage couverte par le relevé (DTSTART, DTEND), null si absente
    private LocalDate dateDebut;
    private LocalDate dateFin;
    private List<DtoLigneAnalysee> lignes;
}
