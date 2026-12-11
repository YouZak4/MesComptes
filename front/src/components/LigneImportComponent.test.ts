import { describe, expect, it, vi } from "vitest";
import { mount } from "@vue/test-utils";
import LigneImportComponent from "@/components/LigneImportComponent.vue";
import type { Categorie } from "@/types/comptes.ts";
import type { LigneEcran } from "@/utils/import.ts";

// Le champ « Libellé » cherche des suggestions : le service n'est pas appelé ici
vi.mock("@/services/comptesService.ts", () => ({
    comptesService: { rechercherLibelles: vi.fn().mockResolvedValue([]) },
}));

const categories: Categorie[] = [
    {
        id: 10,
        nom: "Autres dépenses",
        type: "DEPENSE",
        icone: null,
        couleur: null,
        fournie: true,
        masquee: false,
        archive: false,
    },
    {
        id: 2,
        nom: "Courses",
        type: "DEPENSE",
        icone: null,
        couleur: null,
        fournie: true,
        masquee: false,
        archive: false,
    },
];

function ligne(valeurs: Partial<LigneEcran> = {}): LigneEcran {
    return {
        rang: 1,
        identifiantBancaire: "FAB1",
        date: "2026-09-02",
        type: "DEPENSE",
        montant: 60.33,
        libelleBancaire: "SUPERMARCHE DU CENTRE",
        etat: "NOUVELLE",
        erreur: null,
        virement: false,
        avantSoldeInitial: false,
        cochee: true,
        categorieId: 10,
        libelleTexte: "",
        libelle: null,
        rapprochement: null,
        rapprocher: true,
        ...valeurs,
    };
}

function monter(valeurs: Partial<LigneEcran> = {}) {
    return mount(LigneImportComponent, {
        props: { ligne: ligne(valeurs), categories },
    });
}

describe("LigneImportComponent", () => {
    it("affiche le libellé bancaire en texte, jamais en HTML", () => {
        const wrapper = monter({ libelleBancaire: "<b>VIR</b> DUPONT" });

        expect(wrapper.find(".libelle-bancaire").text()).toBe(
            "<b>VIR</b> DUPONT"
        );
        expect(wrapper.find(".libelle-bancaire b").exists()).toBe(false);
    });

    it("propose catégorie et libellé sur une ligne nouvelle cochée", async () => {
        const wrapper = monter();

        await wrapper.find("select").setValue("2");
        await wrapper.find("input[type=checkbox]").setValue(false);

        expect(wrapper.emitted("categorie")).toEqual([[2]]);
        expect(wrapper.emitted("cocher")).toEqual([[false]]);
        expect(wrapper.find(".montant").text()).toMatch(/^−60,33\s€$/);
    });

    it("grise une ligne déjà importée et désactive sa case", () => {
        const wrapper = monter({ etat: "DEJA_IMPORTEE", cochee: false });

        expect(wrapper.text()).toContain("Déjà importée");
        expect(
            wrapper.find("input[type=checkbox]").attributes("disabled")
        ).toBeDefined();
        expect(wrapper.find("select").exists()).toBe(false);
    });

    it("signale un virement possible et une ligne illisible", () => {
        expect(monter({ virement: true, cochee: false }).text()).toContain(
            "Virement ?"
        );
        const illisible = monter({
            etat: "ERREUR",
            erreur: "Montant absent ou illisible.",
            montant: null,
            type: null,
            cochee: false,
        });
        expect(illisible.text()).toContain("Montant absent ou illisible.");
        expect(illisible.find(".montant").exists()).toBe(false);
    });

    it("montre l'opération rapprochée, son montant corrigé, et laisse refuser", async () => {
        const wrapper = monter({
            etat: "RAPPROCHEE",
            montant: 109.23,
            rapprochement: {
                operationId: 90,
                date: "2026-11-04",
                montant: 114.02,
                nom: "CAF",
                recurrence: true,
            },
        });

        expect(wrapper.text()).toContain("Rapprochée");
        expect(wrapper.text()).toContain("Complète « CAF » du");
        expect(wrapper.text()).toMatch(/114,02\s€ → 109,23\s€/);
        // L'opération existante garde son classement : rien à choisir
        expect(wrapper.find("select").exists()).toBe(false);

        await wrapper.find(".rapprochement button").trigger("click");
        expect(wrapper.emitted("rapprocher")).toEqual([[false]]);
    });

    it("propose catégorie et libellé quand le rapprochement est refusé", () => {
        const wrapper = monter({
            etat: "RAPPROCHEE",
            rapprocher: false,
            rapprochement: {
                operationId: 90,
                date: "2026-08-31",
                montant: 60.33,
                nom: "Courses",
                recurrence: false,
            },
        });

        expect(wrapper.text()).not.toContain("Rapprochée");
        expect(wrapper.text()).toContain("Sera créée en plus de « Courses »");
        expect(wrapper.find("select").exists()).toBe(true);
        expect(wrapper.find(".rapprochement button").text()).toBe("Rapprocher");
    });
});
