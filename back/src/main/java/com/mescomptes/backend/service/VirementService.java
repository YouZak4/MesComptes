package com.mescomptes.backend.service;

import com.mescomptes.backend.exception.BusinessRuleException;
import com.mescomptes.backend.exception.ResourceNotFoundException;
import com.mescomptes.backend.model.dto.DtoDissociationSaisie;
import com.mescomptes.backend.model.dto.DtoOperationSaisie;
import com.mescomptes.backend.model.dto.DtoOperationsDissociees;
import com.mescomptes.backend.model.dto.DtoVirement;
import com.mescomptes.backend.model.dto.DtoVirementModification;
import com.mescomptes.backend.model.dto.DtoVirementSaisie;
import com.mescomptes.backend.model.entities.Categorie;
import com.mescomptes.backend.model.entities.Compte;
import com.mescomptes.backend.model.entities.Operation;
import com.mescomptes.backend.model.entities.Virement;
import com.mescomptes.backend.model.enums.TypeOperation;
import com.mescomptes.backend.repository.OperationRepository;
import com.mescomptes.backend.repository.UtilisateurRepository;
import com.mescomptes.backend.repository.VirementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Virements entre deux comptes d'un même utilisateur (ADR 0011) : deux opérations liées, une sortie (DEPENSE)
 * sur le compte de départ et une entrée (REVENU) sur le compte d'arrivée, de même montant, sans catégorie ni libellé.
 * Elles comptent dans le solde de leur compte, pas dans les revenus ni les dépenses.
 */
@Service
@RequiredArgsConstructor
public class VirementService {

    private static final String VIREMENT_INTROUVABLE = "Ce virement n'existe pas.";
    private static final String COMPTES_IDENTIQUES = "Les comptes de départ et d'arrivée doivent être différents.";

    private final VirementRepository virementRepository;
    private final OperationRepository operationRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final CompteService compteService;
    private final CategorieService categorieService;
    private final PeriodeService periodeService;

    /**
     * Crée un virement : une sortie sur le compte de départ et une entrée sur le compte d'arrivée, à la même date.
     * Crée les périodes manquantes pour couvrir sa date.
     *
     * @param utilisateurId id de l'utilisateur connecté
     * @param dto           comptes de départ et d'arrivée, montant, date et note
     * @return le virement créé
     */
    @Transactional
    public DtoVirement creer(UUID utilisateurId, DtoVirementSaisie dto) {
        Compte depart = compteService.trouver(utilisateurId, dto.getCompteDepartId());
        Compte arrivee = compteService.trouver(utilisateurId, dto.getCompteArriveeId());
        verifierComptes(depart, arrivee, null, null);
        BigDecimal montant = arrondir(dto.getMontant());
        LocalDate date = dto.getDate() != null ? dto.getDate() : LocalDate.now();
        String note = SaisieOperationResolver.nettoyerNote(dto.getNote());

        Virement virement = new Virement();
        virement.setUtilisateur(utilisateurRepository.getReferenceById(utilisateurId));
        virementRepository.save(virement);
        Operation sortie = cote(virement, depart, TypeOperation.DEPENSE, montant, date, note);
        Operation entree = cote(virement, arrivee, TypeOperation.REVENU, montant, date, note);
        operationRepository.save(sortie);
        operationRepository.save(entree);
        periodeService.couvrir(utilisateurId, date);
        return versDto(virement, sortie, entree);
    }

    /**
     * Retourne un virement de l'utilisateur.
     *
     * @param utilisateurId id de l'utilisateur connecté
     * @param id            id du virement
     * @return le virement et ses deux côtés
     */
    @Transactional(readOnly = true)
    public DtoVirement lire(UUID utilisateurId, Long id) {
        Virement virement = trouver(utilisateurId, id);
        return versDto(virement, sortie(virement), entree(virement));
    }

