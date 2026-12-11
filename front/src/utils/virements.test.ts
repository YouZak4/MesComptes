import { describe, expect, it } from "vitest";
import {
    estUnVirement,
    libelleMisDeCote,
    libelleVirementsNets,
    peutVirer,
    titreVirement,
} from "@/utils/virements.ts";

const livret = { id: 2, nom: "Livret A" };

describe("estUnVirement", () => {
    it("reconnaît un côté de virement à son virement", () => {
        expect(estUnVirement({ virementId: 7 })).toBe(true);
        expect(estUnVirement({ virementId: null })).toBe(false);
    });
});

describe("titreVirement", () => {
    it("nomme le compte d'arrivée pour une sortie", () => {
        expect(
            titreVirement({ type: "DEPENSE", virementId: 7, compteLie: livret })
        ).toBe("Vers Livret A");
    });

    it("nomme le compte de départ pour une entrée", () => {
        expect(
            titreVirement({ type: "REVENU", virementId: 7, compteLie: livret })
        ).toBe("Depuis Livret A");
    });

    it("reste lisible si l'autre compte manque", () => {
        expect(
            titreVirement({ type: "DEPENSE", virementId: 7, compteLie: null })
        ).toBe("Vers un autre compte");
    });
});

describe("peutVirer", () => {
    it("demande deux comptes non archivés", () => {
        expect(peutVirer([{ archive: false }])).toBe(false);
        expect(peutVirer([{ archive: false }, { archive: true }])).toBe(false);
        expect(peutVirer([{ archive: false }, { archive: false }])).toBe(true);
    });
});

describe("libelleMisDeCote", () => {
    it("parle de ce qui est mis de côté, ou repris s'il est négatif", () => {
        expect(libelleMisDeCote(400)).toBe("Mis de côté");
        expect(libelleMisDeCote(0)).toBe("Mis de côté");
        expect(libelleMisDeCote(-200)).toBe("Repris sur l'épargne");
    });
});

describe("libelleVirementsNets", () => {
    it("dit dans quel sens l'argent est allé", () => {
        expect(libelleVirementsNets(-500)).toBe("vers vos autres comptes");
        expect(libelleVirementsNets(500)).toBe("depuis vos autres comptes");
        expect(libelleVirementsNets(0)).toBe(
            "les entrées et les sorties s'équilibrent"
        );
    });
});
