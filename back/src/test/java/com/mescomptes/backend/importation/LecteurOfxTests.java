package com.mescomptes.backend.importation;

import com.mescomptes.backend.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static com.mescomptes.backend.importation.RelevesDeTest.fichier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Lecteur seul, sans Spring, sur les relevés fabriqués de src/test/resources/ofx
class LecteurOfxTests {

    @Test
    void lireUnReleveOfx1EnWindows1252() {
        ReleveOfx releve = LecteurOfx.lire(fichier("ofx1-windows-1252.ofx"));

        assertThat(releve.numeroCompte()).isEqualTo("99999000011111111111");
        assertThat(releve.devise()).isEqualTo("EUR");
        assertThat(releve.dateDebut()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(releve.dateFin()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(releve.lignes()).hasSize(5);
        LigneOfx cafe = releve.lignes().get(1);
        assertThat(cafe.rang()).isEqualTo(2);
        assertThat(cafe.fitid()).isEqualTo("FAB0000000002");
        assertThat(cafe.date()).isEqualTo(LocalDate.of(2026, 9, 3));
        assertThat(cafe.montant()).isEqualByComparingTo("-4.20");
        assertThat(cafe.nom()).isEqualTo("CAFÉ DE LA GARE 02/09 CARTE");
        assertThat(cafe.memo()).isNull();
    }

    @Test
    void lireLesMemesOperationsEnOfx1EtEnOfx2() {
        List<LigneOfx> ofx1 = LecteurOfx.lire(fichier("ofx1-windows-1252.ofx")).lignes();
        List<LigneOfx> ofx2 = LecteurOfx.lire(fichier("ofx2-utf-8.ofx")).lignes();

        assertThat(ofx2).hasSameSizeAs(ofx1);
        for (int i = 0; i < ofx1.size(); i++) {
            assertThat(ofx2.get(i).fitid()).isEqualTo(ofx1.get(i).fitid());
            assertThat(ofx2.get(i).date()).isEqualTo(ofx1.get(i).date());
            assertThat(ofx2.get(i).montant()).isEqualByComparingTo(ofx1.get(i).montant());
            assertThat(ofx2.get(i).nom()).isEqualTo(ofx1.get(i).nom());
        }
        assertThat(ofx2.get(2).nom()).isEqualTo("PRLV SEPA LOYER RÉSIDENCE ÉTÉ");
    }

    @Test
    void tolererMinusculesFermantesMelangeesFuseauxEtVirguleDecimale() {
        ReleveOfx releve = LecteurOfx.lire(fichier("balises-melangees.ofx"));

        assertThat(releve.numeroCompte()).isEqualTo("99999 0000 1111 1111 111");
        assertThat(releve.dateDebut()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(releve.dateFin()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(releve.lignes()).hasSize(5);

        LigneOfx epicerie = releve.lignes().getFirst();
        assertThat(epicerie.date()).isEqualTo(LocalDate.of(2026, 9, 11));
        assertThat(epicerie.montant()).isEqualByComparingTo("-12.34");
        assertThat(epicerie.nom()).isEqualTo("ÉPICERIE   DES   ÎLES");

        assertThat(releve.lignes().get(1).montant()).as("montant illisible").isNull();
        assertThat(releve.lignes().get(2).date()).as("date manquante").isNull();
        assertThat(releve.lignes().get(3).montant()).isEqualByComparingTo(BigDecimal.ZERO);
        LigneOfx remboursement = releve.lignes().get(4);
        assertThat(remboursement.montant()).isEqualByComparingTo("1234.50");
        assertThat(remboursement.nom()).isEqualTo("REMBOURSEMENT & AVOIR");
    }

    @Test
    void lireNameEtMemo() {
        List<LigneOfx> lignes = LecteurOfx.lire(fichier("memo.ofx")).lignes();

        assertThat(lignes.getFirst().nom()).isEqualTo("PHARMACIE DE LA");
        assertThat(lignes.getFirst().memo()).isEqualTo("PHARMACIE DE LA PLACE 05/09 CARTE");
    }

    @Test
    void lireUnReleveSansFitid() {
        List<LigneOfx> lignes = LecteurOfx.lire(fichier("sans-fitid.ofx")).lignes();

        assertThat(lignes).hasSize(3).allSatisfy(l -> assertThat(l.fitid()).isNull());
    }

    @Test
    void nePasInterpreterUneEntiteExterne() {
        ReleveOfx releve = LecteurOfx.lire(fichier("xxe.ofx"));

        assertThat(releve.lignes()).hasSize(1);
        assertThat(releve.lignes().getFirst().nom()).isEqualTo("&xxe;");
    }

    @Test
    void refuserUnFichierAPlusieursComptes() {
        assertThatThrownBy(() -> LecteurOfx.lire(fichier("deux-comptes.ofx")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(LecteurOfx.PLUSIEURS_COMPTES);
    }

    @Test
    void refuserUnFichierQuiNEstPasUnReleve() {
        for (String contenu : List.of("", "Bonjour, ceci est un texte.", "<OFX><SIGNONMSGSRSV1></SIGNONMSGSRSV1></OFX>")) {
            assertThatThrownBy(() -> LecteurOfx.lire(contenu.getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage(LecteurOfx.FICHIER_ILLISIBLE);
        }
    }

    @Test
    void couperUnTexteTropLong() {
        String ofx = "<OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><BANKTRANLIST><STMTTRN><NAME>" + "A".repeat(5000)
                + "</NAME></STMTTRN></BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>";

        assertThat(LecteurOfx.lire(ofx.getBytes(StandardCharsets.UTF_8)).lignes().getFirst().nom())
                .hasSize(LecteurOfx.LONGUEUR_MAX_TEXTE);
    }

    @Test
    void lireEnTempsLineaireUnFichierPiege() {
        // 1 Mo de balises jamais fermées : une expression régulière mal bornée relirait tout le fichier à chaque « < »
        String piege = "<OFX>" + "<A<!--<?".repeat(130_000);
        long debut = System.nanoTime();

        assertThatThrownBy(() -> LecteurOfx.lire(piege.getBytes(StandardCharsets.UTF_8))).isInstanceOf(BusinessRuleException.class);
        assertThat((System.nanoTime() - debut) / 1_000_000).as("durée en ms").isLessThan(2_000);
    }

    @Test
    void lireUnFichierPiegeDeBalisesImbriquees() {
        String piege = "<OFX>" + "<A>".repeat(300_000);

        assertThatThrownBy(() -> LecteurOfx.lire(piege.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(LecteurOfx.FICHIER_ILLISIBLE);
    }

    @Test
    void lireLesDatesEtLesMontants() {
        assertThat(LecteurOfx.date("20260825")).isEqualTo(LocalDate.of(2026, 8, 25));
        assertThat(LecteurOfx.date("20260825120000.000[+1:CET]")).isEqualTo(LocalDate.of(2026, 8, 25));
        assertThat(LecteurOfx.date("20261341")).isNull();
        assertThat(LecteurOfx.date("hier")).isNull();
        assertThat(LecteurOfx.montant("-60.33")).isEqualByComparingTo("-60.33");
        assertThat(LecteurOfx.montant("-60,33")).isEqualByComparingTo("-60.33");
        assertThat(LecteurOfx.montant("+2 100,00")).isEqualByComparingTo("2100");
        assertThat(LecteurOfx.montant("1.234,50")).isNull();
        assertThat(LecteurOfx.montant("")).isNull();
    }
}