    /**
     * Modifie le montant et les comptes d'un virement. Changer un compte déplace le côté correspondant ;
     * la date et la note de chaque côté ne changent pas.
     *
     * @param utilisateurId id de l'utilisateur connecté
     * @param id            id du virement
     * @param dto           comptes de départ et d'arrivée, montant
     * @return le virement modifié
     */
    @Transactional
    public DtoVirement modifier(UUID utilisateurId, Long id, DtoVirementModification dto) {
        Virement virement = trouver(utilisateurId, id);
        Operation sortie = sortie(virement);
        Operation entree = entree(virement);
        Compte depart = compteService.trouver(utilisateurId, dto.getCompteDepartId());
        Compte arrivee = compteService.trouver(utilisateurId, dto.getCompteArriveeId());
        verifierComptes(depart, arrivee, sortie, entree);
        BigDecimal montant = arrondir(dto.getMontant());

        sortie.setCompte(depart);
        entree.setCompte(arrivee);
        sortie.setMontant(montant);
        entree.setMontant(montant);
        return versDto(virement, sortie, entree);
    }

    /**
     * Modifie un côté de virement depuis l'écran des opérations : son compte, sa date et sa note.
     * Le montant est celui du virement : il change aussi l'autre côté.
     *
     * @param utilisateurId id de l'utilisateur connecté
     * @param cote          côté de virement de l'utilisateur
     * @param dto           compte, date, montant et note ; ni catégorie ni libellé
     */
    @Transactional
    public void modifierCote(UUID utilisateurId, Operation cote, DtoOperationSaisie dto) {
        if (dto.getCategorieId() != null || dto.getLibelleId() != null) {
            throw new BusinessRuleException("Un virement n'a ni catégorie ni libellé : dissociez-le pour en faire une dépense et un revenu.");
        }
        Virement virement = cote.getVirement();
        Operation autre = autreCote(virement, cote);
        Compte compte = compteService.trouver(utilisateurId, dto.getCompteId());
        if (cote.getType() == TypeOperation.DEPENSE) verifierComptes(compte, autre.getCompte(), cote, autre);
        else verifierComptes(autre.getCompte(), compte, autre, cote);
        BigDecimal montant = arrondir(dto.getMontant());

        cote.setCompte(compte);
        cote.setDate(dto.getDate() != null ? dto.getDate() : LocalDate.now());
        cote.setNote(SaisieOperationResolver.nettoyerNote(dto.getNote()));
        cote.setMontant(montant);
        autre.setMontant(montant);
        periodeService.couvrir(utilisateurId, cote.getDate());
    }

    /**
     * Supprime un virement et ses deux côtés.
     *
     * @param utilisateurId id de l'utilisateur connecté
     * @param id            id du virement
     */
    @Transactional
    public void supprimer(UUID utilisateurId, Long id) {
        supprimer(trouver(utilisateurId, id));
    }

    /**
     * Supprime le virement dont l'opération est un côté, avec ses deux côtés.
     */
    @Transactional
    public void supprimer(Virement virement) {
        operationRepository.deleteAll(virement.getCotes());
        operationRepository.flush();
        virementRepository.delete(virement);
    }

    /**
     * Dissocie un virement : la sortie devient une dépense et l'entrée un revenu, dans les catégories choisies.
     * Chaque opération garde son compte, sa date, son montant, sa note et ses données bancaires.
     *
     * @param utilisateurId id de l'utilisateur connecté
     * @param id            id du virement
     * @param dto           catégorie de dépense pour la sortie, catégorie de revenu pour l'entrée
     * @return la dépense et le revenu obtenus
     */
    @Transactional
    public DtoOperationsDissociees dissocier(UUID utilisateurId, Long id, DtoDissociationSaisie dto) {
        Virement virement = trouver(utilisateurId, id);
        Operation sortie = sortie(virement);
        Operation entree = entree(virement);
        Categorie categorieSortie = categorieUtilisable(utilisateurId, dto.getCategorieSortieId(), TypeOperation.DEPENSE);
        Categorie categorieEntree = categorieUtilisable(utilisateurId, dto.getCategorieEntreeId(), TypeOperation.REVENU);

        for (Operation operation : virement.getCotes()) operation.setVirement(null);
        sortie.setCategorie(categorieSortie);
        entree.setCategorie(categorieEntree);
        operationRepository.saveAllAndFlush(virement.getCotes());
        virement.getCotes().clear();
        virementRepository.delete(virement);
        return new DtoOperationsDissociees(OperationService.versDto(sortie), OperationService.versDto(entree));
    }

