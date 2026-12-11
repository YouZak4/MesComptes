package com.mescomptes.backend.controller;

import com.jayway.jsonpath.JsonPath;
import com.mescomptes.backend.model.entities.Compte;
import com.mescomptes.backend.model.entities.Periode;
import com.mescomptes.backend.repository.PeriodeRepository;
import com.mescomptes.backend.repository.VirementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Virements entre comptes, lot A : critères de réussite 1 à 9 de docs/explanation/virements-entre-comptes.md.
 */
class VirementControllerTests extends ApiTestBase {

    @Autowired
    private PeriodeRepository periodeRepository;
    @Autowired
    private VirementRepository virementRepository;

    private Long octobre;
    private Compte courant;
    private Compte livret;

    // Octobre : salaire 2000 et courses 100 sur le compte courant (1000 € au départ), livret vide
    @BeforeEach
    void creerDonnees() {
        Periode periode = new Periode();
        periode.setUtilisateur(moi);
        periode.setNom("Octobre 2026");
        periode.setDateDebut(LocalDate.parse("2026-10-01"));
        periode.setDateFin(LocalDate.parse("2026-10-31"));
        octobre = periodeRepository.save(periode).getId();

        courant = compte(moi, "Compte courant");
        courant.setSoldeInitial(new BigDecimal("1000.00"));
        livret = compte(moi, "Livret A");
        operation(courant, categorieFournie("Salaire"), null, "2026-10-01", "2000.00");
        operation(courant, categorieFournie("Courses"), null, "2026-10-05", "100.00");
    }

