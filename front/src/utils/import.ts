import type { Categorie, Libelle, TypeOperation } from "@/types/comptes.ts";
import type {
    AnalyseImport,
    LigneAnalysee,
    LigneImportSaisie,
} from "@/types/imports.ts";

// Une ligne de l'écran de vérification : la ligne analysée et les choix de l'utilisateur
export interface LigneEcran extends LigneAnalysee {
    categorieId: number | null;
    // Texte du champ « Libellé » et libellé existant qu'il désigne (null : aucun, ou nouveau libellé)
    libelleTexte: string;
    libelle: Libelle | null;
    // Ligne rapprochée : vrai tant que l'utilisateur garde le rapprochement, faux s'il préfère créer l'opération
    rapprocher: boolean;
}

// Lignes nouvelles ou rapprochées : les seules qu'on peut cocher
export function importable(ligne: LigneAnalysee): boolean {
    return ligne.etat === "NOUVELLE" || ligne.etat === "RAPPROCHEE";
}

// Ligne qui complétera une opération existante au lieu d'en créer une
export function aRapprocher(ligne: LigneEcran): boolean {
    return (
        ligne.etat === "RAPPROCHEE" &&
        ligne.rapprochement !== null &&
        ligne.rapprocher
    );
}

// Ligne qui créera une opération : elle a besoin d'une catégorie
export function aClasser(ligne: LigneEcran): boolean {
    return importable(ligne) && !aRapprocher(ligne);
}

/**
 * Lignes de l'écran à partir d'une analyse. Après une nouvelle analyse (compte changé),
 * le classement déjà choisi pour une ligne est gardé ; sa case suit la nouvelle analyse.
 */
export function lignesEcran(
    analyse: AnalyseImport,
    precedentes: LigneEcran[] = []
): LigneEcran[] {
    const choix = new Map(
        precedentes
            .filter((l) => l.identifiantBancaire !== null)
            .map((l) => [l.identifiantBancaire, l])
    );
    return analyse.lignes.map((ligne) => {
        const avant =
            ligne.identifiantBancaire !== null
                ? choix.get(ligne.identifiantBancaire)
                : undefined;
        return {
            ...ligne,
            categorieId: avant?.categorieId ?? ligne.categorieId,
            libelleTexte: avant?.libelleTexte ?? "",
            libelle: avant?.libelle ?? null,
            rapprocher: avant?.rapprocher ?? true,
        };
    });
}

export interface TotauxImport {
    // Opérations à créer, et leurs totaux
    nombre: number;
    depenses: number;
    revenus: number;
    // Opérations existantes à compléter
    rapprochees: number;
}

// Lignes cochées : opérations à créer (nombre et totaux, arrondis au centime) et à rapprocher
export function totaux(lignes: LigneEcran[]): TotauxImport {
    let nombre = 0;
    let depenses = 0;
    let revenus = 0;
    let rapprochees = 0;
    for (const ligne of lignes) {
        if (!ligne.cochee || !importable(ligne) || ligne.montant === null) {
            continue;
        }
        if (aRapprocher(ligne)) {
            rapprochees++;
            continue;
        }
        nombre++;
        if (ligne.type === "REVENU") revenus += ligne.montant;
        else depenses += ligne.montant;
    }
    const arrondi = (n: number) => Math.round(n * 100) / 100;
    return {
        nombre,
        depenses: arrondi(depenses),
        revenus: arrondi(revenus),
        rapprochees,
    };
}

// « À compléter » : ligne à créer encore classée dans une catégorie « Autres … », sans libellé
export function aCompleter(
    ligne: LigneEcran,
    categoriesParDefaut: Set<number>
): boolean {
    return (
        aClasser(ligne) &&
        ligne.libelleTexte.trim() === "" &&
        (ligne.categorieId === null ||
            categoriesParDefaut.has(ligne.categorieId))
    );
}

