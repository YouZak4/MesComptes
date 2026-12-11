import api from "./api";
import type {
    Categorie,
    CategorieSaisie,
    Compte,
    CompteSaisie,
    FiltreOperations,
    Frequence,
    Libelle,
    LibelleSaisie,
    Operation,
    OperationSaisie,
    OperationsDissociees,
    Periode,
    PeriodeSaisie,
    Recurrence,
    RecurrenceSaisie,
    TableauDeBord,
    TypeMasquable,
    Virement,
    VirementModification,
    VirementSaisie,
} from "@/types/comptes.ts";

export const comptesService = {
    async getComptes(): Promise<Compte[]> {
        const response = await api.get<Compte[]>("/comptes");
        return response.data;
    },

    async getCategories(): Promise<Categorie[]> {
        const response = await api.get<Categorie[]>("/categories");
        return response.data;
    },

    async getLibelles(): Promise<Libelle[]> {
        const response = await api.get<Libelle[]>("/libelles");
        return response.data;
    },

    // Autocomplétion : les libellés visibles contenant le texte, les plus utilisés d'abord
    async rechercherLibelles(texte: string): Promise<Libelle[]> {
        const response = await api.get<Libelle[]>("/libelles", {
            params: { q: texte },
        });
        return response.data;
    },

    // Libellé personnel créé à la volée depuis la saisie
    async creerLibelle(nom: string, categorieId: number): Promise<Libelle> {
        const response = await api.post<Libelle>("/libelles", {
            nom,
            categorieId,
        });
        return response.data;
    },

    async creerOperation(saisie: OperationSaisie): Promise<Operation> {
        const response = await api.post<Operation>("/operations", saisie);
        return response.data;
    },

    // ── Virements entre comptes ──

    async creerVirement(saisie: VirementSaisie): Promise<Virement> {
        const response = await api.post<Virement>("/virements", saisie);
        return response.data;
    },

    // Montant et comptes ; changer un compte déplace le côté correspondant
    async modifierVirement(
        id: number,
        saisie: VirementModification
    ): Promise<Virement> {
        const response = await api.put<Virement>(`/virements/${id}`, saisie);
        return response.data;
    },

    // Supprime les deux côtés
    async supprimerVirement(id: number): Promise<void> {
        await api.delete(`/virements/${id}`);
    },

    // La sortie devient une dépense, l'entrée un revenu, dans les catégories choisies
    async dissocierVirement(
        id: number,
        categorieSortieId: number,
        categorieEntreeId: number
    ): Promise<OperationsDissociees> {
        const response = await api.post<OperationsDissociees>(
            `/virements/${id}/dissocier`,
            { categorieSortieId, categorieEntreeId }
        );
        return response.data;
    },

    async getPeriodes(): Promise<Periode[]> {
        const response = await api.get<Periode[]>("/periodes");
        return response.data;
    },

    // Opérations les plus récentes d'abord ; chaque filtre est facultatif
    async getOperations(filtre: FiltreOperations): Promise<Operation[]> {
        const response = await api.get<Operation[]>("/operations", {
            params: filtre,
        });
        return response.data;
    },

    async modifierOperation(
        id: number,
        saisie: OperationSaisie
    ): Promise<Operation> {
        const response = await api.put<Operation>(`/operations/${id}`, saisie);
        return response.data;
    },

    async supprimerOperation(id: number): Promise<void> {
        await api.delete(`/operations/${id}`);
    },

    // « Répéter chaque mois » : l'opération devient la première occurrence d'une récurrence
    async repeterOperation(
        id: number,
        frequence: Frequence = "MENSUELLE"
    ): Promise<void> {
        await api.post(`/operations/${id}/repeter`, null, {
            params: { frequence },
        });
    },

    async creerPeriode(dateDebut: string, dateFin: string): Promise<Periode> {
        const response = await api.post<Periode>("/periodes", {
            dateDebut,
            dateFin,
        });
        return response.data;
    },

    // Sans période : celle qui contient aujourd'hui, sinon la dernière. Sans compte : tous les comptes
    async getTableauDeBord(
        periodeId?: number,
        compteId?: number
    ): Promise<TableauDeBord> {
        const response = await api.get<TableauDeBord>("/tableau-de-bord", {
            params: { periodeId, compteId },
        });
        return response.data;
    },

    // Arrêtées comprises, triées par jour du mois
    async getRecurrences(): Promise<Recurrence[]> {
        const response = await api.get<Recurrence[]>("/recurrences");
        return response.data;
    },

    // Les opérations déjà échues depuis la date de début sont créées tout de suite
    async creerRecurrence(saisie: RecurrenceSaisie): Promise<Recurrence> {
        const response = await api.post<Recurrence>("/recurrences", saisie);
        return response.data;
    },

    // Ne touche que les occurrences futures
    async modifierRecurrence(
        id: number,
        saisie: RecurrenceSaisie
    ): Promise<Recurrence> {
        const response = await api.put<Recurrence>(
            `/recurrences/${id}`,
            saisie
        );
        return response.data;
    },

    // La récurrence arrêtée (l'historique reste), ou null si elle n'avait rien généré et a été supprimée
    async arreterRecurrence(id: number): Promise<Recurrence | null> {
        const response = await api.delete<Recurrence>(`/recurrences/${id}`);
        return response.status === 204 ? null : response.data;
    },

    // ── Réglages ──

    async creerCompte(saisie: CompteSaisie): Promise<Compte> {
        const response = await api.post<Compte>("/comptes", saisie);
        return response.data;
    },

    // archive : true archive, false désarchive, absent garde l'état actuel
    async modifierCompte(id: number, saisie: CompteSaisie): Promise<Compte> {
        const response = await api.put<Compte>(`/comptes/${id}`, saisie);
        return response.data;
    },

    // Le compte archivé s'il a des opérations, null s'il a été supprimé
    async supprimerCompte(id: number): Promise<Compte | null> {
        const response = await api.delete<Compte>(`/comptes/${id}`);
        return response.status === 204 ? null : response.data;
    },

    // Sans dates : la période qui suit la dernière, d'un mois
    async ajouterPeriodeSuivante(): Promise<Periode> {
        const response = await api.post<Periode>("/periodes", {});
        return response.data;
    },

    // Déplacer une limite déplace aussi celle de la période voisine
    async modifierPeriode(id: number, saisie: PeriodeSaisie): Promise<Periode> {
        const response = await api.put<Periode>(`/periodes/${id}`, saisie);
        return response.data;
    },

    async creerCategorie(saisie: CategorieSaisie): Promise<Categorie> {
        const response = await api.post<Categorie>("/categories", saisie);
        return response.data;
    },

    async modifierCategorie(
        id: number,
        saisie: CategorieSaisie
    ): Promise<Categorie> {
        const response = await api.put<Categorie>(`/categories/${id}`, saisie);
        return response.data;
    },

    // La catégorie archivée si elle est utilisée, null si elle a été supprimée
    async supprimerCategorie(id: number): Promise<Categorie | null> {
        const response = await api.delete<Categorie>(`/categories/${id}`);
        return response.status === 204 ? null : response.data;
    },

    async modifierLibelle(id: number, saisie: LibelleSaisie): Promise<Libelle> {
        const response = await api.put<Libelle>(`/libelles/${id}`, saisie);
        return response.data;
    },

    // Le libellé archivé s'il est utilisé, null s'il a été supprimé
    async supprimerLibelle(id: number): Promise<Libelle | null> {
        const response = await api.delete<Libelle>(`/libelles/${id}`);
        return response.status === 204 ? null : response.data;
    },

    // Cache un élément fourni (catégorie ou libellé) ; afficher le fait réapparaître
    async masquer(type: TypeMasquable, id: number): Promise<void> {
        await api.put(`/masquages/${type}/${id}`);
    },

    async afficher(type: TypeMasquable, id: number): Promise<void> {
        await api.delete(`/masquages/${type}/${id}`);
    },
};
