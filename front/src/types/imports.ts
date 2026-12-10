import type { TypeOperation } from "@/types/comptes.ts";

// Import de relevés OFX : DTO du back (docs/reference/api/imports.md)

export type EtatLigneImport = "NOUVELLE" | "DEJA_IMPORTEE" | "ERREUR";

// Une ligne du relevé analysé
export interface LigneAnalysee {
    rang: number;
    // FITID, ou empreinte s'il manque : renvoyé tel quel à l'import
    identifiantBancaire: string | null;
    // date, type et montant sont nuls pour une ligne en erreur
    date: string | null;
    type: TypeOperation | null;
    montant: number | null;
    libelleBancaire: string | null;
    etat: EtatLigneImport;
    erreur: string | null;
    // « Virement ? » : décochée par défaut
    virement: boolean;
    // Datée avant la date du solde initial du compte : hors du solde
    avantSoldeInitial: boolean;
    cochee: boolean;
    // « Autres dépenses » ou « Autres revenus »
    categorieId: number | null;
}

export interface AnalyseImport {
    // Nul si le compte n'est ni choisi ni reconnu : l'analyse est à relancer avec le compte
    compteId: number | null;
    compteReconnu: boolean;
    numeroBancaire: string | null;
    dateDebut: string | null;
    dateFin: string | null;
    lignes: LigneAnalysee[];
}

export interface LigneImportSaisie {
    identifiantBancaire: string;
    date: string;
    type: TypeOperation;
    montant: number;
    libelleBancaire: string | null;
    categorieId: number;
    libelleId: number | null;
}

// numeroBancaire : mémorisé sur le compte (« Reconnaître ce relevé la prochaine fois »)
export interface ImportSaisie {
    compteId: number;
    numeroBancaire?: string;
    lignes: LigneImportSaisie[];
}

export interface ResultatImport {
    creees: number;
    dejaPresentes: number;
    dateMin: string | null;
    dateMax: string | null;
}
