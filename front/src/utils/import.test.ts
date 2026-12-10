import { describe, expect, it } from "vitest";
import type { Categorie, Libelle } from "@/types/comptes.ts";
import type { AnalyseImport, LigneAnalysee } from "@/types/imports.ts";
import {
    aCompleter,
    appliquerCategorie,
    appliquerLibelle,
    choisirLibelle,
    libellesACreer,
    lignesEcran,
    totaux,
    versSaisie,
    type LigneEcran,
} from "./import.ts";

const AUTRES_DEPENSES = 10;
const AUTRES_REVENUS = 11;

function categorie(
    id: number,
    nom: string,
    type: Categorie["type"]
): Categorie {
    return {
        id,
        nom,
        type,
        icone: null,
        couleur: null,
        fournie: true,
        masquee: false,
        archive: false,
    };
}

const categories = new Map<number, Categorie>([
    [AUTRES_DEPENSES, categorie(AUTRES_DEPENSES, "Autres dépenses", "DEPENSE")],
    [AUTRES_REVENUS, categorie(AUTRES_REVENUS, "Autres revenus", "REVENU")],
    [2, categorie(2, "Courses", "DEPENSE")],
    [3, categorie(3, "Salaire", "REVENU")],
]);

const supermarche: Libelle = {
    id: 50,
    nom: "Supermarché",
    categorieId: 2,
    fourni: true,
    masque: false,
    archive: false,
};
const prime: Libelle = { ...supermarche, id: 51, nom: "Prime", categorieId: 3 };

function ligne(
    rang: number,
    valeurs: Partial<LigneAnalysee> = {}
): LigneAnalysee {
    return {
        rang,
        identifiantBancaire: `FAB${rang}`,
        date: "2026-09-02",
        type: "DEPENSE",
        montant: 10,
        libelleBancaire: `LIGNE ${rang}`,
        etat: "NOUVELLE",
        erreur: null,
        virement: false,
        avantSoldeInitial: false,
        cochee: true,
        categorieId: AUTRES_DEPENSES,
        ...valeurs,
    };
}

function analyse(lignes: LigneAnalysee[]): AnalyseImport {
    return {
        compteId: 1,
        compteReconnu: true,
        numeroBancaire: "123",
        dateDebut: "2026-09-01",
        dateFin: "2026-09-30",
        lignes,
    };
}

function ecran(lignes: LigneAnalysee[]): LigneEcran[] {
    return lignesEcran(analyse(lignes));
}

describe("lignesEcran", () => {
    it("part de la catégorie proposée et sans libellé", () => {
        const [l] = ecran([ligne(1)]);

        expect(l.categorieId).toBe(AUTRES_DEPENSES);
        expect(l.libelleTexte).toBe("");
        expect(l.libelle).toBeNull();
    });

    it("garde le classement choisi quand l'analyse est relancée", () => {
        const avant = ecran([ligne(1), ligne(2)]);
        choisirLibelle(avant[0], "Supermarché", supermarche, categories);
        avant[0].cochee = false;

        const apres = lignesEcran(
            analyse([
                ligne(1),
                ligne(2, { etat: "DEJA_IMPORTEE", cochee: false }),
            ]),
            avant
        );

        expect(apres[0].libelle).toEqual(supermarche);
        expect(apres[0].categorieId).toBe(2);
        expect(apres[0].cochee).toBe(true);
        expect(apres[1].etat).toBe("DEJA_IMPORTEE");
    });
});

describe("totaux", () => {
    it("ne compte que les lignes cochées et nouvelles, au centime", () => {
        const lignes = ecran([
            ligne(1, { montant: 0.1 }),
            ligne(2, { montant: 0.2 }),
            ligne(3, {
                type: "REVENU",
                montant: 2100,
                categorieId: AUTRES_REVENUS,
            }),
            ligne(4, { cochee: false, virement: true, montant: 200 }),
            ligne(5, { etat: "DEJA_IMPORTEE", montant: 50 }),
            ligne(6, { etat: "ERREUR", montant: null, date: null, type: null }),
        ]);

        expect(totaux(lignes)).toEqual({
            nombre: 3,
            depenses: 0.3,
            revenus: 2100,
        });
    });
});

