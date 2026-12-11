<script setup lang="ts">
import { computed, onMounted, ref } from "vue";
import { useRoute } from "vue-router";
import { CircleAlert, CircleCheck, FileUp, ListChecks } from "@lucide/vue";
import EnTeteComponent from "@/components/EnTeteComponent.vue";
import ChampLibelleComponent from "@/components/ChampLibelleComponent.vue";
import LigneImportComponent from "@/components/LigneImportComponent.vue";
import { useReferentiels } from "@/composables/useReferentiels.ts";
import { comptesService } from "@/services/comptesService.ts";
import { importService } from "@/services/importService.ts";
import { useSaisieStore } from "@/stores/saisie";
import type { Categorie, Libelle, TypeOperation } from "@/types/comptes.ts";
import type { AnalyseImport, ResultatImport } from "@/types/imports.ts";
import {
    aClasser,
    aCompleter,
    appliquerCategorie,
    appliquerLibelle,
    choisirLibelle,
    importable,
    lignesEcran,
    totaux,
    versSaisie,
    type LigneEcran,
    type ResultatLot,
} from "@/utils/import.ts";
import { formatDateLongue, formatMontant } from "@/utils/format.ts";
import { messageErreur } from "@/utils/erreurs.ts";
import { idDepuisQuery } from "@/utils/routage.ts";

const route = useRoute();
const saisie = useSaisieStore();
const { comptes, categories, chargerReferentiels } = useReferentiels();

// Noms des catégories proposées au départ (« Autres dépenses », « Autres revenus ») : filtre « À compléter »
const CATEGORIES_PAR_DEFAUT = ["Autres dépenses", "Autres revenus"];

const fichier = ref<File | null>(null);
const analyse = ref<AnalyseImport | null>(null);
const lignes = ref<LigneEcran[]>([]);
const compteId = ref<number | null>(null);
const memoriserNumero = ref(true);
const resultat = ref<ResultatImport | null>(null);
const periodeResultat = ref<number | null>(null);
const nonImportees = ref(0);

const enCours = ref(false);
const erreur = ref<string | null>(null);
const survol = ref(false);

onMounted(async () => {
    try {
        await chargerReferentiels();
    } catch (e: any) {
        erreur.value = messageErreur(e, "Impossible de charger vos comptes.");
    }
});

// ── Fichier et analyse ──

// Compte demandé par le lien (Réglages › Comptes), s'il est proposé
function compteDemande(): number | undefined {
    const id = idDepuisQuery(route.query.compte);
    return comptesProposes.value.some((c) => c.id === id) ? id : undefined;
}

function surChoixFichier(event: Event) {
    const input = event.target as HTMLInputElement;
    const choisi = input.files?.[0];
    input.value = "";
    if (choisi) lire(choisi);
}

function surDepot(event: DragEvent) {
    survol.value = false;
    const depose = event.dataTransfer?.files[0];
    if (depose) lire(depose);
}

async function lire(choisi: File) {
    fichier.value = choisi;
    lignes.value = [];
    await analyser(compteDemande());
}

// Le fichier reste dans le navigateur : il est renvoyé si l'utilisateur change de compte
async function analyser(compte?: number) {
    if (!fichier.value) return;
    enCours.value = true;
    erreur.value = null;
    try {
        const reponse = await importService.analyser(fichier.value, compte);
        analyse.value = reponse;
        lignes.value = lignesEcran(reponse, lignes.value);
        // Le filtre « À compléter » peut disparaître (plus rien à importer) : retour à toutes les lignes
        filtre.value = "tout";
        compteId.value = reponse.compteId;
        const numeroActuel = compteChoisi.value?.numeroBancaire ?? null;
        // Proposé coché si le compte n'a pas encore de numéro ; décoché s'il en a un autre
        memoriserNumero.value = numeroActuel === null;
    } catch (e: any) {
        erreur.value = messageErreur(e, "Impossible de lire ce fichier.");
    } finally {
        enCours.value = false;
    }
}

// Un autre compte : les « Déjà importée » dépendent du compte, l'analyse est relancée
function surChoixCompte(event: Event) {
    const id = Number((event.target as HTMLSelectElement).value);
    if (id) analyser(id);
}

function recommencer() {
    fichier.value = null;
    analyse.value = null;
    lignes.value = [];
    compteId.value = null;
    resultat.value = null;
    erreur.value = null;
    retourLot.value = null;
}

