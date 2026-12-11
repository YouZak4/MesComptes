package com.mescomptes.backend.model.dto;

import com.mescomptes.backend.model.enums.EtatLigneImport;
import com.mescomptes.backend.model.enums.TypeOperation;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

// Une ligne du relevé analysé, telle que l'écran de vérification l'affiche
@Data
@AllArgsConstructor
@NoArgsConstructor
public class DtoLigneAnalysee {
    // Position dans le fichier, à partir de 1
    private int rang;
    // FITID, ou empreinte calculée s'il manque : à renvoyer tel quel à l'enregistrement
    private String identifiantBancaire;
    // Date de comptabilisation (DTPOSTED) ; null si la ligne est en erreur
    private LocalDate date;
    // Déduit du signe du montant ; null si la ligne est en erreur
    private TypeOperation type;
    // Toujours positif ; null si la ligne est en erreur
    private BigDecimal montant;
    private String libelleBancaire;
    private EtatLigneImport etat;
    // Message affichable si la ligne est en erreur
    private String erreur;
    // Ressemble à un virement entre comptes (« Virement ? ») : décochée par défaut
    private boolean virement;
    // Datée avant la date du solde initial du compte : importable, mais hors du solde
    private boolean avantSoldeInitial;
    // Cochée à l'ouverture de l'écran : nouvelle et pas un virement
    private boolean cochee;
    // Catégorie proposée : « Autres dépenses » ou « Autres revenus » selon le sens
    private Long categorieId;
    // Opération existante proposée au rapprochement (état RAPPROCHEE), sinon null
    private DtoRapprochement rapprochement;
}
