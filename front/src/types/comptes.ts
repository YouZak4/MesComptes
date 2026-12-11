// Montants : le back renvoie des BigDecimal, reçus en JSON comme des nombres
// Dates : chaînes ISO "AAAA-MM-JJ"

export type TypeOperation = "DEPENSE" | "REVENU";

export interface Compte {
    id: number;
    nom: string;
    soldeInitial: number;
    dateSoldeInitial: string;
    archive: boolean;
    solde: number;
    dernierUtilise: boolean;
    // Numéro du compte à la banque : reconnaît ses relevés importés
    numeroBancaire: string | null;
    // Compte d'épargne (livret, PEA…) : les virements vers lui comptent dans « Mis de côté »
    epargne: boolean;
}

export interface Periode {
    id: number;
    nom: string;
    dateDebut: string;
    dateFin: string;
}

export interface Categorie {
    id: number;
    nom: string;
    type: TypeOperation;
    icone: string | null;
    couleur: string | null;
    fournie: boolean;
    masquee: boolean;
    archive: boolean;
}

export interface Libelle {
    id: number;
    nom: string;
    categorieId: number;
    fourni: boolean;
    masque: boolean;
    archive: boolean;
}

// L'autre compte d'un virement, vu depuis l'un de ses côtés
export interface CompteLie {
    id: number;
    nom: string;
}

// Un côté de virement n'a ni catégorie ni libellé : type DEPENSE pour la sortie, REVENU pour l'entrée
export interface Operation {
    id: number;
    compteId: number;
    date: string;
    type: TypeOperation;
    montant: number;
    categorieId: number | null;
    libelleId: number | null;
    note: string | null;
    recurrenceId: number | null;
    // Texte de la banque, si l'opération vient d'un relevé importé
    libelleBancaire: string | null;
    // Renseignés pour un côté de virement
    virementId: number | null;
    compteLie: CompteLie | null;
}

// Virement entre deux comptes de l'utilisateur : une sortie et une entrée liées, de même montant
export interface Virement {
    id: number;
    montant: number;
    sortie: Operation;
    entree: Operation;
}

// Date vide : aujourd'hui. Les deux côtés prennent la date et la note saisies
export interface VirementSaisie {
    compteDepartId: number;
    compteArriveeId: number;
    montant: number;
    date: string;
    note: string | null;
}

// Montant et comptes ; date et note se modifient côté par côté (modifierOperation)
export interface VirementModification {
    compteDepartId: number;
    compteArriveeId: number;
    montant: number;
}

export interface OperationsDissociees {
    depense: Operation;
    revenu: Operation;
}

export interface Occurrence {
    recurrenceId: number;
    date: string;
    compteId: number;
    type: TypeOperation;
    montant: number;
    categorieId: number;
    libelleId: number | null;
    note: string | null;
}

export interface TotalCategorie {
    categorieId: number;
    nom: string;
    type: TypeOperation;
    icone: string | null;
    couleur: string | null;
    total: number;
    totalPrecedent: number;
    ecart: number;
}

export interface TableauDeBord {
    periode: Periode;
    periodePrecedenteId: number | null;
    periodeSuivanteId: number | null;
    compteId: number | null;
    revenus: number;
    depenses: number;
    solde: number;
    // Un seul compte : net des virements de la période (entrées - sorties) ; null sur tous les comptes
    virements: number | null;
    // Tous les comptes : mis de côté sur les comptes d'épargne (négatif : repris) ; null sans compte d'épargne
    misDeCote: number | null;
    parCategorie: TotalCategorie[];
    aVenir: Occurrence[];
    soldePrevu: number;
    soldeComptesFinPeriode: number;
    dernieresOperations: Operation[];
}

// Côté de virement : ni catégorie ni libellé ; le montant change aussi l'autre côté
export interface OperationSaisie {
    compteId: number;
    date: string;
    montant: number;
    categorieId: number | null;
    libelleId: number | null;
    note: string | null;
}

export type Frequence = "MENSUELLE" | "ANNUELLE";

export interface FiltreOperations {
    periodeId?: number;
    compteId?: number;
    categorieId?: number;
    libelleId?: number;
    q?: string;
    // true : seulement les côtés de virement
    virements?: boolean;
}

export interface Recurrence {
    id: number;
    compteId: number;
    type: TypeOperation;
    montant: number;
    categorieId: number;
    libelleId: number | null;
    note: string | null;
    frequence: Frequence;
    // 1 à 31 ; un jour absent du mois devient le dernier jour du mois
    jour: number;
    dateDebut: string;
    dateFin: string | null;
    prochaineOccurrence: string;
    // Faux une fois la date de fin dépassée (récurrence arrêtée, prêt remboursé)
    active: boolean;
}

// Une récurrence annuelle tombe chaque année dans le mois de sa date de début
export interface RecurrenceSaisie {
    compteId: number;
    montant: number;
    categorieId: number;
    libelleId: number | null;
    note: string | null;
    frequence: Frequence;
    jour: number;
    dateDebut: string;
    dateFin: string | null;
}

// archive : ignoré à la création ; true archive, false désarchive, absent garde l'état actuel
// numeroBancaire : absent garde le numéro actuel, vide le retire
export interface CompteSaisie {
    nom: string;
    soldeInitial: number;
    dateSoldeInitial: string;
    archive?: boolean;
    numeroBancaire?: string;
    // Absent : faux à la création, inchangé en modification
    epargne?: boolean;
}

// Nom vide : mois de la date de fin
export interface PeriodeSaisie {
    nom: string | null;
    dateDebut: string;
    dateFin: string;
}

// archive : comme pour CompteSaisie
export interface CategorieSaisie {
    nom: string;
    type: TypeOperation;
    icone: string | null;
    couleur: string | null;
    archive?: boolean;
}

// archive : comme pour CompteSaisie
export interface LibelleSaisie {
    nom: string;
    categorieId: number;
    archive?: boolean;
}

// Éléments fournis (communs à tous) que l'utilisateur peut masquer
export type TypeMasquable = "categorie" | "libelle";