// ── En-tête ──

const comptesProposes = computed(() => comptes.value.filter((c) => !c.archive));

const compteChoisi = computed(
    () => comptes.value.find((c) => c.id === compteId.value) ?? null
);

// Autre compte qui porte déjà le numéro du relevé : le relevé est sans doute le sien
const compteDuNumero = computed(() => {
    const numero = analyse.value?.numeroBancaire;
    if (!numero) return null;
    return (
        comptes.value.find(
            (c) => c.numeroBancaire === numero && c.id !== compteId.value
        ) ?? null
    );
});

// « Reconnaître ce relevé la prochaine fois » : utile si le compte ne porte pas déjà ce numéro,
// et impossible si un autre compte le porte (deux comptes ne peuvent pas avoir le même)
const proposerMemorisation = computed(
    () =>
        analyse.value?.numeroBancaire != null &&
        compteChoisi.value !== null &&
        compteChoisi.value.numeroBancaire !== analyse.value.numeroBancaire &&
        compteDuNumero.value === null
);

// nouvelles : lignes qu'on peut cocher, rapprochées comprises
const decompte = computed(() => ({
    nouvelles: lignes.value.filter(importable).length,
    rapprochees: lignes.value.filter((l) => l.etat === "RAPPROCHEE").length,
    deja: lignes.value.filter((l) => l.etat === "DEJA_IMPORTEE").length,
    erreurs: lignes.value.filter((l) => l.etat === "ERREUR").length,
}));

const total = computed(() => totaux(lignes.value));

// « Importer 30 opérations et en rapprocher 4 »
const libelleBouton = computed(() => {
    const { nombre, rapprochees } = total.value;
    if (nombre === 0 && rapprochees === 0) return "Aucune opération à importer";
    if (rapprochees === 0) return `Importer ${pluriel(nombre, "opération")}`;
    if (nombre === 0) return `Rapprocher ${pluriel(rapprochees, "opération")}`;
    return `Importer ${pluriel(nombre, "opération")} et en rapprocher ${rapprochees}`;
});

// ── Filtre et actions groupées ──

const filtre = ref<"tout" | "aCompleter">("tout");

const idsParDefaut = computed(
    () =>
        new Set(
            [...categories.value.values()]
                .filter(
                    (c) => c.fournie && CATEGORIES_PAR_DEFAUT.includes(c.nom)
                )
                .map((c) => c.id)
        )
);

const lignesACompleter = computed(() =>
    lignes.value.filter((l) => aCompleter(l, idsParDefaut.value))
);

const lignesAffichees = computed(() =>
    filtre.value === "aCompleter" ? lignesACompleter.value : lignes.value
);

// Catégories proposées pour chaque sens : visibles et non archivées, triées par nom
const categoriesParType = computed(() => {
    const parType: Record<TypeOperation, Categorie[]> = {
        DEPENSE: [],
        REVENU: [],
    };
    for (const c of categories.value.values()) {
        if (!c.masquee && !c.archive) parType[c.type].push(c);
    }
    parType.DEPENSE.sort((a, b) => a.nom.localeCompare(b.nom));
    parType.REVENU.sort((a, b) => a.nom.localeCompare(b.nom));
    return parType;
});

const toutesCategories = computed(() => [
    ...categoriesParType.value.DEPENSE,
    ...categoriesParType.value.REVENU,
]);

// Une catégorie masquée depuis reste proposée sur la ligne qui l'a
function categoriesDe(ligne: LigneEcran): Categorie[] {
    if (ligne.type === null) return [];
    const proposees = categoriesParType.value[ligne.type];
    const actuelle =
        ligne.categorieId !== null
            ? categories.value.get(ligne.categorieId)
            : undefined;
    return actuelle && !proposees.includes(actuelle)
        ? [...proposees, actuelle]
        : proposees;
}

// Lignes visibles, cochées et à créer : celles que touchent les actions groupées
// (une ligne rapprochée garde le classement de l'opération existante)
const lignesVisiblesCochees = computed(() =>
    lignesAffichees.value.filter((l) => l.cochee && aClasser(l))
);

const lignesAfficheesImportables = computed(() =>
    lignesAffichees.value.filter(importable)
);

const toutesCochees = computed(() =>
    lignesAfficheesImportables.value.every((l) => l.cochee)
);

