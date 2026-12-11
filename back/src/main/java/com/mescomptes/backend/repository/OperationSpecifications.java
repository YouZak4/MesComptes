package com.mescomptes.backend.repository;

import com.mescomptes.backend.model.entities.Libelle;
import com.mescomptes.backend.model.entities.Operation;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.UUID;

// Briques de filtre de la liste des opérations, combinées par OperationService
public final class OperationSpecifications {

    private OperationSpecifications() {
    }

    public static Specification<Operation> deLUtilisateur(UUID utilisateurId) {
        return (root, query, cb) -> cb.equal(root.get("compte").get("utilisateur").get("id"), utilisateurId);
    }

    public static Specification<Operation> entre(LocalDate debut, LocalDate fin) {
        return (root, query, cb) -> cb.between(root.get("date"), debut, fin);
    }

    public static Specification<Operation> surLeCompte(Long compteId) {
        return (root, query, cb) -> cb.equal(root.get("compte").get("id"), compteId);
    }

    public static Specification<Operation> dansLaCategorie(Long categorieId) {
        return (root, query, cb) -> cb.equal(root.get("categorie").get("id"), categorieId);
    }

    public static Specification<Operation> cotesDeVirement() {
        return (root, query, cb) -> cb.isNotNull(root.get("virement"));
    }

    public static Specification<Operation> avecLeLibelle(Long libelleId) {
        return (root, query, cb) -> cb.equal(root.get("libelle").get("id"), libelleId);
    }

    // Lettres accentuées et leur forme sans accent, pour comparer un texte libre au motif normalisé
    private static final String ACCENTUEES = "àáâãäåçèéêëìíîïñòóôõöùúûüýÿ";
    private static final String SANS_ACCENT = "aaaaaaceeeeiiiinooooouuuuyy";

    /**
     * Texte contenu dans la note, le nom du libellé ou le libellé bancaire, sans tenir compte de la casse ni des accents.
     *
     * @param motif texte normalisé, avec % et _ échappés par \
     */
    public static Specification<Operation> contenant(String motif) {
        return (root, query, cb) -> {
            Join<Operation, Libelle> libelle = root.join("libelle", JoinType.LEFT);
            String like = "%" + motif + "%";
            return cb.or(
                    cb.like(sansAccents(cb, root.get("note")), like, '\\'),
                    cb.like(libelle.get("nomNormalise"), like, '\\'),
                    cb.like(sansAccents(cb, root.get("libelleBancaire")), like, '\\'));
        };
    }

    private static Expression<String> sansAccents(CriteriaBuilder cb, Expression<String> texte) {
        return cb.function("translate", String.class, cb.lower(texte), cb.literal(ACCENTUEES), cb.literal(SANS_ACCENT));
    }
}
