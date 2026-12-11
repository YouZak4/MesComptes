import type { Compte, Operation } from "@/types/comptes.ts";

// Virements entre deux comptes de l'utilisateur (docs/explanation/virements-entre-comptes.md)

type CoteDeVirement = Pick<Operation, "type" | "virementId" | "compteLie">;

export function estUnVirement(op: Pick<Operation, "virementId">): boolean {
    return op.virementId !== null && op.virementId !== undefined;
}

// Titre d'un côté de virement : « Vers Livret A » pour la sortie, « Depuis Compte courant » pour l'entrée
export function titreVirement(op: CoteDeVirement): string {
    const autre = op.compteLie?.nom ?? "un autre compte";
    return op.type === "DEPENSE" ? `Vers ${autre}` : `Depuis ${autre}`;
}

// Un virement demande deux comptes non archivés
export function peutVirer(comptes: Pick<Compte, "archive">[]): boolean {
    return comptes.filter((c) => !c.archive).length >= 2;
}

// Chiffre « Mis de côté » du tableau de bord : négatif, il devient « Repris sur l'épargne »
export function libelleMisDeCote(misDeCote: number): string {
    return misDeCote < 0 ? "Repris sur l'épargne" : "Mis de côté";
}

// Ligne « Virements » d'un compte : ce qui est parti vers ses autres comptes, ou en est venu
export function libelleVirementsNets(net: number): string {
    if (net < 0) return "vers vos autres comptes";
    if (net > 0) return "depuis vos autres comptes";
    return "les entrées et les sorties s'équilibrent";
}