function cocherTout(cochee: boolean) {
    for (const l of lignesAfficheesImportables.value) l.cochee = cochee;
}

const categorieLot = ref<number | "">("");
const texteLot = ref("");
const libelleLot = ref<Libelle | null>(null);
const retourLot = ref<string | null>(null);

function decrireLot(r: ResultatLot): string {
    const lignesModifiees = `${r.modifiees} ligne${r.modifiees > 1 ? "s" : ""} modifiée${r.modifiees > 1 ? "s" : ""}`;
    return r.ignorees === 0
        ? `${lignesModifiees}.`
        : `${lignesModifiees}, ${r.ignorees} laissée${r.ignorees > 1 ? "s" : ""} de côté (sens différent).`;
}

function appliquerCategorieEnLot() {
    const categorie =
        categorieLot.value !== ""
            ? categories.value.get(categorieLot.value)
            : undefined;
    if (!categorie) return;
    retourLot.value = decrireLot(
        appliquerCategorie(lignesVisiblesCochees.value, categorie)
    );
}

function appliquerLibelleEnLot() {
    if (texteLot.value.trim() === "") return;
    retourLot.value = decrireLot(
        appliquerLibelle(
            lignesVisiblesCochees.value,
            texteLot.value.trim(),
            libelleLot.value,
            categories.value
        )
    );
}

// ── Lignes ──

function surLibelle(ligne: LigneEcran, texte: string, libelle: Libelle | null) {
    choisirLibelle(ligne, texte, libelle, categories.value);
}

// ── Import ──

const peutImporter = computed(
    () =>
        compteId.value !== null &&
        total.value.nombre + total.value.rapprochees > 0 &&
        !enCours.value
);

async function importer() {
    if (!peutImporter.value || compteId.value === null || !analyse.value) {
        return;
    }
    enCours.value = true;
    erreur.value = null;
    try {
        const nombreRetenues = total.value.nombre + total.value.rapprochees;
        resultat.value = await importService.importer({
            compteId: compteId.value,
            numeroBancaire:
                proposerMemorisation.value && memoriserNumero.value
                    ? (analyse.value.numeroBancaire ?? undefined)
                    : undefined,
            lignes: versSaisie(lignes.value),
        });
        nonImportees.value = decompte.value.nouvelles - nombreRetenues;
        periodeResultat.value = await periodeDe(resultat.value.dateMin);
        // Les autres écrans rechargent leurs données (périodes et libellés ont pu être créés)
        saisie.signalerEnregistrement();
        // Celui-ci aussi, pour le relevé suivant : numéro bancaire mémorisé, nouveaux libellés
        chargerReferentiels().catch(() => undefined);
    } catch (e: any) {
        // Erreur d'API : message du back ; sinon ligne incomplète refusée avant l'envoi
        erreur.value =
            e?.isAxiosError || !(e instanceof Error)
                ? messageErreur(e, "Impossible d'importer ces opérations.")
                : e.message;
    } finally {
        enCours.value = false;
    }
}

// Période des opérations importées, pour y emmener l'utilisateur
async function periodeDe(date: string | null): Promise<number | null> {
    if (date === null) return null;
    try {
        const periodes = await comptesService.getPeriodes();
        return (
            periodes.find((p) => p.dateDebut <= date && date <= p.dateFin)
                ?.id ?? null
        );
    } catch {
        return null;
    }
}

function pluriel(n: number, mot: string): string {
    return `${n} ${mot}${n > 1 ? "s" : ""}`;
}
</script>