describe("aCompleter", () => {
    const parDefaut = new Set([AUTRES_DEPENSES, AUTRES_REVENUS]);

    it("retient les lignes nouvelles encore en « Autres » et sans libellé", () => {
        const [autres, classee, avecLibelle, deja] = ecran([
            ligne(1),
            ligne(2, { categorieId: 2 }),
            ligne(3),
            ligne(4, { etat: "DEJA_IMPORTEE" }),
        ]);
        avecLibelle.libelleTexte = "Boulangerie";

        expect(aCompleter(autres, parDefaut)).toBe(true);
        expect(aCompleter(classee, parDefaut)).toBe(false);
        expect(aCompleter(avecLibelle, parDefaut)).toBe(false);
        expect(aCompleter(deja, parDefaut)).toBe(false);
    });
});

describe("choisirLibelle", () => {
    it("prend la catégorie du libellé si elle a le sens de la ligne", () => {
        const [depense] = ecran([ligne(1)]);

        choisirLibelle(depense, "Supermarché", supermarche, categories);
        expect(depense.categorieId).toBe(2);

        choisirLibelle(depense, "Prime", prime, categories);
        expect(depense.categorieId).toBe(2);
        expect(depense.libelle).toEqual(prime);
    });
});

describe("actions groupées", () => {
    it("appliquent une catégorie aux seules lignes cochées du même sens", () => {
        const lignes = ecran([
            ligne(1),
            ligne(2, { cochee: false }),
            ligne(3, { type: "REVENU", categorieId: AUTRES_REVENUS }),
            ligne(4, { etat: "DEJA_IMPORTEE" }),
        ]);

        const resultat = appliquerCategorie(lignes, categories.get(2)!);

        expect(resultat).toEqual({ modifiees: 1, ignorees: 1 });
        expect(lignes.map((l) => l.categorieId)).toEqual([
            2,
            AUTRES_DEPENSES,
            AUTRES_REVENUS,
            AUTRES_DEPENSES,
        ]);
    });

    it("appliquent un libellé existant ou nouveau", () => {
        const lignes = ecran([
            ligne(1),
            ligne(2, { type: "REVENU", categorieId: AUTRES_REVENUS }),
        ]);

        expect(
            appliquerLibelle(lignes, "Supermarché", supermarche, categories)
        ).toEqual({
            modifiees: 1,
            ignorees: 1,
        });
        expect(lignes[0].categorieId).toBe(2);

        expect(appliquerLibelle(lignes, "Divers", null, categories)).toEqual({
            modifiees: 2,
            ignorees: 0,
        });
        expect(lignes[1].libelleTexte).toBe("Divers");
    });
});

describe("libellesACreer et versSaisie", () => {
    it("crée chaque nouveau libellé une fois et envoie son id", () => {
        const lignes = ecran([
            ligne(1),
            ligne(2),
            ligne(3),
            ligne(4, { cochee: false }),
        ]);
        lignes[0].libelleTexte = "  Marché  du   dimanche ";
        lignes[1].libelleTexte = "marché du dimanche";
        choisirLibelle(lignes[2], "Supermarché", supermarche, categories);
        lignes[3].libelleTexte = "Non cochée";

        expect(libellesACreer(lignes)).toEqual([
            { nom: "Marché du dimanche", categorieId: AUTRES_DEPENSES },
        ]);

        const saisie = versSaisie(
            lignes,
            new Map([["marché du dimanche", 77]])
        );
        expect(saisie).toEqual([
            {
                identifiantBancaire: "FAB1",
                date: "2026-09-02",
                type: "DEPENSE",
                montant: 10,
                libelleBancaire: "LIGNE 1",
                categorieId: AUTRES_DEPENSES,
                libelleId: 77,
            },
            expect.objectContaining({
                identifiantBancaire: "FAB2",
                libelleId: 77,
            }),
            expect.objectContaining({
                identifiantBancaire: "FAB3",
                libelleId: 50,
                categorieId: 2,
            }),
        ]);
    });

    it("refuse une ligne cochée sans catégorie", () => {
        const lignes = ecran([ligne(1, { categorieId: null })]);

        expect(() => versSaisie(lignes)).toThrow("n'a pas de catégorie");
    });
});
