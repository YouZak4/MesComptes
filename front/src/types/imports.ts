import type { TypeOperation } from "@/types/comptes.ts";

// Import de relevés OFX : DTO du back (docs/reference/api/imports.md)

export type EtatLigneImport =
    "NOUVELLE" | "DEJA_IMPORTEE" | "RAPPROCHEE" | "ERREUR";

// Opération déjà sur le compte qu'une ligne rapprochée complète au lieu d'en créer une
export interface Rapprochement {
    operationId: number;
    date: string;
    // Montant actuel : remplacé par celui de la banque s'il diffère (récurrence)
    montant: number;
    // Libellé de l'opération, à défaut sa catégorie
    nom: string;
    recurrence: boolean;
}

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
    // État RAPPROCHEE : l'opération existante proposée
    rapprochement: Rapprochement | null;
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
    // Nul pour une ligne rapprochée : l'opération existante garde la sienne
    categorieId: number | null;
    libelleId: number | null;
    // Libellé tapé qui n'existe pas encore : créé par le back avec l'import
    nouveauLibelle: string | null;
    // Opération existante à compléter au lieu d'en créer une
    operationRapprocheeId: number | null;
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
    rapprochees: number;
    dateMin: string | null;
    dateMax: string | null;
}
