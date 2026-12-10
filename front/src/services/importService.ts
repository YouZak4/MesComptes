import api from "./api";
import type {
    AnalyseImport,
    ImportSaisie,
    ResultatImport,
} from "@/types/imports.ts";

export const importService = {
    // Le fichier est lu par le back puis oublié ; sans compte, il est reconnu par son numéro bancaire
    async analyser(fichier: File, compteId?: number): Promise<AnalyseImport> {
        const formulaire = new FormData();
        formulaire.append("fichier", fichier);
        const response = await api.post<AnalyseImport>(
            "/imports/analyse",
            formulaire,
            { params: { compteId } }
        );
        return response.data;
    },

    // Toutes les lignes sont créées, ou aucune
    async importer(saisie: ImportSaisie): Promise<ResultatImport> {
        const response = await api.post<ResultatImport>("/imports", saisie);
        return response.data;
    },
};
