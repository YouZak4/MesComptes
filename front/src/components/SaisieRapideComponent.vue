<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import { ArrowLeftRight, CircleAlert, Plus, Receipt } from "@lucide/vue";
import { comptesService } from "@/services/comptesService.ts";
import ChampDateComponent from "@/components/ChampDateComponent.vue";
import ChampLibelleComponent from "@/components/ChampLibelleComponent.vue";
import LibellesDeCategorieComponent from "@/components/LibellesDeCategorieComponent.vue";
import { useNotificationStore } from "@/stores/notification";
import { type OperationAModifier, useSaisieStore } from "@/stores/saisie";
import type { Categorie, Compte, Libelle, Periode } from "@/types/comptes.ts";
import { versIso } from "@/utils/format.ts";
import { messageErreur } from "@/utils/erreurs.ts";
import { estUnVirement, peutVirer } from "@/utils/virements.ts";

const saisie = useSaisieStore();
const notification = useNotificationStore();

const comptes = ref<Compte[]>([]);
const categories = ref<Categorie[]>([]);
// Pour le calendrier, qui montre une période entière
const periodes = ref<Periode[]>([]);
const chargementReferentiels = ref(false);
const enregistrementEnCours = ref(false);
const erreur = ref<string | null>(null);

const montantTexte = ref("");
const libelleTexte = ref("");
// Libellé existant désigné par le texte tapé, null pour un nouveau libellé
const libelleExistant = ref<Libelle | null>(null);
const categorieId = ref<number | null>(null);
const date = ref(versIso(new Date()));
const compteId = ref<number | null>(null);
const note = ref("");
// Dépense ou revenu (le sens vient de la catégorie), ou virement entre deux comptes
const nature = ref<"operation" | "virement">("operation");
// Virement : compteId est le compte de départ
const compteArriveeId = ref<number | null>(null);

const champMontant = ref<HTMLInputElement | null>(null);

// ── Ouverture : touche N ou bouton « Nouvelle opération » ──

function estUnChampDeSaisie(cible: EventTarget | null): boolean {
    if (!(cible instanceof HTMLElement)) return false;
    return (
        cible.isContentEditable ||
        ["INPUT", "TEXTAREA", "SELECT"].includes(cible.tagName)
    );
}

function surTouche(event: KeyboardEvent) {
    if (saisie.ouverte) {
        // Échap ferme la fenêtre (dans le libellé, il ferme d'abord les suggestions)
        if (event.key === "Escape") fermer();
        return;
    }
    if (event.repeat) return;
    if (event.ctrlKey || event.metaKey || event.altKey) return;
    if (event.key !== "n" && event.key !== "N") return;
    // Une autre fenêtre est déjà ouverte (formulaire de récurrence…)
    if (document.querySelector('[aria-modal="true"]')) return;
    // Taper un « n » dans un champ ne doit pas ouvrir la saisie
    if (estUnChampDeSaisie(event.target)) return;
    event.preventDefault();
    saisie.ouvrir();
}

onMounted(() => window.addEventListener("keydown", surTouche));
onUnmounted(() => window.removeEventListener("keydown", surTouche));

watch(
    () => saisie.ouverte,
    async (ouverte) => {
        if (!ouverte) return;
        reinitialiser(true);
        if (saisie.aModifier) await preremplir(saisie.aModifier);
        await nextTick();
        champMontant.value?.focus();
        await chargerReferentiels();
    }
);

// Modification : le formulaire reprend l'opération telle qu'elle est
async function preremplir({ operation, libelle }: OperationAModifier) {
    montantTexte.value = String(operation.montant).replace(".", ",");
    if (estUnVirement(operation)) {
        // Un côté de virement : on modifie le virement vu depuis ce côté (sa date et sa note)
        nature.value = "virement";
        const autre = operation.compteLie?.id ?? null;
        compteId.value =
            operation.type === "DEPENSE" ? operation.compteId : autre;
        compteArriveeId.value =
            operation.type === "DEPENSE" ? autre : operation.compteId;
        date.value = operation.date;
        note.value = operation.note ?? "";
        return;
    }
    if (libelle) {
        libelleExistant.value = libelle;
        libelleTexte.value = libelle.nom;
    }
    date.value = operation.date;
    compteId.value = operation.compteId;
    note.value = operation.note ?? "";
    // Après la mise à jour qui suit le choix du libellé, qui propose sa catégorie par défaut :
    // l'opération garde la sienne, même si elle a été changée à la saisie
    await nextTick();
    categorieId.value = operation.categorieId;
}

