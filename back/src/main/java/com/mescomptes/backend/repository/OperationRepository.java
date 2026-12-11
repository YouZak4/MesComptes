package com.mescomptes.backend.repository;

import com.mescomptes.backend.model.entities.Operation;
import com.mescomptes.backend.model.enums.TypeOperation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// JpaSpecificationExecutor : filtres combinables de la liste (compte, catégorie, libellé, texte)
public interface OperationRepository extends JpaRepository<Operation, Long>, JpaSpecificationExecutor<Operation> {

    @Query("SELECT o FROM Operation o WHERE o.id = :id AND o.compte.utilisateur.id = :utilisateurId")
    Optional<Operation> findByIdAndUtilisateurId(@Param("id") Long id, @Param("utilisateurId") UUID utilisateurId);

    // Revenus - dépenses de chaque compte de l'utilisateur, datés à partir de la date du solde initial (solde du matin) : [compteId, mouvement]
    @Query("""
            SELECT o.compte.id, SUM(CASE WHEN o.type = :revenu THEN o.montant ELSE -o.montant END)
            FROM Operation o
            WHERE o.compte.utilisateur.id = :utilisateurId AND o.date >= o.compte.dateSoldeInitial
            GROUP BY o.compte.id
            """)
    List<Object[]> sommeMouvementsParCompte(@Param("utilisateurId") UUID utilisateurId, @Param("revenu") TypeOperation revenu);

    // Même calcul, limité aux opérations datées jusqu'à une date incluse (solde d'un compte à une date)
    @Query("""
            SELECT o.compte.id, SUM(CASE WHEN o.type = :revenu THEN o.montant ELSE -o.montant END)
            FROM Operation o
            WHERE o.compte.utilisateur.id = :utilisateurId AND o.date >= o.compte.dateSoldeInitial AND o.date <= :jusqua
            GROUP BY o.compte.id
            """)
    List<Object[]> sommeMouvementsParCompteJusqua(@Param("utilisateurId") UUID utilisateurId, @Param("revenu") TypeOperation revenu,
                                                   @Param("jusqua") LocalDate jusqua);

    // Totaux des dépenses et revenus de l'utilisateur entre deux dates incluses, virements exclus : [compteId, categorieId, total]
    @Query("""
            SELECT o.compte.id, o.categorie.id, SUM(o.montant)
            FROM Operation o
            WHERE o.compte.utilisateur.id = :utilisateurId AND o.virement IS NULL AND o.date BETWEEN :debut AND :fin
            GROUP BY o.compte.id, o.categorie.id
            """)
    List<Object[]> totauxParCompteEtCategorie(@Param("utilisateurId") UUID utilisateurId,
                                              @Param("debut") LocalDate debut, @Param("fin") LocalDate fin);

    // Net des virements de chaque compte entre deux dates incluses (entrées - sorties) : [compteId, net]
    @Query("""
            SELECT o.compte.id, SUM(CASE WHEN o.type = :revenu THEN o.montant ELSE -o.montant END)
            FROM Operation o
            WHERE o.compte.utilisateur.id = :utilisateurId AND o.virement IS NOT NULL AND o.date BETWEEN :debut AND :fin
            GROUP BY o.compte.id
            """)
    List<Object[]> virementsNetsParCompte(@Param("utilisateurId") UUID utilisateurId, @Param("revenu") TypeOperation revenu,
                                          @Param("debut") LocalDate debut, @Param("fin") LocalDate fin);

    // Mis de côté entre deux dates incluses, à la date de la sortie : virements d'un compte ordinaire vers un compte
    // d'épargne, moins ceux d'un compte d'épargne vers un compte ordinaire. Null s'il n'y a aucun virement.
    @Query("""
            SELECT SUM(CASE
                    WHEN sortie.compte.epargne = false AND entree.compte.epargne = true THEN sortie.montant
                    WHEN sortie.compte.epargne = true AND entree.compte.epargne = false THEN -sortie.montant
                    ELSE 0 END)
            FROM Operation sortie, Operation entree
            WHERE sortie.virement = entree.virement AND sortie.type = :depense AND entree.type = :revenu
              AND sortie.compte.utilisateur.id = :utilisateurId AND sortie.date BETWEEN :debut AND :fin
            """)
    BigDecimal misDeCote(@Param("utilisateurId") UUID utilisateurId, @Param("depense") TypeOperation depense,
                         @Param("revenu") TypeOperation revenu, @Param("debut") LocalDate debut, @Param("fin") LocalDate fin);

    // Dernière dépense ou dernier revenu saisi par l'utilisateur (id le plus grand), pour proposer son compte par défaut.
    // Les virements n'y entrent pas : un virement vers le livret ne fait pas du livret le compte de la prochaine dépense.
    Optional<Operation> findFirstByCompte_Utilisateur_IdAndVirementIsNullOrderByIdDesc(UUID utilisateurId);

    boolean existsByRecurrenceIdAndDate(Long recurrenceId, LocalDate date);

    boolean existsByRecurrenceId(Long recurrenceId);

    boolean existsByCompteId(Long compteId);

    boolean existsByCategorieId(Long categorieId);

    boolean existsByLibelleId(Long libelleId);

    boolean existsByCompteIdAndIdentifiantBancaireAndIdNot(Long compteId, String identifiantBancaire, Long id);

    // Dépenses et revenus sans identifiant bancaire d'un compte, entre deux dates : candidates au rapprochement d'un import.
    // Un côté de virement n'est jamais rapproché d'une ligne ordinaire (même nature exigée).
    @Query("""
            SELECT o FROM Operation o JOIN FETCH o.categorie LEFT JOIN FETCH o.libelle LEFT JOIN FETCH o.recurrence
            WHERE o.compte.id = :compteId AND o.identifiantBancaire IS NULL AND o.virement IS NULL AND o.date BETWEEN :debut AND :fin""")
    List<Operation> candidatesAuRapprochement(@Param("compteId") Long compteId, @Param("debut") LocalDate debut,
                                              @Param("fin") LocalDate fin);

    // Identifiants des lignes de relevé déjà importées sur un compte, pour écarter les doublons
    @Query("SELECT o.identifiantBancaire FROM Operation o WHERE o.compte.id = :compteId AND o.identifiantBancaire IN :identifiants")
    List<String> identifiantsBancairesExistants(@Param("compteId") Long compteId, @Param("identifiants") Collection<String> identifiants);
}
