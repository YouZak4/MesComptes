import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { flushPromises, mount } from "@vue/test-utils";
import ChampLibelleComponent from "@/components/ChampLibelleComponent.vue";
import { comptesService } from "@/services/comptesService.ts";
import type { Libelle } from "@/types/comptes.ts";

vi.mock("@/services/comptesService.ts", () => ({
    comptesService: { rechercherLibelles: vi.fn() },
}));

const salaire: Libelle = {
    id: 7,
    nom: "Salaire",
    categorieId: 3,
    fourni: true,
    masque: false,
    archive: false,
};

// Le parent lie texte et libellé, mais ne met ses props à jour qu'après coup, comme dans l'application
function monter() {
    const wrapper = mount(ChampLibelleComponent, {
        props: {
            id: "libelle",
            texte: "",
            libelle: null,
            "onUpdate:texte": (texte: string) => wrapper.setProps({ texte }),
            "onUpdate:libelle": (libelle: Libelle | null) =>
                wrapper.setProps({ libelle }),
        },
    });
    return wrapper;
}

function dernierLibelle(
    wrapper: ReturnType<typeof monter>
): Libelle | null | undefined {
    const emis = wrapper.emitted("update:libelle");
    return emis?.[emis.length - 1]?.[0] as Libelle | null | undefined;
}

describe("ChampLibelleComponent", () => {
    beforeEach(() => {
        vi.useFakeTimers();
        vi.mocked(comptesService.rechercherLibelles).mockResolvedValue([
            salaire,
        ]);
    });

    afterEach(() => {
        vi.useRealTimers();
        vi.clearAllMocks();
    });

    it("reconnaît un libellé existant collé d'un coup dans le champ", async () => {
        const wrapper = monter();
        await wrapper.find("input").setValue("salaire ");
        vi.advanceTimersByTime(150);
        await flushPromises();

        expect(comptesService.rechercherLibelles).toHaveBeenCalledWith(
            "salaire"
        );
        expect(dernierLibelle(wrapper)).toEqual(salaire);
    });

    it("ne reconnaît pas un nom qui ne correspond qu'en partie", async () => {
        const wrapper = monter();
        await wrapper.find("input").setValue("Salai");
        vi.advanceTimersByTime(150);
        await flushPromises();

        expect(dernierLibelle(wrapper) ?? null).toBeNull();
    });

    it("ne cherche rien quand le champ est vidé", async () => {
        const wrapper = monter();
        await wrapper.find("input").setValue("   ");
        vi.advanceTimersByTime(150);
        await flushPromises();

        expect(comptesService.rechercherLibelles).not.toHaveBeenCalled();
    });
});