const enModification = computed(() => saisie.aModifier !== null);
const estVirement = computed(() => nature.value === "virement");
// Comptes non archivés chargés : le choix « Virement » en demande deux
const virementPossible = computed(() => peutVirer(comptes.value));

// Rechargés à chaque ouverture : un compte ou une catégorie a pu être créé entre-temps
async function chargerReferentiels() {
    chargementReferentiels.value = true;
    try {
        const [listeComptes, listeCategories, listePeriodes] =
            await Promise.all([
                comptesService.getComptes(),
                comptesService.getCategories(),
                comptesService.getPeriodes(),
            ]);
        periodes.value = listePeriodes;
        // Un compte ou une catégorie archivé(e) ou masqué(e) reste proposé(e) s'il est déjà celui de l'opération modifiée
        const actuelle = saisie.aModifier?.operation;
        comptes.value = listeComptes.filter(
            (c) =>
                !c.archive ||
                c.id === actuelle?.compteId ||
                c.id === actuelle?.compteLie?.id
        );
        categories.value = listeCategories.filter(
            (c) => (!c.masquee && !c.archive) || c.id === actuelle?.categorieId
        );
        // Compte par défaut : celui de la dernière opération saisie
        if (
            compteId.value === null ||
            !comptes.value.some((c) => c.id === compteId.value)
        ) {
            const parDefaut =
                comptes.value.find((c) => c.dernierUtilise) ?? comptes.value[0];
            compteId.value = parDefaut?.id ?? null;
        }
        proposerCompteArrivee();
    } catch (e: any) {
        erreur.value = messageErreur(e, "Impossible de charger vos comptes.");
    } finally {
        chargementReferentiels.value = false;
    }
}

// Virement : un autre compte que celui de départ, de préférence un compte d'épargne
function proposerCompteArrivee() {
    if (
        compteArriveeId.value !== null &&
        compteArriveeId.value !== compteId.value &&
        comptes.value.some((c) => c.id === compteArriveeId.value)
    ) {
        return;
    }
    const autres = comptes.value.filter(
        (c) => !c.archive && c.id !== compteId.value
    );
    compteArriveeId.value =
        (autres.find((c) => c.epargne) ?? autres[0])?.id ?? null;
}

function choisirNature(choix: "operation" | "virement") {
    erreur.value = null;
    if (choix === "virement" && !virementPossible.value) {
        erreur.value =
            "Un virement demande deux comptes : ajoutez un second compte dans Réglages.";
        return;
    }
    nature.value = choix;
    if (choix === "virement") proposerCompteArrivee();
}

// Aujourd'hui, sauf si l'écran affiche une autre période : son premier jour
function dateParDefaut(): string {
    const aujourdhui = versIso(new Date());
    const periode = saisie.periodeAffichee;
    if (
        periode &&
        (aujourdhui < periode.dateDebut || periode.dateFin < aujourdhui)
    ) {
        return periode.dateDebut;
    }
    return aujourdhui;
}

// Complète : remet tout à zéro. Sinon (« en ajouter une autre ») : garde la date et le compte
function reinitialiser(complete: boolean) {
    montantTexte.value = "";
    libelleTexte.value = "";
    libelleExistant.value = null;
    categorieId.value = null;
    note.value = "";
    erreur.value = null;
    if (complete) {
        date.value = dateParDefaut();
        compteId.value = null;
        compteArriveeId.value = null;
        nature.value = "operation";
    }
}

function fermer() {
    saisie.fermer();
}

const categoriesDepenses = computed(() =>
    categories.value.filter((c) => c.type === "DEPENSE")
);
const categoriesRevenus = computed(() =>
    categories.value.filter((c) => c.type === "REVENU")
);

// ── Libellé ──

const nouveauLibelle = computed(
    () => libelleTexte.value.trim() !== "" && libelleExistant.value === null
);

// Libellé reconnu : sa catégorie est proposée (elle reste modifiable ensuite)
watch(libelleExistant, (libelle) => {
    if (libelle) {
        categorieId.value = libelle.categorieId;
    }
});

// Libellé choisi d'un clic parmi ceux de la catégorie
function choisirLibelle(libelle: Libelle) {
    libelleExistant.value = libelle;
    libelleTexte.value = libelle.nom;
}

