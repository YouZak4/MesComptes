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
}

// Même règle que le back pour les noms : sans tenir compte des majuscules ni des espaces en trop
export function normaliserNom(nom: string): string {
    return nom.trim().replace(/\s+/g, " ").toLowerCase();
}

// Seules les lignes nouvelles peuvent être importées
export function importable(ligne: LigneAnalysee): boolean {
    return ligne.etat === "NOUVELLE";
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
        };
    });
}

export interface TotauxImport {
    nombre: number;
    depenses: number;
    revenus: number;
}

// Lignes cochées et importables : leur nombre et leurs totaux, arrondis au centime
export function totaux(lignes: LigneEcran[]): TotauxImport {
    let nombre = 0;
    let depenses = 0;
    let revenus = 0;
    for (const ligne of lignes) {
        if (!ligne.cochee || !importable(ligne) || ligne.montant === null) {
            continue;
        }
        nombre++;
        if (ligne.type === "REVENU") revenus += ligne.montant;
        else depenses += ligne.montant;
    }
    const arrondi = (n: number) => Math.round(n * 100) / 100;
    return { nombre, depenses: arrondi(depenses), revenus: arrondi(revenus) };
}

// « À compléter » : ligne importable encore classée dans une catégorie « Autres … », sans libellé
export function aCompleter(
    ligne: LigneEcran,
    categoriesParDefaut: Set<number>
): boolean {
    return (
        importable(ligne) &&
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

// Action groupée : une catégorie pour les lignes cochées données, si elle a leur sens
export function appliquerCategorie(
    lignes: LigneEcran[],
    categorie: Categorie
): ResultatLot {
    let modifiees = 0;
    let ignorees = 0;
    for (const ligne of lignes) {
        if (!ligne.cochee || !importable(ligne)) continue;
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
        if (!ligne.cochee || !importable(ligne)) continue;
        if (categorie && categorie.type !== ligne.type) {
            ignorees++;
            continue;
        }
        choisirLibelle(ligne, texte, libelle, categories);
        modifiees++;
    }
    return { modifiees, ignorees };
}

// Libellés tapés qui n'existent pas encore : un par nom, avec la catégorie de sa première ligne
export function libellesACreer(
    lignes: LigneEcran[]
): { nom: string; categorieId: number }[] {
    const aCreer = new Map<string, { nom: string; categorieId: number }>();
    for (const ligne of lignesAImporter(lignes)) {
        const nom = ligne.libelleTexte.trim().replace(/\s+/g, " ");
        if (nom === "" || ligne.libelle !== null) continue;
        const cle = normaliserNom(nom);
        if (!aCreer.has(cle) && ligne.categorieId !== null) {
            aCreer.set(cle, { nom, categorieId: ligne.categorieId });
        }
    }
    return [...aCreer.values()];
}

export function lignesAImporter(lignes: LigneEcran[]): LigneEcran[] {
    return lignes.filter((l) => l.cochee && importable(l));
}

/**
 * Lignes à envoyer au back. libellesCrees donne l'id des libellés créés juste avant,
 * par nom normalisé. Une ligne sans catégorie est refusée ici, avant tout appel.
 */
export function versSaisie(
    lignes: LigneEcran[],
    libellesCrees: Map<string, number> = new Map()
): LigneImportSaisie[] {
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
        if (ligne.categorieId === null) {
            throw new Error(`La ligne ${ligne.rang} n'a pas de catégorie.`);
        }
        const nom = normaliserNom(ligne.libelleTexte);
        return {
            identifiantBancaire: ligne.identifiantBancaire,
            date: ligne.date,
            type: ligne.type as TypeOperation,
            montant: ligne.montant,
            libelleBancaire: ligne.libelleBancaire,
            categorieId: ligne.categorieId,
            libelleId:
                ligne.libelle?.id ??
                (nom === "" ? null : (libellesCrees.get(nom) ?? null)),
        };
    });
}
