package com.mescomptes.backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mescomptes.backend.model.CustomUserDetails;
import com.mescomptes.backend.model.entities.Categorie;
import com.mescomptes.backend.model.entities.Compte;
import com.mescomptes.backend.model.entities.Libelle;
import com.mescomptes.backend.model.entities.Operation;
import com.mescomptes.backend.model.entities.Recurrence;
import com.mescomptes.backend.model.entities.Utilisateur;
import com.mescomptes.backend.model.enums.Frequence;
import com.mescomptes.backend.model.enums.TypeOperation;
import com.mescomptes.backend.repository.RecurrenceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.mescomptes.backend.importation.RelevesDeTest.fichier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ImportControllerTests extends ApiTestBase {

    private static final String NUMERO = "99999000011111111111";
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    @Autowired
    private RecurrenceRepository recurrenceRepository;

    private Compte courant;

    @BeforeEach
    void creerCompte() {
        courant = compte(moi, "Courant");
    }

    // ----- Analyse -----

    @Test
    void analyserUnReleveOfx1() throws Exception {
        analyser(moi, "ofx1-windows-1252.ofx", courant.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.compteId").value(courant.getId()))
                .andExpect(jsonPath("$.compteReconnu").value(false))
                .andExpect(jsonPath("$.numeroBancaire").value(NUMERO))
                .andExpect(jsonPath("$.dateDebut").value("2026-09-01"))
                .andExpect(jsonPath("$.dateFin").value("2026-09-30"))
                .andExpect(jsonPath("$.lignes", hasSize(5)))
                .andExpect(jsonPath("$.lignes[0].identifiantBancaire").value("FAB0000000001"))
                .andExpect(jsonPath("$.lignes[0].date").value("2026-09-02"))
                .andExpect(jsonPath("$.lignes[0].type").value("DEPENSE"))
                .andExpect(jsonPath("$.lignes[0].montant").value(60.33))
                .andExpect(jsonPath("$.lignes[0].etat").value("NOUVELLE"))
                .andExpect(jsonPath("$.lignes[0].cochee").value(true))
                .andExpect(jsonPath("$.lignes[0].categorieId").value(categorieFournie("Autres dépenses").getId()))
                .andExpect(jsonPath("$.lignes[1].libelleBancaire").value("CAFÉ DE LA GARE 02/09 CARTE"))
                .andExpect(jsonPath("$.lignes[4].type").value("REVENU"))
                .andExpect(jsonPath("$.lignes[4].categorieId").value(categorieFournie("Autres revenus").getId()));
    }

    @Test
    void donnerLeMemeEcranPourUnReleveOfx1EtUnReleveOfx2() throws Exception {
        JsonNode ofx1 = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        JsonNode ofx2 = lire(analyser(moi, "ofx2-utf-8.ofx", courant.getId()));

        assertThat(ofx2.get("lignes")).isEqualTo(ofx1.get("lignes"));
    }

    @Test
    void reconnaitreLeCompteParSonNumeroBancaire() throws Exception {
        courant.setNumeroBancaire(NUMERO);
        compte(moi, "Livret");

        analyser(moi, "ofx1-windows-1252.ofx", null)
                .andExpect(jsonPath("$.compteId").value(courant.getId()))
                .andExpect(jsonPath("$.compteReconnu").value(true));
        // Numéro saisi avec des espaces dans un relevé
        analyser(moi, "balises-melangees.ofx", null)
                .andExpect(jsonPath("$.compteId").value(courant.getId()));
    }

    @Test
    void laisserChoisirLeCompteQuandLeNumeroEstInconnu() throws Exception {
        analyser(moi, "ofx1-windows-1252.ofx", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.compteId").doesNotExist())
                .andExpect(jsonPath("$.compteReconnu").value(false))
                .andExpect(jsonPath("$.lignes[*].etat", everyItem(org.hamcrest.Matchers.is("NOUVELLE"))));
    }

    @Test
    void neReconnaitrePasUnCompteArchive() throws Exception {
        courant.setNumeroBancaire(NUMERO);
        courant.setArchive(true);

        analyser(moi, "ofx1-windows-1252.ofx", null).andExpect(jsonPath("$.compteId").doesNotExist());
        analyser(moi, "ofx1-windows-1252.ofx", courant.getId()).andExpect(status().isUnprocessableContent());
    }

    @Test
    void decocherLesVirements() throws Exception {
        Compte livret = compte(moi, "Livret");
        livret.setNumeroBancaire("12345678");

        JsonNode lignes = lire(analyser(moi, "chevauchement-1.ofx", courant.getId())).get("lignes");
        assertThat(lignes).allSatisfy(l -> assertThat(l.get("virement").asBoolean()).isFalse());

        // « VIR … » en tête du libellé
        analyser(moi, "ofx1-windows-1252.ofx", courant.getId())
                .andExpect(jsonPath("$.lignes[3].libelleBancaire").value("VIR SEPA VERS LIVRET EXEMPLE"))
                .andExpect(jsonPath("$.lignes[3].virement").value(true))
                .andExpect(jsonPath("$.lignes[3].cochee").value(false))
                .andExpect(jsonPath("$.lignes[3].etat").value("NOUVELLE"));
    }

    @Test
    void reconnaitreUnVirementAuNomOuAuNumeroDUnAutreCompte() throws Exception {
        compte(moi, "Pharmacie de la place");
        compte(autre, "Café de la gare");

        analyser(moi, "memo.ofx", courant.getId())
                .andExpect(jsonPath("$.lignes[0].virement").value(true))
                .andExpect(jsonPath("$.lignes[1].virement").value(false));
        // Le compte d'un autre utilisateur ne compte pas
        analyser(moi, "ofx1-windows-1252.ofx", courant.getId())
                .andExpect(jsonPath("$.lignes[1].virement").value(false));
    }

    @Test
    void signalerLesLignesEnErreurEtIgnorerLesMontantsNuls() throws Exception {
        analyser(moi, "balises-melangees.ofx", courant.getId())
                .andExpect(jsonPath("$.lignes", hasSize(4)))
                .andExpect(jsonPath("$.lignes[0].libelleBancaire").value("ÉPICERIE DES ÎLES"))
                .andExpect(jsonPath("$.lignes[0].montant").value(12.34))
                .andExpect(jsonPath("$.lignes[1].etat").value("ERREUR"))
                .andExpect(jsonPath("$.lignes[1].erreur").value("Montant absent ou illisible."))
                .andExpect(jsonPath("$.lignes[1].cochee").value(false))
                .andExpect(jsonPath("$.lignes[2].etat").value("ERREUR"))
                .andExpect(jsonPath("$.lignes[2].erreur").value("Date absente ou illisible."))
                .andExpect(jsonPath("$.lignes[3].rang").value(5))
                .andExpect(jsonPath("$.lignes[3].montant").value(1234.50));
    }

    @Test
    void completerLeNameParLeMemo() throws Exception {
        analyser(moi, "memo.ofx", courant.getId())
                .andExpect(jsonPath("$.lignes[0].libelleBancaire").value("PHARMACIE DE LA PLACE 05/09 CARTE"))
                .andExpect(jsonPath("$.lignes[1].libelleBancaire").value("PAIEMENT CB STATIONNEMENT CENTRE"));
    }

    @Test
    void signalerLesLignesAvantLaDateDuSoldeInitial() throws Exception {
        courant.setDateSoldeInitial(LocalDate.parse("2026-09-05"));

        analyser(moi, "ofx1-windows-1252.ofx", courant.getId())
                .andExpect(jsonPath("$.lignes[1].avantSoldeInitial").value(true))
                .andExpect(jsonPath("$.lignes[2].avantSoldeInitial").value(false));
    }

    @Test
    void refuserLesFichiersIllisiblesOuHorsPerimetre() throws Exception {
        refuser(new MockMultipartFile("fichier", "notes.txt", "text/plain", "Liste de courses".getBytes()),
                "Ce fichier n'est pas un relevé OFX lisible.");
        refuser(new MockMultipartFile("fichier", "vide.ofx", "application/octet-stream", new byte[0]),
                "Ce fichier n'est pas un relevé OFX lisible.");
        refuser(ofx("dollars.ofx"), "Seuls les relevés en euros sont acceptés.");
        refuser(ofx("deux-comptes.ofx"), "Ce fichier contient plusieurs comptes. Exportez un compte à la fois.");
        refuser(new MockMultipartFile("fichier", "gros.ofx", "application/octet-stream", new byte[2 * 1024 * 1024]),
                "Le fichier dépasse 1 Mo. Exportez une période plus courte.");
        String sansOperation = new String(fichier("chevauchement-1.ofx"), "windows-1252").replaceAll("(?s)<STMTTRN>.*</STMTTRN>", "");
        refuser(new MockMultipartFile("fichier", "r.ofx", "application/octet-stream", sansOperation.getBytes()),
                "Ce relevé ne contient aucune opération.");
    }

    @Test
    void refuserLAnalyseSansFichier() throws Exception {
        mvc.perform(multipart("/imports/analyse").param("compteId", courant.getId().toString()).with(user(new CustomUserDetails(moi))))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void nePasInterpreterUneEntiteExterne() throws Exception {
        analyser(moi, "xxe.ofx", courant.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lignes[0].libelleBancaire").value("&xxe;"));
    }

    @Test
    void refuserLAnalyseSurLeCompteDUnAutre() throws Exception {
        analyser(moi, "ofx1-windows-1252.ofx", compte(autre, "Le sien").getId()).andExpect(status().isNotFound());
    }

    @Test
    void nePasReconnaitreLeCompteDUnAutre() throws Exception {
        compte(autre, "Le sien").setNumeroBancaire(NUMERO);

        analyser(moi, "ofx1-windows-1252.ofx", null).andExpect(jsonPath("$.compteId").doesNotExist());
    }

    // ----- Enregistrement -----

    @Test
    void importerLesLignesCocheesAvecLaDateEtLeMontantDuReleve() throws Exception {
        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));

        importer(moi, saisie(courant.getId(), null, cochees(analyse)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.creees").value(4))
                .andExpect(jsonPath("$.dejaPresentes").value(0))
                .andExpect(jsonPath("$.dateMin").value("2026-09-02"))
                .andExpect(jsonPath("$.dateMax").value("2026-09-28"));

        List<Operation> operations = operationsDe(courant);
        assertThat(operations).extracting(Operation::getIdentifiantBancaire)
                .containsExactly("FAB0000000001", "FAB0000000002", "FAB0000000003", "FAB0000000005");
        Operation salaire = operations.getLast();
        assertThat(salaire.getDate()).isEqualTo(LocalDate.parse("2026-09-28"));
        assertThat(salaire.getMontant()).isEqualByComparingTo("2100.00");
        assertThat(salaire.getType()).isEqualTo(TypeOperation.REVENU);
        assertThat(salaire.getCategorie().getNom()).isEqualTo("Autres revenus");
        assertThat(salaire.getLibelleBancaire()).isEqualTo("SALAIRE SOCIÉTÉ FICTIVE");
        assertThat(salaire.getNote()).isNull();

        // Le libellé bancaire est cherché par le filtre texte de la liste des opérations
        mvc.perform(en(moi, get("/operations")).param("q", "société fict"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].libelleBancaire").value("SALAIRE SOCIÉTÉ FICTIVE"));
    }

    @Test
    void importerDeuxFoisLeMemeFichierNeCreeRienLaSecondeFois() throws Exception {
        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        importer(moi, saisie(courant.getId(), null, cochees(analyse))).andExpect(status().isCreated());

        analyser(moi, "ofx1-windows-1252.ofx", courant.getId())
                .andExpect(jsonPath("$.lignes[0].etat").value("DEJA_IMPORTEE"))
                .andExpect(jsonPath("$.lignes[0].cochee").value(false))
                .andExpect(jsonPath("$.lignes[3].etat").value("NOUVELLE"));
        // Revérifié à l'enregistrement : lignes renvoyées une seconde fois, écartées
        importer(moi, saisie(courant.getId(), null, cochees(analyse)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.creees").value(0))
                .andExpect(jsonPath("$.dejaPresentes").value(4));
        assertThat(operationsDe(courant)).hasSize(4);
    }

    @Test
    void nImporterQueLesNouvellesOperationsDeDeuxRelevesQuiSeChevauchent() throws Exception {
        importer(moi, saisie(courant.getId(), null, cochees(lire(analyser(moi, "chevauchement-1.ofx", courant.getId())))));

        JsonNode second = lire(analyser(moi, "chevauchement-2.ofx", courant.getId()));
        assertThat(second.get("lignes")).extracting(l -> l.get("etat").asText())
                .containsExactly("DEJA_IMPORTEE", "DEJA_IMPORTEE", "NOUVELLE");
        importer(moi, saisie(courant.getId(), null, cochees(second))).andExpect(jsonPath("$.creees").value(1));

        assertThat(operationsDe(courant)).extracting(Operation::getIdentifiantBancaire)
                .containsExactly("FAB0000000201", "FAB0000000202", "FAB0000000203", "FAB0000000204");
    }

    @Test
    void distinguerDeuxLignesIdentiquesSansFitid() throws Exception {
        JsonNode analyse = lire(analyser(moi, "sans-fitid.ofx", courant.getId()));
        List<String> identifiants = new ArrayList<>();
        analyse.get("lignes").forEach(l -> identifiants.add(l.get("identifiantBancaire").asText()));
        assertThat(identifiants).doesNotHaveDuplicates().allSatisfy(id -> assertThat(id).startsWith("EMPREINTE-"));

        importer(moi, saisie(courant.getId(), null, cochees(analyse))).andExpect(jsonPath("$.creees").value(3));
        analyser(moi, "sans-fitid.ofx", courant.getId())
                .andExpect(jsonPath("$.lignes[*].etat", everyItem(org.hamcrest.Matchers.is("DEJA_IMPORTEE"))));
    }

    @Test
    void memoriserLeNumeroBancaireDuCompte() throws Exception {
        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        importer(moi, saisie(courant.getId(), analyse.get("numeroBancaire").asText(), cochees(analyse)))
                .andExpect(status().isCreated());

        analyser(moi, "ofx2-utf-8.ofx", null)
                .andExpect(jsonPath("$.compteId").value(courant.getId()))
                .andExpect(jsonPath("$.compteReconnu").value(true));
    }

    @Test
    void refuserUnNumeroBancaireDejaPrisParUnAutreCompte() throws Exception {
        compte(moi, "Livret").setNumeroBancaire(NUMERO);
        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));

        importer(moi, saisie(courant.getId(), NUMERO, cochees(analyse)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Le compte « Livret » a déjà ce numéro bancaire."));
        assertThat(operationsDe(courant)).isEmpty();
    }

    @Test
    void refuserToutLImportSiUneLigneALaMauvaiseCategorie() throws Exception {
        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        List<JsonNode> lignes = cochees(analyse);
        ((com.fasterxml.jackson.databind.node.ObjectNode) lignes.getFirst())
                .put("categorieId", categorieFournie("Salaire").getId());

        importer(moi, saisie(courant.getId(), null, lignes))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message", startsWith("Ligne du 02/09/2026 de 60,33 € : la catégorie « Salaire »")));
        assertThat(operationsDe(courant)).isEmpty();
    }

    @Test
    void classerAvecUnLibelle() throws Exception {
        List<JsonNode> lignes = cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())));
        com.fasterxml.jackson.databind.node.ObjectNode cafe = (com.fasterxml.jackson.databind.node.ObjectNode) lignes.get(1);
        cafe.remove("categorieId");
        cafe.put("libelleId", libelleFourni("Restaurant").getId());

        importer(moi, saisie(courant.getId(), null, lignes)).andExpect(status().isCreated());
        Operation operation = operationsDe(courant).get(1);
        assertThat(operation.getLibelle().getNom()).isEqualTo("Restaurant");
        assertThat(operation.getCategorie()).isEqualTo(libelleFourni("Restaurant").getCategorieParDefaut());
    }

    @Test
    void creerUneSeuleFoisUnNouveauLibelleTapeSurPlusieursLignes() throws Exception {
        List<JsonNode> lignes = cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())));
        ((ObjectNode) lignes.get(0)).put("nouveauLibelle", "Boulangerie du coin");
        ((ObjectNode) lignes.get(1)).put("nouveauLibelle", "  BOULANGERIE du   coin ");

        importer(moi, saisie(courant.getId(), null, lignes)).andExpect(status().isCreated());
        List<Libelle> crees = libellesDe(moi);
        assertThat(crees).extracting(Libelle::getNom).containsExactly("Boulangerie du coin");
        assertThat(crees.getFirst().getCategorieParDefaut()).isEqualTo(categorieFournie("Autres dépenses"));
        List<Operation> operations = operationsDe(courant);
        assertThat(operations.get(0).getLibelle()).isEqualTo(crees.getFirst());
        assertThat(operations.get(1).getLibelle()).isEqualTo(crees.getFirst());
    }

    @Test
    void reprendreLeLibelleExistantQuandLeNouveauLibellePorteSonNom() throws Exception {
        List<JsonNode> lignes = cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())));
        ((ObjectNode) lignes.get(1)).put("nouveauLibelle", "restaurant");

        importer(moi, saisie(courant.getId(), null, lignes)).andExpect(status().isCreated());
        assertThat(libellesDe(moi)).isEmpty();
        Operation cafe = operationsDe(courant).get(1);
        assertThat(cafe.getLibelle()).isEqualTo(libelleFourni("Restaurant"));
        // La catégorie choisie sur la ligne est gardée
        assertThat(cafe.getCategorie()).isEqualTo(categorieFournie("Autres dépenses"));
    }

    @Test
    void neCreerAucunLibelleSiUneLigneEstRefusee() throws Exception {
        List<JsonNode> lignes = cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())));
        ((ObjectNode) lignes.get(0)).put("nouveauLibelle", "Boulangerie du coin");
        ((ObjectNode) lignes.get(3)).put("categorieId", categorieFournie("Autres dépenses").getId());

        importer(moi, saisie(courant.getId(), null, lignes))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message", endsWith("la catégorie « Autres dépenses » est réservée aux dépenses.")));
        assertThat(libellesDe(moi)).isEmpty();
        assertThat(operationsDe(courant)).isEmpty();
    }

    @Test
    void validerLeNouveauLibelle() throws Exception {
        List<JsonNode> lignes = cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())));
        ObjectNode ligne = (ObjectNode) lignes.getFirst();

        ligne.put("nouveauLibelle", "Boulangerie du coin").put("libelleId", libelleFourni("Restaurant").getId());
        importer(moi, saisie(courant.getId(), null, lignes))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(
                        "Ligne du 02/09/2026 de 60,33 € : choisissez un libellé existant ou un nouveau libellé, pas les deux."));

        ligne.remove("libelleId");
        ligne.remove("categorieId");
        importer(moi, saisie(courant.getId(), null, lignes))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(
                        "Ligne du 02/09/2026 de 60,33 € : la catégorie d'un nouveau libellé est obligatoire."));

        ligne.put("categorieId", categorieFournie("Autres dépenses").getId()).put("nouveauLibelle", "x".repeat(101));
        importer(moi, saisie(courant.getId(), null, lignes)).andExpect(status().isBadRequest());
        assertThat(libellesDe(moi)).isEmpty();
    }

    // ----- Rapprochement -----

    @Test
    void rapprocherUneOperationSaisieAuPlusACinqJoursEtDeMemeMontant() throws Exception {
        Operation loyer = operation(courant, categorieFournie("Logement"), libelleFourni("Loyer"), "2026-08-31", "750.00");
        operation(courant, categorieFournie("Logement"), null, "2026-08-30", "750.00");
        // Même montant, mais un revenu : pas de rapprochement avec une dépense
        operation(courant, categorieFournie("Autres revenus"), null, "2026-09-05", "750.00");

        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        JsonNode ligne = analyse.get("lignes").get(2);
        assertThat(ligne.get("etat").asText()).isEqualTo("RAPPROCHEE");
        assertThat(ligne.get("cochee").asBoolean()).isTrue();
        assertThat(ligne.get("rapprochement").get("operationId").asLong()).isEqualTo(loyer.getId());
        assertThat(ligne.get("rapprochement").get("date").asText()).isEqualTo("2026-08-31");
        assertThat(ligne.get("rapprochement").get("nom").asText()).isEqualTo("Loyer");
        assertThat(ligne.get("rapprochement").get("recurrence").asBoolean()).isFalse();
        assertThat(analyse.get("lignes").get(0).get("etat").asText()).isEqualTo("NOUVELLE");

        importer(moi, saisie(courant.getId(), null, cochees(analyse)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.creees").value(3))
                .andExpect(jsonPath("$.rapprochees").value(1));
        Operation complete = operationRepository.findById(loyer.getId()).orElseThrow();
        assertThat(complete.getIdentifiantBancaire()).isEqualTo("FAB0000000003");
        assertThat(complete.getLibelleBancaire()).isEqualTo("PRLV SEPA LOYER RÉSIDENCE ÉTÉ");
        assertThat(complete.getDate()).isEqualTo(LocalDate.parse("2026-08-31"));
        assertThat(complete.getLibelle()).isEqualTo(libelleFourni("Loyer"));
        assertThat(complete.getMontant()).isEqualByComparingTo("750.00");
        assertThat(operationsDe(courant)).hasSize(6);
    }

    @Test
    void nePasRapprocherAuDelaDeCinqJoursNiUneOperationDejaImportee() throws Exception {
        operation(courant, categorieFournie("Logement"), null, "2026-08-30", "750.00");
        Operation importee = operation(courant, categorieFournie("Logement"), null, "2026-09-05", "750.00");
        importee.setIdentifiantBancaire("AUTRE-RELEVE");
        operationRepository.save(importee);

        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        assertThat(analyse.get("lignes").get(2).get("etat").asText()).isEqualTo("NOUVELLE");
        assertThat(analyse.get("lignes").get(2).get("rapprochement").isNull()).isTrue();
    }

    @Test
    void nePasRapprocherUneLigneOrdinaireDUnCoteDeVirement() throws Exception {
        Compte livret = compte(moi, "Livret");
        // Sortie de 750 € du compte courant le jour du loyer : même sens, même montant, même date, mais un virement
        mvc.perform(en(moi, post("/virements")).content("""
                        {"compteDepartId": %d, "compteArriveeId": %d, "montant": 750, "date": "2026-08-31"}
                        """.formatted(courant.getId(), livret.getId())))
                .andExpect(status().isCreated());

        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        assertThat(analyse.get("lignes").get(2).get("etat").asText()).isEqualTo("NOUVELLE");
        assertThat(analyse.get("lignes").get(2).get("rapprochement").isNull()).isTrue();
    }

    @Test
    void rapprocherUneOperationDeRecurrenceDeMontantVoisinEtLaCorriger() throws Exception {
        Recurrence recurrence = recurrence(categorieFournie("Salaire"), "2000.00");
        Operation salaire = operation(courant, categorieFournie("Salaire"), null, "2026-09-25", "2000.00");
        salaire.setRecurrence(recurrence);
        operationRepository.save(salaire);

        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        JsonNode ligne = analyse.get("lignes").get(4);
        assertThat(ligne.get("etat").asText()).isEqualTo("RAPPROCHEE");
        assertThat(ligne.get("rapprochement").get("montant").decimalValue()).isEqualByComparingTo("2000.00");
        assertThat(ligne.get("rapprochement").get("recurrence").asBoolean()).isTrue();

        importer(moi, saisie(courant.getId(), null, cochees(analyse))).andExpect(status().isCreated());
        Operation complete = operationRepository.findById(salaire.getId()).orElseThrow();
        assertThat(complete.getMontant()).isEqualByComparingTo("2100.00");
        assertThat(complete.getDate()).isEqualTo(LocalDate.parse("2026-09-25"));
        assertThat(complete.getCategorie()).isEqualTo(categorieFournie("Salaire"));
    }

    @Test
    void nAccepterUnEcartDeMontantQuePourUneRecurrenceEtAVingtPourCentAuPlus() throws Exception {
        // Saisie à la main : le montant doit être le même
        operation(courant, categorieFournie("Salaire"), null, "2026-09-27", "2000.00");
        // Récurrence, mais 2 100 € est à plus de 20 % de 1 700 €
        Operation lointaine = operation(courant, categorieFournie("Salaire"), null, "2026-09-28", "1700.00");
        lointaine.setRecurrence(recurrence(categorieFournie("Salaire"), "1700.00"));
        operationRepository.save(lointaine);

        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        assertThat(analyse.get("lignes").get(4).get("etat").asText()).isEqualTo("NOUVELLE");
    }

    @Test
    void preferLeMemeMontantPuisLaDateLaPlusProche() throws Exception {
        Operation voisine = operation(courant, categorieFournie("Logement"), null, "2026-09-04", "750.00");
        operation(courant, categorieFournie("Logement"), null, "2026-09-01", "750.00");
        Operation recurrenceProche = operation(courant, categorieFournie("Logement"), null, "2026-09-05", "740.00");
        recurrenceProche.setRecurrence(recurrence(categorieFournie("Logement"), "740.00"));
        operationRepository.save(recurrenceProche);

        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        assertThat(analyse.get("lignes").get(2).get("rapprochement").get("operationId").asLong()).isEqualTo(voisine.getId());
    }

    @Test
    void refuserLeRapprochementCreeUneSecondeOperation() throws Exception {
        operation(courant, categorieFournie("Logement"), null, "2026-09-04", "750.00");
        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        List<JsonNode> lignes = cochees(analyse);
        ((ObjectNode) lignes.get(2)).remove("operationRapprocheeId");

        importer(moi, saisie(courant.getId(), null, lignes))
                .andExpect(jsonPath("$.creees").value(4))
                .andExpect(jsonPath("$.rapprochees").value(0));
        assertThat(operationsDe(courant)).filteredOn(o -> o.getMontant().compareTo(new BigDecimal("750")) == 0).hasSize(2);
    }

    @Test
    void refuserUnRapprochementQuiNeCorrespondPlus() throws Exception {
        Operation loyer = operation(courant, categorieFournie("Logement"), null, "2026-09-04", "750.00");
        JsonNode analyse = lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId()));
        loyer.setMontant(new BigDecimal("700.00"));
        operationRepository.save(loyer);

        importer(moi, saisie(courant.getId(), null, cochees(analyse)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message", endsWith(
                        "l'opération proposée au rapprochement ne lui correspond plus. Relancez l'analyse du fichier.")));
        assertThat(operationsDe(courant)).hasSize(1);
    }

    @Test
    void refuserDeRapprocherLOperationDUnAutreOuDUnAutreCompte() throws Exception {
        Compte chezLAutre = compte(autre, "Courant");
        Operation sienne = operation(chezLAutre, categorieFournie("Logement"), null, "2026-09-04", "750.00");
        Operation surLeLivret = operation(compte(moi, "Livret"), categorieFournie("Logement"), null, "2026-09-04", "750.00");

        for (Operation interdite : List.of(sienne, surLeLivret)) {
            List<JsonNode> lignes = cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())));
            ((ObjectNode) lignes.get(2)).put("operationRapprocheeId", interdite.getId());
            importer(moi, saisie(courant.getId(), null, lignes)).andExpect(status().isNotFound());
        }
        assertThat(operationsDe(courant)).isEmpty();
        assertThat(operationRepository.findById(sienne.getId()).orElseThrow().getIdentifiantBancaire()).isNull();
    }

    @Test
    void creerLesPeriodesManquantes() throws Exception {
        importer(moi, saisie(courant.getId(), null, cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())))));

        mvc.perform(en(moi, get("/periodes")))
                .andExpect(jsonPath("$[?(@.dateDebut <= '2026-09-02' && @.dateFin >= '2026-09-02')]", hasSize(1)))
                .andExpect(jsonPath("$[?(@.dateDebut <= '2026-09-28' && @.dateFin >= '2026-09-28')]", hasSize(1)));
    }

    @Test
    void validerLaSaisie() throws Exception {
        importer(moi, "{\"compteId\": %d, \"lignes\": []}".formatted(courant.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Aucune opération à importer."));
        importer(moi, "{\"compteId\": %d, \"lignes\": [{\"identifiantBancaire\": \"X\", \"montant\": -3, \"type\": \"DEPENSE\"}]}"
                .formatted(courant.getId()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refuserLImportSurUnCompteArchive() throws Exception {
        List<JsonNode> lignes = cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())));
        courant.setArchive(true);

        importer(moi, saisie(courant.getId(), null, lignes)).andExpect(status().isUnprocessableContent());
    }

    @Test
    void refuserLImportSurLeCompteDUnAutre() throws Exception {
        Compte sien = compte(autre, "Le sien");
        List<JsonNode> lignes = cochees(lire(analyser(moi, "ofx1-windows-1252.ofx", courant.getId())));

        importer(moi, saisie(sien.getId(), null, lignes)).andExpect(status().isNotFound());
        assertThat(operationsDe(sien)).isEmpty();
    }

    // ----- Compte et opération -----

    @Test
    void garderOuRetirerLeNumeroBancaireDUnCompte() throws Exception {
        mvc.perform(en(moi, put("/comptes/" + courant.getId())).content("""
                        {"nom": "Courant", "soldeInitial": 0, "dateSoldeInitial": "2026-01-01", "numeroBancaire": " 9999 9000 "}"""))
                .andExpect(jsonPath("$.numeroBancaire").value("99999000"));
        mvc.perform(en(moi, put("/comptes/" + courant.getId())).content("""
                        {"nom": "Courant", "soldeInitial": 0, "dateSoldeInitial": "2026-01-01"}"""))
                .andExpect(jsonPath("$.numeroBancaire").value("99999000"));
        mvc.perform(en(moi, put("/comptes/" + courant.getId())).content("""
                        {"nom": "Courant", "soldeInitial": 0, "dateSoldeInitial": "2026-01-01", "numeroBancaire": ""}"""))
                .andExpect(jsonPath("$.numeroBancaire").doesNotExist());
    }

    @Test
    void refuserDeuxComptesAvecLeMemeNumeroBancaire() throws Exception {
        courant.setNumeroBancaire("99999000");

        mvc.perform(en(moi, post("/comptes")).content("""
                        {"nom": "Livret", "soldeInitial": 0, "dateSoldeInitial": "2026-01-01", "numeroBancaire": "99999000"}"""))
                .andExpect(status().isConflict());
        // Le même numéro chez un autre utilisateur ne gêne pas
        mvc.perform(en(autre, post("/comptes")).content("""
                        {"nom": "Livret", "soldeInitial": 0, "dateSoldeInitial": "2026-01-01", "numeroBancaire": "99999000"}"""))
                .andExpect(status().isCreated());
    }

    @Test
    void refuserDeDeplacerUneOperationImporteeVersUnCompteOuElleExisteDeja() throws Exception {
        Compte livret = compte(moi, "Livret");
        JsonNode analyse = lire(analyser(moi, "chevauchement-1.ofx", courant.getId()));
        importer(moi, saisie(courant.getId(), null, cochees(analyse)));
        importer(moi, saisie(livret.getId(), null, cochees(analyse)));
        Operation operation = operationsDe(courant).getFirst();

        mvc.perform(en(moi, put("/operations/" + operation.getId())).content("""
                        {"compteId": %d, "date": "2026-09-02", "montant": 10, "categorieId": %d}"""
                        .formatted(livret.getId(), operation.getCategorie().getId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value("Cette opération est déjà importée sur le compte « Livret »."));
    }

    // ----- Outils -----

    private MockMultipartFile ofx(String nom) {
        return new MockMultipartFile("fichier", nom, "application/octet-stream", fichier(nom));
    }

    private ResultActions analyser(Utilisateur utilisateur, String nom, Long compteId) throws Exception {
        var requete = multipart("/imports/analyse").file(ofx(nom)).with(user(new CustomUserDetails(utilisateur)));
        if (compteId != null) requete.param("compteId", compteId.toString());
        return mvc.perform(requete);
    }

    private void refuser(MockMultipartFile fichier, String message) throws Exception {
        mvc.perform(multipart("/imports/analyse").file(fichier).param("compteId", courant.getId().toString())
                        .with(user(new CustomUserDetails(moi))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(message));
    }

    private ResultActions importer(Utilisateur utilisateur, String corps) throws Exception {
        return mvc.perform(en(utilisateur, post("/imports")).content(corps));
    }

    private JsonNode lire(ResultActions resultat) throws Exception {
        return json.readTree(resultat.andReturn().getResponse().getContentAsString());
    }

    // Lignes cochées par défaut, avec les champs que le front renvoie
    private List<JsonNode> cochees(JsonNode analyse) {
        List<JsonNode> lignes = new ArrayList<>();
        analyse.get("lignes").forEach(l -> {
            if (!l.get("cochee").asBoolean()) return;
            var ligne = json.createObjectNode();
            for (String champ : List.of("identifiantBancaire", "date", "type", "montant", "libelleBancaire", "categorieId")) {
                ligne.set(champ, l.get(champ));
            }
            if (l.hasNonNull("rapprochement")) ligne.set("operationRapprocheeId", l.get("rapprochement").get("operationId"));
            lignes.add(ligne);
        });
        return lignes;
    }

    private String saisie(Long compteId, String numeroBancaire, List<JsonNode> lignes) throws Exception {
        var corps = json.createObjectNode();
        corps.put("compteId", compteId);
        if (numeroBancaire != null) corps.put("numeroBancaire", numeroBancaire);
        corps.set("lignes", json.valueToTree(lignes));
        return json.writeValueAsString(corps);
    }

    private Recurrence recurrence(Categorie categorie, String montant) {
        Recurrence recurrence = new Recurrence();
        recurrence.setUtilisateur(moi);
        recurrence.setCompte(courant);
        recurrence.setCategorie(categorie);
        recurrence.setType(categorie.getType());
        recurrence.setMontant(new BigDecimal(montant));
        recurrence.setFrequence(Frequence.MENSUELLE);
        recurrence.setJour(25);
        recurrence.setDateDebut(LocalDate.parse("2026-01-25"));
        recurrence.setProchaineOccurrence(LocalDate.parse("2026-10-25"));
        return recurrenceRepository.save(recurrence);
    }

    private List<Libelle> libellesDe(Utilisateur utilisateur) {
        return libelleRepository.findAll().stream()
                .filter(l -> l.getUtilisateur() != null && l.getUtilisateur().getId().equals(utilisateur.getId()))
                .toList();
    }

    private List<Operation> operationsDe(Compte compte) {
        return operationRepository.findAll().stream()
                .filter(o -> o.getCompte().getId().equals(compte.getId()))
                .sorted(Comparator.comparing(Operation::getDate).thenComparing(Operation::getId))
                .toList();
    }
}