// ── Enregistrement ──

// Montant en euros, virgule ou point, deux décimales au plus
function lireMontant(texte: string): number | null {
    const nettoye = texte.replace(/\s/g, "").replace(",", ".");
    if (!/^\d+(\.\d{1,2})?$/.test(nettoye)) return null;
    const montant = Number(nettoye);
    return montant > 0 ? montant : null;
}

// Création d'un virement, ou modification depuis l'un de ses côtés
async function enregistrerVirement(
    montant: number,
    departId: number,
    enAjouterUneAutre: boolean
) {
    const arriveeId = compteArriveeId.value;
    if (arriveeId === null) {
        erreur.value = "Choisissez le compte d'arrivée.";
        return;
    }
    if (arriveeId === departId) {
        erreur.value = "Choisissez deux comptes différents.";
        return;
    }
    enregistrementEnCours.value = true;
    try {
        const noteSaisie = note.value.trim() || null;
        const cote = saisie.aModifier?.operation;
        if (cote && cote.virementId !== null) {
            const departActuel =
                cote.type === "DEPENSE" ? cote.compteId : cote.compteLie?.id;
            const arriveeActuelle =
                cote.type === "DEPENSE" ? cote.compteLie?.id : cote.compteId;
            // Changer un compte passe par le virement ; la date et la note ne changent que ce côté
            if (departActuel !== departId || arriveeActuelle !== arriveeId) {
                await comptesService.modifierVirement(cote.virementId, {
                    compteDepartId: departId,
                    compteArriveeId: arriveeId,
                    montant,
                });
            }
            await comptesService.modifierOperation(cote.id, {
                compteId: cote.type === "DEPENSE" ? departId : arriveeId,
                date: date.value,
                montant,
                categorieId: null,
                libelleId: null,
                note: noteSaisie,
            });
        } else {
            await comptesService.creerVirement({
                compteDepartId: departId,
                compteArriveeId: arriveeId,
                montant,
                date: date.value,
                note: noteSaisie,
            });
        }
        saisie.signalerEnregistrement();
        notification.success(
            enModification.value ? "Virement modifié." : "Virement enregistré."
        );
        if (enAjouterUneAutre) {
            reinitialiser(false);
            await nextTick();
            champMontant.value?.focus();
        } else {
            fermer();
        }
    } catch (e: any) {
        erreur.value = messageErreur(
            e,
            "Impossible d'enregistrer le virement."
        );
    } finally {
        enregistrementEnCours.value = false;
    }
}

async function enregistrer(enAjouterUneAutre: boolean) {
    if (enregistrementEnCours.value) return;
    erreur.value = null;

    const montant = lireMontant(montantTexte.value);
    if (montant === null) {
        erreur.value =
            "Le montant doit être un nombre positif, avec au plus deux décimales.";
        champMontant.value?.focus();
        return;
    }
    if (compteId.value === null) {
        erreur.value = "Choisissez un compte.";
        return;
    }
    if (estVirement.value) {
        await enregistrerVirement(montant, compteId.value, enAjouterUneAutre);
        return;
    }
    if (categorieId.value === null) {
        erreur.value = nouveauLibelle.value
            ? `Choisissez la catégorie du nouveau libellé « ${libelleTexte.value.trim()} ».`
            : "Choisissez un libellé ou une catégorie.";
        return;
    }

    enregistrementEnCours.value = true;
    try {
        let libelleId = libelleExistant.value?.id ?? null;
        if (nouveauLibelle.value) {
            const cree = await comptesService.creerLibelle(
                libelleTexte.value.trim(),
                categorieId.value
            );
            libelleId = cree.id;
            // Le libellé existe maintenant : une nouvelle tentative ne le recréera pas
            libelleExistant.value = cree;
        }
        const valeurs = {
            compteId: compteId.value,
            date: date.value,
            montant,
            categorieId: categorieId.value,
            libelleId,
            note: note.value.trim() || null,
        };
        if (saisie.aModifier) {
            await comptesService.modifierOperation(
                saisie.aModifier.operation.id,
                valeurs
            );
        } else {
            await comptesService.creerOperation(valeurs);
        }
        saisie.signalerEnregistrement();
        notification.success(
            enModification.value
                ? "Opération modifiée."
                : "Opération enregistrée."
        );

        if (enAjouterUneAutre) {
            reinitialiser(false);
            await nextTick();
            champMontant.value?.focus();
        } else {
            fermer();
        }
    } catch (e: any) {
        erreur.value = messageErreur(
            e,
            "Impossible d'enregistrer l'opération."
        );
    } finally {
        enregistrementEnCours.value = false;
    }
}
</script>