<template>
    <EnTeteComponent />

    <main class="page page-etroite import">
        <div class="en-tete-page">
            <div>
                <h1 class="titre-page">Importer un relevé</h1>
                <p class="sous-titre">
                    Fichier OFX téléchargé sur le site de votre banque. Rien
                    n'est enregistré avant votre validation.
                </p>
            </div>
            <button
                v-if="analyse && !resultat"
                type="button"
                class="btn btn-discret"
                @click="recommencer"
            >
                Choisir un autre fichier
            </button>
        </div>

        <p v-if="erreur" class="message erreur" role="alert">
            <CircleAlert aria-hidden="true" />
            {{ erreur }}
        </p>

        <!-- 1. Fichier -->
        <label
            v-if="!analyse"
            class="carte depot"
            :class="{ survol, rechargement: enCours }"
            @dragover.prevent="survol = true"
            @dragleave="survol = false"
            @drop.prevent="surDepot"
        >
            <FileUp aria-hidden="true" />
            <span class="titre-depot">
                {{
                    enCours
                        ? "Lecture du relevé..."
                        : "Choisissez un fichier .ofx ou glissez-le ici"
                }}
            </span>
            <span class="aide">
                1 Mo au plus. Un fichier par compte. Le fichier n'est pas
                conservé.
            </span>
            <input
                type="file"
                accept=".ofx,.qfx"
                class="invisible"
                :disabled="enCours"
                @change="surChoixFichier"
            />
        </label>

        <!-- 3. Récapitulatif -->
        <section v-else-if="resultat" class="carte recapitulatif">
            <CircleCheck aria-hidden="true" class="icone-succes" />
            <h2>
                {{
                    resultat.creees > 0
                        ? `${pluriel(resultat.creees, "opération")} importée${resultat.creees > 1 ? "s" : ""}`
                        : "Aucune opération importée"
                }}
                <template v-if="compteChoisi">
                    sur « {{ compteChoisi.nom }} »</template
                >
            </h2>
            <ul class="nue bilan">
                <li v-if="resultat.rapprochees > 0">
                    {{ pluriel(resultat.rapprochees, "opération") }} déjà
                    saisie{{ resultat.rapprochees > 1 ? "s" : "" }}, complétée{{
                        resultat.rapprochees > 1 ? "s" : ""
                    }}
                    par le relevé
                </li>
                <li v-if="resultat.dejaPresentes > 0">
                    {{ pluriel(resultat.dejaPresentes, "ligne") }} déjà
                    présente{{ resultat.dejaPresentes > 1 ? "s" : "" }} sur le
                    compte, écartée{{ resultat.dejaPresentes > 1 ? "s" : "" }}
                </li>
                <li v-if="decompte.deja > 0">
                    {{ pluriel(decompte.deja, "ligne") }} déjà importée{{
                        decompte.deja > 1 ? "s" : ""
                    }}
                    auparavant
                </li>
                <li v-if="nonImportees > 0">
                    {{ pluriel(nonImportees, "ligne") }} décochée{{
                        nonImportees > 1 ? "s" : ""
                    }}, non importée{{ nonImportees > 1 ? "s" : "" }}
                </li>
                <li v-if="decompte.erreurs > 0">
                    {{ pluriel(decompte.erreurs, "ligne") }} illisible{{
                        decompte.erreurs > 1 ? "s" : ""
                    }}
                </li>
            </ul>
            <div class="actions">
                <RouterLink
                    v-if="resultat.creees + resultat.rapprochees > 0"
                    class="btn btn-secondaire"
                    :to="{
                        name: 'operations',
                        query: {
                            ...(periodeResultat
                                ? { periode: periodeResultat }
                                : {}),
                            compte: compteId ?? undefined,
                        },
                    }"
                >
                    Voir les opérations
                </RouterLink>
                <button
                    type="button"
                    class="btn btn-discret"
                    @click="recommencer"
                >
                    Importer un autre relevé
                </button>
            </div>
        </section>

        <!-- 2. Vérification -->
        <template v-else>
            <section class="carte entete-releve">
                <label class="champ">
                    Compte
                    <select
                        :value="compteId ?? ''"
                        :disabled="enCours"
                        @change="surChoixCompte"
                    >
                        <option v-if="compteId === null" value="" disabled>
                            Choisissez le compte de ce relevé
                        </option>
                        <option
                            v-for="c in comptesProposes"
                            :key="c.id"
                            :value="c.id"
                        >
                            {{ c.nom }}
                        </option>
                    </select>
                </label>
                <div class="infos">
                    <p v-if="analyse.dateDebut && analyse.dateFin">
                        Relevé du {{ formatDateLongue(analyse.dateDebut) }} au
                        {{ formatDateLongue(analyse.dateFin) }}
                    </p>
                    <p class="aide">
                        {{ pluriel(lignes.length, "ligne") }} :
                        {{ decompte.nouvelles }}
                        nouvelle{{ decompte.nouvelles > 1 ? "s" : "" }}
                        <template v-if="decompte.rapprochees > 0">
                            dont {{ decompte.rapprochees }} déjà saisie{{
                                decompte.rapprochees > 1 ? "s" : ""
                            }}
                        </template>
                        <template v-if="decompte.deja > 0">
                            · {{ decompte.deja }} déjà importée{{
                                decompte.deja > 1 ? "s" : ""
                            }}
                        </template>
                        <template v-if="decompte.erreurs > 0">
                            · {{ decompte.erreurs }} illisible{{
                                decompte.erreurs > 1 ? "s" : ""
                            }}
                        </template>
                    </p>
                    <p v-if="analyse.compteReconnu" class="aide">
                        Compte reconnu par son numéro bancaire.
                    </p>
                </div>
                <p v-if="compteId === null" class="encart">
                    Ce relevé n'est rattaché à aucun de vos comptes. Choisissez
                    son compte : les opérations déjà importées seront alors
                    repérées.
                </p>
                <p v-if="compteDuNumero" class="encart alerte">
                    Ce relevé porte le numéro bancaire du compte «
                    {{ compteDuNumero.nom }} ». Vérifiez le compte choisi.
                </p>
                <label v-if="proposerMemorisation" class="case-a-cocher">
                    <input v-model="memoriserNumero" type="checkbox" />
                    Reconnaître ce relevé la prochaine fois (numéro
                    {{ analyse.numeroBancaire }})
                </label>
            </section>

            <!-- Filtre, cases et actions groupées : seulement s'il reste des lignes à importer -->
            <section v-if="decompte.nouvelles > 0" class="carte outils">
                <div class="filtres" role="group" aria-label="Lignes affichées">
                    <button
                        type="button"
                        class="btn"
                        :class="
                            filtre === 'aCompleter'
                                ? 'btn-secondaire'
                                : 'btn-discret'
                        "
                        :aria-pressed="filtre === 'aCompleter'"
                        @click="filtre = 'aCompleter'"
                    >
                        À compléter ({{ lignesACompleter.length }})
                    </button>
                    <button
                        type="button"
                        class="btn"
                        :class="
                            filtre === 'tout' ? 'btn-secondaire' : 'btn-discret'
                        "
                        :aria-pressed="filtre === 'tout'"
                        @click="filtre = 'tout'"
                    >
                        Tout ({{ lignes.length }})
                    </button>
                    <button
                        v-if="lignesAfficheesImportables.length > 0"
                        type="button"
                        class="btn btn-discret"
                        @click="cocherTout(!toutesCochees)"
                    >
                        <ListChecks aria-hidden="true" />
                        {{ toutesCochees ? "Tout décocher" : "Tout cocher" }}
                    </button>
                </div>

                <p v-if="lignesVisiblesCochees.length === 0" class="aide">
                    Cochez des lignes pour les classer d'un coup.
                </p>
                <p v-else class="aide">
                    Classer d'un coup les
                    {{ pluriel(lignesVisiblesCochees.length, "ligne") }}
                    cochée{{
                        lignesVisiblesCochees.length > 1 ? "s" : ""
                    }}
                    affichée{{ lignesVisiblesCochees.length > 1 ? "s" : "" }} :
                </p>
                <div class="lot">
                    <label class="champ">
                        Catégorie
                        <select v-model="categorieLot">
                            <option value="" disabled>Choisir…</option>
                            <optgroup label="Dépenses">
                                <option
                                    v-for="c in categoriesParType.DEPENSE"
                                    :key="c.id"
                                    :value="c.id"
                                >
                                    {{ c.nom }}
                                </option>
                            </optgroup>
                            <optgroup label="Revenus">
                                <option
                                    v-for="c in categoriesParType.REVENU"
                                    :key="c.id"
                                    :value="c.id"
                                >
                                    {{ c.nom }}
                                </option>
                            </optgroup>
                        </select>
                    </label>
                    <button
                        type="button"
                        class="btn btn-secondaire"
                        :disabled="
                            categorieLot === '' ||
                            lignesVisiblesCochees.length === 0
                        "
                        @click="appliquerCategorieEnLot"
                    >
                        Appliquer
                    </button>
                    <ChampLibelleComponent
                        id="import-libelle-lot"
                        v-model:texte="texteLot"
                        v-model:libelle="libelleLot"
                    />
                    <button
                        type="button"
                        class="btn btn-secondaire"
                        :disabled="
                            texteLot.trim() === '' ||
                            lignesVisiblesCochees.length === 0
                        "
                        @click="appliquerLibelleEnLot"
                    >
                        Appliquer
                    </button>
                </div>
                <p v-if="retourLot" class="aide" role="status">
                    {{ retourLot }}
                </p>
            </section>

            <section class="carte" :class="{ rechargement: enCours }">
                <p v-if="decompte.nouvelles === 0" class="encart">
                    Toutes les lignes de ce relevé sont déjà sur le compte : il
                    n'y a rien à importer.
                </p>
                <p v-else-if="lignesAffichees.length === 0" class="vide">
                    Toutes les lignes sont classées.
                </p>
                <ul class="nue">
                    <LigneImportComponent
                        v-for="ligne in lignesAffichees"
                        :key="ligne.rang"
                        :ligne="ligne"
                        :categories="categoriesDe(ligne)"
                        @cocher="ligne.cochee = $event"
                        @rapprocher="ligne.rapprocher = $event"
                        @categorie="ligne.categorieId = $event"
                        @libelle="
                            (texte, libelle) =>
                                surLibelle(ligne, texte, libelle)
                        "
                    />
                </ul>
            </section>

            <!-- Pied collant : ce qui sera créé, et le bouton -->
            <div class="pied-import carte">
                <p class="num">
                    <span class="negatif-doux">
                        {{ formatMontant(total.depenses) }} de dépenses
                    </span>
                    ·
                    <span class="positif">
                        {{ formatMontant(total.revenus) }} de revenus
                    </span>
                </p>
                <button
                    type="button"
                    class="btn btn-principal"
                    :disabled="!peutImporter"
                    @click="importer"
                >
                    {{ enCours ? "Import en cours..." : libelleBouton }}
                </button>
            </div>
            <p v-if="toutesCategories.length === 0" class="aide">
                Chargement des catégories...
            </p>
        </template>
    </main>
