package com.mescomptes.backend.model.entities;

import com.mescomptes.backend.model.enums.TypeOperation;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

// L'utilisateur propriétaire se retrouve via le compte ; la période via la date
@Entity
@Table(name = "operation",
        indexes = {
                @Index(name = "idx_operation_compte_date", columnList = "compte_id, date"),
                @Index(name = "idx_operation_virement", columnList = "virement_id")},
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_operation_recurrence_date", columnNames = {"recurrence_id", "date"}),
                @UniqueConstraint(name = "uk_operation_compte_identifiant_bancaire", columnNames = {"compte_id", "identifiant_bancaire"})},
        check = {
                @CheckConstraint(name = "ck_operation_montant", constraint = "montant > 0"),
                @CheckConstraint(name = "ck_operation_categorie_ou_virement", constraint = """
                        (virement_id IS NULL AND categorie_id IS NOT NULL)
                        OR (virement_id IS NOT NULL AND categorie_id IS NULL AND libelle_id IS NULL)""")})
@Getter
@Setter
@NoArgsConstructor
public class Operation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "compte_id", nullable = false)
    private Compte compte;

    @Column(nullable = false)
    private LocalDate date;

    // Déduit de la catégorie ; donne le sens du montant. Côté de virement : DEPENSE pour la sortie, REVENU pour l'entrée
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TypeOperation type;

    // Toujours positif, arrondi au centime
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal montant;

    // Vide pour un côté de virement, obligatoire sinon (ck_operation_categorie_ou_virement)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "categorie_id")
    private Categorie categorie;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "libelle_id")
    private Libelle libelle;

    private String note;

    // Renseignée si l'opération a été générée par une récurrence
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recurrence_id")
    private Recurrence recurrence;

    // Renseignés si l'opération vient d'un relevé importé : identifiant de la ligne (FITID ou empreinte), unique par compte,
    // et texte de la banque. Ils ne se modifient pas ; la note reste à l'utilisateur.
    private String identifiantBancaire;

    private String libelleBancaire;

    // Renseigné si l'opération est un côté de virement : ni dépense ni revenu, elle n'entre pas dans les totaux
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "virement_id")
    private Virement virement;

    public boolean estUnVirement() {
        return virement != null;
    }
}