<template>
    <!-- Seul bouton doré de l'écran : centré, collant en bas de page -->
    <div class="cta-bas">
        <button
            type="button"
            class="btn btn-principal"
            title="Nouvelle opération (N)"
            @click="saisie.ouvrir()"
        >
            <Plus aria-hidden="true" />
            Nouvelle opération
        </button>
    </div>

    <Teleport to="body">
        <div v-if="saisie.ouverte" class="voile" @mousedown.self="fermer">
            <div
                class="fenetre"
                role="dialog"
                aria-modal="true"
                aria-labelledby="titre-saisie"
            >
                <h2 id="titre-saisie" class="titre-fenetre">
                    {{
                        enModification
                            ? estVirement
                                ? "Modifier le virement"
                                : "Modifier l'opération"
                            : "Nouvelle opération"
                    }}
                </h2>

                <!-- Dépense ou revenu, ou virement entre deux comptes : pas de changement de nature en modification -->
                <div v-if="!enModification" class="choix-nature">
                    <span id="intitule-nature" class="intitule">Type</span>
                    <div
                        class="segments"
                        role="radiogroup"
                        aria-labelledby="intitule-nature"
                    >
                        <button
                            type="button"
                            role="radio"
                            :aria-checked="!estVirement"
                            @click="choisirNature('operation')"
                        >
                            <Receipt aria-hidden="true" />
                            Dépense ou revenu
                        </button>
                        <button
                            type="button"
                            role="radio"
                            :aria-checked="estVirement"
                            :aria-disabled="!virementPossible"
                            :title="
                                virementPossible
                                    ? 'Virement entre deux de vos comptes'
                                    : 'Ajoutez un second compte dans Réglages'
                            "
                            @click="choisirNature('virement')"
                        >
                            <ArrowLeftRight aria-hidden="true" />
                            Virement
                        </button>
                    </div>
                </div>

                <form @submit.prevent="enregistrer(false)">
                    <label class="champ">
                        Montant
                        <span class="champ-montant">
                            <input
                                ref="champMontant"
                                v-model="montantTexte"
                                type="text"
                                inputmode="decimal"
                                autocomplete="off"
                                placeholder="0,00"
                                required
                            />
                            <span class="devise" aria-hidden="true">€</span>
                        </span>
                    </label>

                    <template v-if="estVirement">
                        <div class="deux-colonnes">
                            <label class="champ">
                                De
                                <select v-model="compteId" required>
                                    <option
                                        v-for="c in comptes"
                                        :key="c.id"
                                        :value="c.id"
                                    >
                                        {{ c.nom }}
                                    </option>
                                </select>
                            </label>
                            <label class="champ">
                                Vers
                                <select v-model="compteArriveeId" required>
                                    <option :value="null" disabled>
                                        Choisir un compte
                                    </option>
                                    <option
                                        v-for="c in comptes"
                                        :key="c.id"
                                        :value="c.id"
                                        :disabled="c.id === compteId"
                                    >
                                        {{ c.nom }}
                                    </option>
                                </select>
                            </label>
                        </div>
                        <p v-if="enModification" class="aide">
                            Le montant et les comptes changent les deux côtés du
                            virement ; la date et la note, seulement ce côté.
                        </p>
                        <ChampDateComponent
                            id="saisie-date-virement"
                            v-model="date"
                            label="Date"
                            :periodes="periodes"
                        />
                    </template>

                    <template v-else>
                        <ChampLibelleComponent
                            id="saisie-libelle"
                            v-model:texte="libelleTexte"
                            v-model:libelle="libelleExistant"
                        />

                        <label class="champ">
                            Catégorie
                            <select v-model="categorieId" required>
                                <option :value="null" disabled>
                                    {{
                                        chargementReferentiels
                                            ? "Chargement..."
                                            : "Choisir une catégorie"
                                    }}
                                </option>
                                <optgroup label="Dépenses">
                                    <option
                                        v-for="c in categoriesDepenses"
                                        :key="c.id"
                                        :value="c.id"
                                    >
                                        {{ c.nom }}
                                    </option>
                                </optgroup>
                                <optgroup label="Revenus">
                                    <option
                                        v-for="c in categoriesRevenus"
                                        :key="c.id"
                                        :value="c.id"
                                    >
                                        {{ c.nom }}
                                    </option>
                                </optgroup>
                            </select>
                        </label>

                        <LibellesDeCategorieComponent
                            v-if="libelleExistant === null"
                            :categorie-id="categorieId"
                            @choisir="choisirLibelle"
                        />

                        <div class="deux-colonnes">
                            <ChampDateComponent
                                id="saisie-date"
                                v-model="date"
                                label="Date"
                                :periodes="periodes"
                            />

                            <label class="champ">
                                Compte
                                <select v-model="compteId" required>
                                    <option
                                        v-if="comptes.length === 0"
                                        :value="null"
                                        disabled
                                    >
                                        {{
                                            chargementReferentiels
                                                ? "Chargement..."
                                                : "Aucun compte"
                                        }}
                                    </option>
                                    <option
                                        v-for="c in comptes"
                                        :key="c.id"
                                        :value="c.id"
                                    >
                                        {{ c.nom }}
                                    </option>
                                </select>
                            </label>
                        </div>
                    </template>

                    <label class="champ">
                        Note
                        <input
                            v-model="note"
                            type="text"
                            maxlength="255"
                            placeholder="Facultatif"
                        />
                    </label>

                    <p v-if="erreur" class="erreur" role="alert">
                        <CircleAlert aria-hidden="true" />
                        {{ erreur }}
                    </p>

                    <div class="pied-fenetre">
                        <button
                            type="button"
                            class="btn btn-discret"
                            @click="fermer"
                        >
                            Annuler
                        </button>
                        <button
                            type="button"
                            class="btn btn-secondaire"
                            v-if="!enModification"
                            :disabled="enregistrementEnCours"
                            @click="enregistrer(true)"
                        >
                            Enregistrer et en ajouter une autre
                        </button>
                        <button
                            type="submit"
                            class="btn btn-principal"
                            :disabled="enregistrementEnCours"
                        >
                            Enregistrer
                        </button>
                    </div>
                </form>
            </div>
        </div>
    </Teleport>
