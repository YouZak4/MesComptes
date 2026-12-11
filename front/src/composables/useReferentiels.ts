import { computed, ref } from "vue";
import { comptesService } from "@/services/comptesService.ts";
import type { Categorie, Compte, Libelle, Operation } from "@/types/comptes.ts";
import { titreVirement } from "@/utils/virements.ts";

// Opération, occurrence à venir ou récurrence : tout ce qui porte un compte, une catégorie, un libellé et une note.
// Seule une opération importée a un libellé bancaire ; seul un côté de virement a un virement et un compte lié
type Affichable = Pick<
    Operation,
    "compteId" | "categorieId" | "libelleId" | "note"
> &
    Partial<
        Pick<Operation, "libelleBancaire" | "type" | "virementId" | "compteLie">
    >;

// Comptes, catégories et libellés de l'utilisateur, pour afficher des opérations qui ne portent que des ids
export function useReferentiels() {
    const comptes = ref<Compte[]>([]);
    const categories = ref(new Map<number, Categorie>());
    const libelles = ref(new Map<number, Libelle>());

    async function chargerReferentiels() {
        const [listeComptes, listeCategories, listeLibelles] =
            await Promise.all([
                comptesService.getComptes(),
                comptesService.getCategories(),
                comptesService.getLibelles(),
            ]);
        comptes.value = listeComptes;
        categories.value = new Map(listeCategories.map((c) => [c.id, c]));
        libelles.value = new Map(listeLibelles.map((l) => [l.id, l]));
    }

    const nomsComptes = computed(
        () => new Map(comptes.value.map((c) => [c.id, c.nom]))
    );

    // Côté de virement : « Vers … » ou « Depuis … ». Sinon le libellé s'il y en a un, sinon la catégorie
    function titre(op: Affichable): string {
        if (op.virementId != null && op.type) {
            return titreVirement({
                type: op.type,
                virementId: op.virementId,
                compteLie: op.compteLie ?? null,
            });
        }
        if (op.libelleId !== null) {
            const libelle = libelles.value.get(op.libelleId);
            if (libelle) return libelle.nom;
        }
        return (
            (op.categorieId !== null
                ? categories.value.get(op.categorieId)?.nom
                : undefined) ?? "Opération"
        );
    }

    // Pour la pastille (icône et couleurs) d'une opération ; aucune pour un côté de virement
    function categorie(categorieId: number | null): Categorie | undefined {
        return categorieId === null
            ? undefined
            : categories.value.get(categorieId);
    }

    // Catégorie (seulement si le titre est un libellé), compte (si demandé), note et libellé bancaire
    function details(op: Affichable, avecCompte: boolean): string {
        const morceaux: string[] = [];
        if (
            op.libelleId !== null &&
            op.categorieId !== null &&
            libelles.value.has(op.libelleId)
        ) {
            const categorie = categories.value.get(op.categorieId);
            if (categorie) morceaux.push(categorie.nom);
        }
        if (avecCompte) {
            const compte = nomsComptes.value.get(op.compteId);
            if (compte) morceaux.push(compte);
        }
        if (op.note) morceaux.push(op.note);
        if (op.libelleBancaire) morceaux.push(op.libelleBancaire);
        return morceaux.join(" · ");
    }

    return {
        comptes,
        categories,
        libelles,
        nomsComptes,
        chargerReferentiels,
        titre,
        categorie,
        details,
    };
}