    // Comptes d'un virement : différents, et non archivés sauf s'ils l'étaient déjà (on corrige un vieux virement)
    private static void verifierComptes(Compte depart, Compte arrivee, Operation sortie, Operation entree) {
        if (depart.getId().equals(arrivee.getId())) throw new BusinessRuleException(COMPTES_IDENTIQUES);
        verifierCompte(depart, sortie);
        verifierCompte(arrivee, entree);
    }

    private static void verifierCompte(Compte compte, Operation cote) {
        boolean change = cote == null || !cote.getCompte().getId().equals(compte.getId());
        if (!change) return;
        if (compte.isArchive()) throw new BusinessRuleException("Le compte « " + compte.getNom() + " » est archivé.");
        // Une ligne de relevé appartient au compte du relevé
        if (cote != null && cote.getIdentifiantBancaire() != null) {
            throw new BusinessRuleException("Ce côté du virement vient d'un relevé du compte « " + cote.getCompte().getNom() + " » : son compte ne change pas.");
        }
    }

    private Categorie categorieUtilisable(UUID utilisateurId, Long categorieId, TypeOperation type) {
        Categorie categorie = categorieService.trouverVisible(utilisateurId, categorieId);
        if (categorie.isArchive()) throw new BusinessRuleException("La catégorie « " + categorie.getNom() + " » est archivée.");
        if (categorie.getType() != type) {
            throw new BusinessRuleException(type == TypeOperation.DEPENSE
                    ? "La catégorie « " + categorie.getNom() + " » n'est pas une catégorie de dépense."
                    : "La catégorie « " + categorie.getNom() + " » n'est pas une catégorie de revenu.");
        }
        return categorie;
    }

    private Virement trouver(UUID utilisateurId, Long id) {
        return virementRepository.findByIdAndUtilisateurId(id, utilisateurId)
                .orElseThrow(() -> new ResourceNotFoundException(VIREMENT_INTROUVABLE));
    }

    // Arrondi au centime, au moins 0,01 €, comme une opération
    private static BigDecimal arrondir(BigDecimal montant) {
        BigDecimal arrondi = montant.setScale(2, RoundingMode.HALF_UP);
        if (arrondi.signum() <= 0) throw new BusinessRuleException("Le montant arrondi au centime doit être d'au moins 0,01 €.");
        return arrondi;
    }

    private static Operation cote(Virement virement, Compte compte, TypeOperation type, BigDecimal montant, LocalDate date, String note) {
        Operation operation = new Operation();
        operation.setVirement(virement);
        operation.setCompte(compte);
        operation.setType(type);
        operation.setMontant(montant);
        operation.setDate(date);
        operation.setNote(note);
        virement.getCotes().add(operation);
        return operation;
    }

    static Operation sortie(Virement virement) {
        return coteDeType(virement, TypeOperation.DEPENSE);
    }

    static Operation entree(Virement virement) {
        return coteDeType(virement, TypeOperation.REVENU);
    }

    // L'autre côté d'un virement
    static Operation autreCote(Virement virement, Operation cote) {
        return virement.getCotes().stream()
                .filter(operation -> !operation.getId().equals(cote.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Le virement " + virement.getId() + " n'a qu'un côté."));
    }

    private static Operation coteDeType(Virement virement, TypeOperation type) {
        return virement.getCotes().stream()
                .filter(operation -> operation.getType() == type)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Le virement " + virement.getId() + " n'a pas de côté " + type + "."));
    }

    private static DtoVirement versDto(Virement virement, Operation sortie, Operation entree) {
        return new DtoVirement(virement.getId(), sortie.getMontant(), OperationService.versDto(sortie), OperationService.versDto(entree));
    }
}