</template>

<style scoped>
/* Choix segmenté (charte 7.13) : capsule comme un champ, choix actif plein Sapin et texte blanc */
.choix-nature {
    display: flex;
    flex-direction: column;
    gap: 6px;
    margin-bottom: 16px;
}

.choix-nature .intitule {
    font-size: 13px;
    font-weight: 700;
}

.segments {
    display: flex;
    gap: 4px;
    padding: 3px;
    border: 1px solid var(--trait-champ);
    border-radius: var(--rayon-m);
    background: var(--blanc);
}

.segments button {
    flex: 1;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 8px;
    min-height: 38px;
    padding: 0 12px;
    border: 0;
    border-radius: var(--rayon-s);
    background: none;
    color: var(--encre-douce);
    font: inherit;
    font-size: 14px;
    font-weight: 600;
    cursor: pointer;
}

.segments button svg {
    width: 17px;
    height: 17px;
    stroke-width: 2.2;
}

.segments button:hover {
    background: var(--vert-50);
    color: var(--vert-700);
}

.segments button:focus-visible {
    outline: 2px solid var(--vert-700);
    outline-offset: 2px;
}

.segments button[aria-checked="true"],
.segments button[aria-checked="true"]:hover {
    background: var(--vert-700);
    color: var(--blanc);
    font-weight: 700;
}

/* Indisponible : estompé, sans survol ; le clic explique pourquoi */
.segments button[aria-disabled="true"],
.segments button[aria-disabled="true"]:hover {
    background: none;
    color: var(--encre-estompee);
    cursor: not-allowed;
}

.cta-bas {
    position: sticky;
    bottom: 24px;
    z-index: 800;
    display: flex;
    justify-content: center;
    margin-bottom: 24px;
    padding: 0 16px;
    pointer-events: none;
}

.cta-bas .btn {
    pointer-events: auto;
    box-shadow: var(--ombre-flottante);
}

/* Mobile : toute la largeur, moins 16 px de chaque côté */
@media (max-width: 640px) {
    .cta-bas {
        bottom: 16px;
        margin-bottom: 16px;
    }

    .cta-bas .btn {
        width: 100%;
    }
}
</style>