/**
 * Choisit un libellé pour une ligne. Un libellé existant apporte sa catégorie par défaut,
 * si elle a le sens de la ligne (une dépense ne prend pas une catégorie de revenus).
 */
export function choisirLibelle(
    ligne: LigneEcran,
    texte: string,
    libelle: Libelle | null,
    categories: Map<number, Categorie>
): void {
    ligne.libelleTexte = texte;
    ligne.libelle = libelle;
    if (libelle === null) return;
    const categorie = categories.get(libelle.categorieId);
    if (categorie && categorie.type === ligne.type) {
        ligne.categorieId = categorie.id;
    }
}

export interface ResultatLot {
    modifiees: number;
    // Lignes laissées de côté car d'un autre sens que la catégorie
    ignorees: number;
}

// Action groupée : une catégorie pour les lignes cochées données, si elle a leur sens.
// Les lignes rapprochées n'en ont pas besoin : l'opération existante garde la sienne
export function appliquerCategorie(
    lignes: LigneEcran[],
    categorie: Categorie
): ResultatLot {
    let modifiees = 0;
    let ignorees = 0;
    for (const ligne of lignes) {
        if (!ligne.cochee || !aClasser(ligne)) continue;
        if (ligne.type !== categorie.type) {
            ignorees++;
            continue;
        }
        ligne.categorieId = categorie.id;
        modifiees++;
    }
    return { modifiees, ignorees };
}

// Action groupée : un libellé (existant ou nouveau) pour les lignes cochées données
export function appliquerLibelle(
    lignes: LigneEcran[],
    texte: string,
    libelle: Libelle | null,
    categories: Map<number, Categorie>
): ResultatLot {
    let modifiees = 0;
    let ignorees = 0;
    const categorie =
        libelle !== null ? categories.get(libelle.categorieId) : undefined;
    for (const ligne of lignes) {
        if (!ligne.cochee || !aClasser(ligne)) continue;
        if (categorie && categorie.type !== ligne.type) {
            ignorees++;
            continue;
        }
        choisirLibelle(ligne, texte, libelle, categories);
        modifiees++;
    }
    return { modifiees, ignorees };
}

export function lignesAImporter(lignes: LigneEcran[]): LigneEcran[] {
    return lignes.filter((l) => l.cochee && importable(l));
}

/**
 * Lignes à envoyer au back. Une ligne rapprochée envoie l'opération qu'elle complète.
 * Un libellé tapé qui n'existe pas encore part en nouveauLibelle : le back le crée avec l'import,
 * tout ou rien. Une ligne à créer sans catégorie est refusée ici, avant tout appel.
 */
export function versSaisie(lignes: LigneEcran[]): LigneImportSaisie[] {
    return lignesAImporter(lignes).map((ligne) => {
        if (
            ligne.identifiantBancaire === null ||
            ligne.date === null ||
            ligne.type === null ||
            ligne.montant === null
        ) {
            throw new Error(
                `La ligne ${ligne.rang} ne peut pas être importée.`
            );
        }
        const ligneBancaire = {
            identifiantBancaire: ligne.identifiantBancaire,
            date: ligne.date,
            type: ligne.type as TypeOperation,
            montant: ligne.montant,
            libelleBancaire: ligne.libelleBancaire,
        };
        if (aRapprocher(ligne)) {
            return {
                ...ligneBancaire,
                categorieId: null,
                libelleId: null,
                nouveauLibelle: null,
                operationRapprocheeId: ligne.rapprochement?.operationId ?? null,
            };
        }
        if (ligne.categorieId === null) {
            throw new Error(`La ligne ${ligne.rang} n'a pas de catégorie.`);
        }
        const nom = ligne.libelleTexte.trim().replace(/\s+/g, " ");
        return {
            ...ligneBancaire,
            categorieId: ligne.categorieId,
            libelleId: ligne.libelle?.id ?? null,
            nouveauLibelle: ligne.libelle === null && nom !== "" ? nom : null,
            operationRapprocheeId: null,
        };
    });
}
