<script setup lang="ts">
import { computed } from "vue";
import { ArrowLeftRight, CircleAlert, History, Link2 } from "@lucide/vue";
import ChampLibelleComponent from "@/components/ChampLibelleComponent.vue";
import type { Categorie, Libelle } from "@/types/comptes.ts";
import { aRapprocher, importable, type LigneEcran } from "@/utils/import.ts";
import {
    formatDateCourte,
    formatMontant,
    formatMontantSigne,
} from "@/utils/format.ts";

// Une ligne de l'écran de vérification d'un relevé. Le parent garde les lignes et applique les choix
const props = defineProps<{
    ligne: LigneEcran;
    // Catégories proposées pour le sens de la ligne
    categories: Categorie[];
}>();

const emit = defineEmits<{
    cocher: [cochee: boolean];
    categorie: [categorieId: number];
    libelle: [texte: string, libelle: Libelle | null];
    rapprocher: [rapprocher: boolean];
}>();

const peutImporter = computed(() => importable(props.ligne));
const rapprochee = computed(() => aRapprocher(props.ligne));

// « Loyer » du 31/08 (récurrence)
const operationExistante = computed(() => {
    const r = props.ligne.rapprochement;
    if (r === null) return "";
    return `« ${r.nom} » du ${formatDateCourte(r.date)}${r.recurrence ? " (récurrence)" : ""}`;
});

// Montant de la récurrence corrigé par celui de la banque
const montantCorrige = computed(() => {
    const r = props.ligne.rapprochement;
    return r !== null &&
        props.ligne.montant !== null &&
        r.montant !== props.ligne.montant
        ? r.montant
        : null;
});

// Le champ « Libellé » écrit dans ses deux modèles : chacun renvoie l'état complet au parent
const texteLibelle = computed({
    get: () => props.ligne.libelleTexte,
    set: (texte: string) => emit("libelle", texte, props.ligne.libelle),
});
const libelleChoisi = computed({
    get: () => props.ligne.libelle,
    set: (libelle: Libelle | null) =>
        emit("libelle", props.ligne.libelleTexte, libelle),
});

const intitule = computed(
    () => props.ligne.libelleBancaire ?? "Opération sans libellé"
);
</script>

<template>
    <li
        class="ligne-import"
        :class="{ grisee: !peutImporter, decochee: !ligne.cochee }"
    >
        <input
            type="checkbox"
            class="case"
            :checked="ligne.cochee && peutImporter"
            :disabled="!peutImporter"
            :aria-label="`Importer « ${intitule} »`"
            @change="
                emit('cocher', ($event.target as HTMLInputElement).checked)
            "
        />
        <div class="texte">
            <!-- Texte de la banque : affiché tel quel, jamais interprété comme du HTML -->
            <span class="libelle-bancaire">{{ intitule }}</span>
            <span class="meta">
                <template v-if="ligne.date">
                    {{ formatDateCourte(ligne.date) }}
                </template>
                <span v-if="ligne.etat === 'DEJA_IMPORTEE'" class="badge">
                    Déjà importée
                </span>
                <span
                    v-else-if="rapprochee"
                    class="badge"
                    title="Cette opération existe déjà : la ligne du relevé la complète au lieu d'en créer une seconde."
                >
                    <Link2 aria-hidden="true" />
                    Rapprochée
                </span>
                <span
                    v-else-if="ligne.etat === 'ERREUR'"
                    class="badge badge-danger"
                >
                    <CircleAlert aria-hidden="true" />
                    Illisible
                </span>
                <span
                    v-if="ligne.virement && peutImporter && !rapprochee"
                    class="badge badge-alerte"
                    title="Ressemble à un virement entre vos comptes : décochée pour ne pas compter deux fois la somme. Cochez-la pour l'importer comme une opération ordinaire."
                >
                    <ArrowLeftRight aria-hidden="true" />
                    Virement ?
                </span>
                <span
                    v-if="ligne.avantSoldeInitial && peutImporter"
                    class="badge"
                    title="Datée avant la date du solde initial du compte : importée, elle ne compte pas dans son solde."
                >
                    <History aria-hidden="true" />
                    Hors solde
                </span>
            </span>
        </div>
        <span
            v-if="ligne.montant !== null && ligne.type !== null"
            class="montant num"
            :class="{ positif: ligne.type === 'REVENU' }"
        >
            {{ formatMontantSigne(ligne.montant, ligne.type) }}
        </span>

        <p v-if="ligne.erreur" class="erreur">{{ ligne.erreur }}</p>

        <!-- Rapprochement : l'opération existante, et le choix de la garder ou d'en créer une autre -->
        <div
            v-if="ligne.rapprochement && peutImporter && ligne.cochee"
            class="rapprochement"
        >
            <p v-if="rapprochee" class="aide">
                Complète {{ operationExistante }}
                <template v-if="montantCorrige !== null">
                    · montant corrigé : {{ formatMontant(montantCorrige) }} →
                    {{ formatMontant(ligne.montant ?? 0) }}
                </template>
            </p>
            <p v-else class="aide">
                Sera créée en plus de {{ operationExistante }}
            </p>
            <button
                type="button"
                class="btn btn-discret"
                @click="emit('rapprocher', !rapprochee)"
            >
                {{ rapprochee ? "Créer une autre opération" : "Rapprocher" }}
            </button>
        </div>

        <div
            v-if="peutImporter && ligne.cochee && !rapprochee"
            class="classement"
        >
            <label class="champ">
                Catégorie
                <select
                    :value="ligne.categorieId ?? ''"
                    @change="
                        emit(
                            'categorie',
                            Number(($event.target as HTMLSelectElement).value)
                        )
                    "
                >
                    <option v-for="c in categories" :key="c.id" :value="c.id">
                        {{ c.nom }}
                    </option>
                </select>
            </label>
            <ChampLibelleComponent
                :id="`import-libelle-${ligne.rang}`"
                v-model:texte="texteLibelle"
                v-model:libelle="libelleChoisi"
            />
        </div>
    </li>
</template>

<style scoped>
.ligne-import {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px 12px;
    padding: 12px 0;
    border-top: 1px solid var(--trait);
}

.ligne-import:first-child {
    border-top: none;
}

.texte {
    flex: 1 1 0;
    display: flex;
    flex-direction: column;
    gap: 4px;
    min-width: 0;
}

.libelle-bancaire {
    font-weight: 700;
    overflow-wrap: anywhere;
}

.meta {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px 8px;
}

.montant {
    margin-left: auto;
    font-weight: 800;
    white-space: nowrap;
}

.grisee .texte,
.grisee .montant,
.decochee .montant {
    opacity: 0.55;
}

.erreur {
    flex-basis: 100%;
    margin: 0 0 0 30px;
}

.rapprochement {
    flex-basis: 100%;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 6px 12px;
    padding-left: 30px;
}

.rapprochement .aide {
    margin: 0;
}

/* Catégorie et libellé, sous la ligne, alignés après la case */
.classement {
    flex-basis: 100%;
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 10px;
    padding-left: 30px;
}

@media (max-width: 640px) {
    .classement {
        grid-template-columns: 1fr;
    }
}
</style>