</template>

<style scoped>
.import {
    display: flex;
    flex-direction: column;
    gap: 14px;
}

.message.erreur {
    display: flex;
    align-items: center;
    gap: 8px;
}

/* Zone de dépôt */
.depot {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 8px;
    padding: 48px 24px;
    border: 2px dashed var(--vert-200);
    text-align: center;
    cursor: pointer;
}

.depot.survol,
.depot:hover {
    border-color: var(--vert-700);
    background: var(--vert-50);
}

.depot > svg {
    width: 36px;
    height: 36px;
    color: var(--vert-700);
}

.titre-depot {
    font-size: 16px;
    font-weight: 700;
}

.invisible {
    position: absolute;
    width: 1px;
    height: 1px;
    opacity: 0;
}

.depot:focus-within {
    box-shadow: var(--halo-focus);
}

/* En-tête du relevé */
.entete-releve {
    display: grid;
    grid-template-columns: minmax(200px, 280px) 1fr;
    gap: 12px 20px;
    align-items: start;
}

.entete-releve .encart,
.case-a-cocher {
    grid-column: 1 / -1;
}

.encart.alerte {
    background: var(--alerte-fond);
    color: var(--alerte);
    font-weight: 600;
}

.infos p {
    margin: 0 0 4px;
}

.case-a-cocher {
    display: flex;
    align-items: center;
    gap: 8px;
    font-weight: 600;
}

/* Outils */
.outils {
    display: flex;
    flex-direction: column;
    gap: 10px;
}

.filtres {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
}

.outils .aide {
    margin: 0;
}

.lot {
    display: grid;
    grid-template-columns: 1fr auto 1fr auto;
    gap: 10px;
    align-items: end;
}

/* Pied collant : ce qui sera créé et le bouton restent visibles le long d'un long relevé.
   « Nouvelle opération » n'est pas affiché sur cet écran (meta sansSaisieRapide de la route) */
.pied-import {
    position: sticky;
    bottom: 16px;
    z-index: 1;
    box-shadow: var(--ombre-flottante);
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
}

.pied-import p {
    margin: 0;
    font-weight: 700;
}

.negatif-doux {
    color: var(--encre);
}

/* Récapitulatif */
.recapitulatif {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 10px;
}

.icone-succes {
    width: 32px;
    height: 32px;
    color: var(--positif);
}

.bilan li {
    margin: 2px 0;
    color: var(--encre-douce);
}

@media (max-width: 640px) {
    .entete-releve,
    .lot {
        grid-template-columns: 1fr;
    }
}
</style>