    // Critère 1
    @Test
    void unVirementDeplaceLArgentDUnCompteALAutre() throws Exception {
        mvc.perform(en(moi, post("/virements")).content(virement(courant, livret, "500", "2026-10-02")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.montant").value(500.00))
                .andExpect(jsonPath("$.sortie.compteId").value(courant.getId()))
                .andExpect(jsonPath("$.sortie.type").value("DEPENSE"))
                .andExpect(jsonPath("$.sortie.categorieId").value(nullValue()))
                .andExpect(jsonPath("$.sortie.compteLie.nom").value("Livret A"))
                .andExpect(jsonPath("$.entree.compteId").value(livret.getId()))
                .andExpect(jsonPath("$.entree.type").value("REVENU"))
                .andExpect(jsonPath("$.entree.date").value("2026-10-02"))
                .andExpect(jsonPath("$.entree.compteLie.nom").value("Compte courant"));

        mvc.perform(en(moi, get("/comptes")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.nom == 'Compte courant')].solde").value(2400.00))
                .andExpect(jsonPath("$[?(@.nom == 'Livret A')].solde").value(500.00));
    }

    // Critère 2
    @Test
    void surTousLesComptesLeVirementNEntreNiDansLesRevenusNiDansLesDepenses() throws Exception {
        creerVirement(courant, livret, "500");

        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revenus").value(2000.00))
                .andExpect(jsonPath("$.depenses").value(100.00))
                .andExpect(jsonPath("$.solde").value(1900.00))
                .andExpect(jsonPath("$.parCategorie", hasSize(2)))
                .andExpect(jsonPath("$.virements").value(nullValue()))
                .andExpect(jsonPath("$.dernieresOperations", hasSize(4)));
    }

    // Critère 3
    @Test
    void surUnCompteLeVirementApparaitDansLaLigneVirementsEtLeSolde() throws Exception {
        creerVirement(courant, livret, "500");

        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString()).param("compteId", courant.getId().toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revenus").value(2000.00))
                .andExpect(jsonPath("$.depenses").value(100.00))
                .andExpect(jsonPath("$.virements").value(-500.00))
                .andExpect(jsonPath("$.misDeCote").value(nullValue()))
                .andExpect(jsonPath("$.soldeComptesFinPeriode").value(2400.00));
        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString()).param("compteId", livret.getId().toString())))
                .andExpect(jsonPath("$.virements").value(500.00))
                .andExpect(jsonPath("$.soldeComptesFinPeriode").value(500.00));
    }

    // Critère 4
    @Test
    void modifierLeMontantDUnCoteModifieLAutre() throws Exception {
        MvcResult cree = creerVirement(courant, livret, "500");
        Long sortieId = id(cree, "$.sortie.id");
        Long virementId = id(cree, "$.id");

        mvc.perform(en(moi, put("/operations/" + sortieId)).content("""
                        {"compteId": %d, "montant": 450, "date": "2026-10-03", "note": "Épargne d'octobre"}
                        """.formatted(courant.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.montant").value(450.00))
                .andExpect(jsonPath("$.date").value("2026-10-03"))
                .andExpect(jsonPath("$.virementId").value(virementId));

        mvc.perform(en(moi, get("/virements/" + virementId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.montant").value(450.00))
                .andExpect(jsonPath("$.entree.montant").value(450.00))
                // Date et note ne changent que le côté modifié
                .andExpect(jsonPath("$.entree.date").value("2026-10-02"))
                .andExpect(jsonPath("$.entree.note").value(nullValue()))
                .andExpect(jsonPath("$.sortie.note").value("Épargne d'octobre"));
    }

    @Test
    void unCoteDeVirementRefuseUneCategorieEtLeCompteDeLAutreCote() throws Exception {
        Long sortieId = id(creerVirement(courant, livret, "500"), "$.sortie.id");

        mvc.perform(en(moi, put("/operations/" + sortieId)).content("""
                        {"compteId": %d, "montant": 500, "categorieId": %d}
                        """.formatted(courant.getId(), categorieFournie("Courses").getId())))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(en(moi, put("/operations/" + sortieId)).content("""
                        {"compteId": %d, "montant": 500}
                        """.formatted(livret.getId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value("Les comptes de départ et d'arrivée doivent être différents."));
        mvc.perform(en(moi, post("/operations/" + sortieId + "/repeter")))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void changerLesComptesDuVirementDeplaceSesCotes() throws Exception {
        Compte pea = compte(moi, "PEA");
        Long virementId = id(creerVirement(courant, livret, "500"), "$.id");

        mvc.perform(en(moi, put("/virements/" + virementId)).content("""
                        {"compteDepartId": %d, "compteArriveeId": %d, "montant": 300}
                        """.formatted(courant.getId(), pea.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.montant").value(300.00))
                .andExpect(jsonPath("$.entree.compteId").value(pea.getId()))
                .andExpect(jsonPath("$.sortie.compteLie.nom").value("PEA"));

        mvc.perform(en(moi, put("/virements/" + virementId)).content("""
                        {"compteDepartId": %d, "compteArriveeId": %d, "montant": 300}
                        """.formatted(pea.getId(), pea.getId())))
                .andExpect(status().isUnprocessableContent());
    }

    // Critère 5
    @Test
    void supprimerUnCoteSupprimeLesDeux() throws Exception {
        MvcResult cree = creerVirement(courant, livret, "500");
        Long entreeId = id(cree, "$.entree.id");
        Long sortieId = id(cree, "$.sortie.id");
        Long virementId = id(cree, "$.id");

        mvc.perform(en(moi, delete("/operations/" + entreeId))).andExpect(status().isNoContent());

        assertThat(operationRepository.existsById(sortieId)).isFalse();
        assertThat(virementRepository.existsById(virementId)).isFalse();
        mvc.perform(en(moi, get("/virements/" + virementId))).andExpect(status().isNotFound());
    }

    @Test
    void supprimerUnVirement() throws Exception {
        MvcResult cree = creerVirement(courant, livret, "500");

        mvc.perform(en(moi, delete("/virements/" + id(cree, "$.id")))).andExpect(status().isNoContent());

        assertThat(operationRepository.existsById(id(cree, "$.sortie.id"))).isFalse();
        assertThat(operationRepository.existsById(id(cree, "$.entree.id"))).isFalse();
    }

    // Critère 6
    @Test
    void dissocierDonneUneDepenseEtUnRevenu() throws Exception {
        MvcResult cree = creerVirement(courant, livret, "500");
        Long autresDepenses = categorieFournie("Autres dépenses").getId();
        Long autresRevenus = categorieFournie("Autres revenus").getId();

        mvc.perform(en(moi, post("/virements/" + id(cree, "$.id") + "/dissocier")).content("""
                        {"categorieSortieId": %d, "categorieEntreeId": %d}
                        """.formatted(autresDepenses, autresRevenus)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depense.id").value(id(cree, "$.sortie.id")))
                .andExpect(jsonPath("$.depense.categorieId").value(autresDepenses))
                .andExpect(jsonPath("$.depense.virementId").value(nullValue()))
                .andExpect(jsonPath("$.revenu.categorieId").value(autresRevenus))
                .andExpect(jsonPath("$.revenu.compteLie").value(nullValue()));

        // La dépense et le revenu comptent maintenant dans le tableau de bord
        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString())))
                .andExpect(jsonPath("$.revenus").value(2500.00))
                .andExpect(jsonPath("$.depenses").value(600.00));
    }

    @Test
    void dissocierRefuseUneCategorieDuMauvaisSens() throws Exception {
        MvcResult cree = creerVirement(courant, livret, "500");
        Long autresRevenus = categorieFournie("Autres revenus").getId();

        mvc.perform(en(moi, post("/virements/" + id(cree, "$.id") + "/dissocier")).content("""
                        {"categorieSortieId": %d, "categorieEntreeId": %d}
                        """.formatted(autresRevenus, autresRevenus)))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(en(moi, post("/virements/" + id(cree, "$.id") + "/dissocier")).content("{}"))
                .andExpect(status().isBadRequest());
    }

    // Critère 7
    @Test
    void refuserUnVirementInvalide() throws Exception {
        mvc.perform(en(moi, post("/virements")).content(virement(courant, courant, "500", "2026-10-02")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value("Les comptes de départ et d'arrivée doivent être différents."));
        mvc.perform(en(moi, post("/virements")).content(virement(courant, livret, "0", "2026-10-02")))
                .andExpect(status().isBadRequest());
        mvc.perform(en(moi, post("/virements")).content(virement(courant, livret, "0.001", "2026-10-02")))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(en(moi, post("/virements")).content("""
                        {"compteDepartId": %d, "montant": 10}
                        """.formatted(courant.getId())))
                .andExpect(status().isBadRequest());

        livret.setArchive(true);
        mvc.perform(en(moi, post("/virements")).content(virement(courant, livret, "500", "2026-10-02")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value("Le compte « Livret A » est archivé."));
        assertThat(virementRepository.count()).isEqualTo(virementsAvant);
    }

    @Test
    void neJamaisToucherAuxComptesNiAuxVirementsDUnAutreUtilisateur() throws Exception {
        Compte compteDeLAutre = compte(autre, "Compte de l'autre");
        mvc.perform(en(moi, post("/virements")).content(virement(courant, compteDeLAutre, "500", "2026-10-02")))
                .andExpect(status().isNotFound());
        mvc.perform(en(moi, post("/virements")).content(virement(compteDeLAutre, courant, "500", "2026-10-02")))
                .andExpect(status().isNotFound());

        MvcResult cree = creerVirement(courant, livret, "500");
        Long virementId = id(cree, "$.id");
        mvc.perform(en(autre, get("/virements/" + virementId))).andExpect(status().isNotFound());
        mvc.perform(en(autre, put("/virements/" + virementId)).content("""
                        {"compteDepartId": %d, "compteArriveeId": %d, "montant": 1}
                        """.formatted(courant.getId(), livret.getId())))
                .andExpect(status().isNotFound());
        mvc.perform(en(autre, post("/virements/" + virementId + "/dissocier")).content("""
                        {"categorieSortieId": %d, "categorieEntreeId": %d}
                        """.formatted(categorieFournie("Autres dépenses").getId(), categorieFournie("Autres revenus").getId())))
                .andExpect(status().isNotFound());
        mvc.perform(en(autre, delete("/virements/" + virementId))).andExpect(status().isNotFound());
        mvc.perform(en(autre, delete("/operations/" + id(cree, "$.sortie.id")))).andExpect(status().isNotFound());

        // Ni déplacer un côté vers le compte de l'autre
        mvc.perform(en(moi, put("/virements/" + virementId)).content("""
                        {"compteDepartId": %d, "compteArriveeId": %d, "montant": 1}
                        """.formatted(courant.getId(), compteDeLAutre.getId())))
                .andExpect(status().isNotFound());
        assertThat(virementRepository.existsById(virementId)).isTrue();
    }

    // Critère 8
    @Test
    void misDeCoteCompteLesVirementsVersEtDepuisLesComptesDEpargne() throws Exception {
        Compte pea = compte(moi, "PEA");
        marquerEpargne(livret);
        marquerEpargne(pea);
        creerVirement(courant, livret, "500");
        creerVirement(courant, pea, "100");
        creerVirement(livret, courant, "200");

        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.misDeCote").value(400.00))
                .andExpect(jsonPath("$.revenus").value(2000.00))
                .andExpect(jsonPath("$.depenses").value(100.00));

        // Entre deux comptes d'épargne : rien ne change
        creerVirement(livret, pea, "50");
        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString())))
                .andExpect(jsonPath("$.misDeCote").value(400.00));

        // Plus repris que mis de côté : négatif
        creerVirement(livret, courant, "1000");
        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString())))
                .andExpect(jsonPath("$.misDeCote").value(-600.00));
    }

    // Critère 9
    @Test
    void sansCompteDEpargnePasDeMisDeCote() throws Exception {
        creerVirement(courant, livret, "500");

        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString())))
                .andExpect(jsonPath("$.misDeCote").value(nullValue()));

        marquerEpargne(livret);
        mvc.perform(en(moi, get("/tableau-de-bord").param("periodeId", octobre.toString())))
                .andExpect(jsonPath("$.misDeCote").value(500.00));
    }

    @Test
    void laCaseCompteDEpargneSeCocheEtSeGardeDansReglages() throws Exception {
        mvc.perform(en(moi, put("/comptes/" + livret.getId())).content("""
                        {"nom": "Livret A", "soldeInitial": 0, "dateSoldeInitial": "2026-01-01", "epargne": true}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.epargne").value(true));
        // Absent : inchangé
        mvc.perform(en(moi, put("/comptes/" + livret.getId())).content("""
                        {"nom": "Livret A", "soldeInitial": 0, "dateSoldeInitial": "2026-01-01"}
                        """))
                .andExpect(jsonPath("$.epargne").value(true));
        mvc.perform(en(moi, post("/comptes")).content("""
                        {"nom": "Compte joint", "soldeInitial": 0, "dateSoldeInitial": "2026-01-01"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.epargne").value(false));
    }

    @Test
    void listerLesCotesDeVirementAvecLAutreCompte() throws Exception {
        creerVirement(courant, livret, "500");

        mvc.perform(en(moi, get("/operations").param("virements", "true")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].compteLie.nom", containsInAnyOrder("Livret A", "Compte courant")));
        mvc.perform(en(moi, get("/operations").param("virements", "true").param("compteId", livret.getId().toString())))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("REVENU"));
    }

    @Test
    void unVirementNeChangePasLeCompteProposeALaSaisie() throws Exception {
        creerVirement(courant, livret, "500");

        mvc.perform(en(moi, get("/comptes")))
                .andExpect(jsonPath("$[?(@.nom == 'Compte courant')].dernierUtilise").value(true))
                .andExpect(jsonPath("$[?(@.nom == 'Livret A')].dernierUtilise").value(false));
    }

    private long virementsAvant;

    @BeforeEach
    void compterLesVirements() {
        virementsAvant = virementRepository.count();
    }

    private void marquerEpargne(Compte compte) {
        compte.setEpargne(true);
        compteRepository.save(compte);
    }

    private MvcResult creerVirement(Compte depart, Compte arrivee, String montant) throws Exception {
        return mvc.perform(en(moi, post("/virements")).content(virement(depart, arrivee, montant, "2026-10-02")))
                .andExpect(status().isCreated())
                .andReturn();
    }

    private static String virement(Compte depart, Compte arrivee, String montant, String date) {
        return """
                {"compteDepartId": %d, "compteArriveeId": %d, "montant": %s, "date": "%s"}
                """.formatted(depart.getId(), arrivee.getId(), montant, date);
    }

    private static Long id(MvcResult resultat, String chemin) throws Exception {
        return ((Number) JsonPath.read(resultat.getResponse().getContentAsString(), chemin)).longValue();
    }
}
