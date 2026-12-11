package com.mescomptes.backend.model.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.util.ArrayList;
import java.util.List;

/**
 * Virement entre deux comptes d'un même utilisateur (ADR 0011) : il relie deux opérations,
 * une sortie (DEPENSE) sur le compte de départ et une entrée (REVENU) sur le compte d'arrivée, de même montant.
 * Le montant, les dates et les comptes restent sur les opérations.
 */
@Entity
@Table(name = "virement")
@Getter
@Setter
@NoArgsConstructor
public class Virement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    private Utilisateur utilisateur;

    // Les deux côtés ; chargés par lots pour afficher l'autre compte d'une liste d'opérations
    @OneToMany(mappedBy = "virement")
    @BatchSize(size = 50)
    private List<Operation> cotes = new ArrayList<>();
}
