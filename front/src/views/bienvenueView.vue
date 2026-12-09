<script setup lang="ts">
import { computed, onMounted, ref, watch } from "vue";
import { ArrowLeft, Check, CircleAlert } from "@lucide/vue";
import { useRoute, useRouter } from "vue-router";
import ChampDateComponent from "@/components/ChampDateComponent.vue";
import EnTeteComponent from "@/components/EnTeteComponent.vue";
import ReglagesComptesComponent from "@/components/reglages/ReglagesComptesComponent.vue";
import RecurrencesCourantesComponent from "@/components/assistant/RecurrencesCourantesComponent.vue";
import { comptesService } from "@/services/comptesService.ts";
import { useNotificationStore } from "@/stores/notification";
import type { Compte, Periode } from "@/types/comptes.ts";
import { versIso } from "@/utils/format.ts";
import { finDePeriode } from "@/utils/periodes.ts";
import { messageErreur } from "@/utils/erreurs.ts";
import "@/styles/reglages.css";

const route = useRoute();
const router = useRouter();
const notification = useNotificationStore();

const etapes = [
    { numero: 1, titre: "Période" },
    { numero: 2, titre: "Comptes" },
    { numero: 3, titre: "Récurrences" },
] as const;

// Période de référence des récurrences ; null tant qu'aucune n'existe
const periode = ref<Periode | null>(null);
const isLoading = ref(true);
const errorMessage = ref<string | null>(null);

// Étape dans l'URL (un rechargement la garde) ; sans période, on reste à la première
const etape = computed<number>(() => {
    if (periode.value === null) return 1;
    const demandee = Number(route.query.etape);
    return demandee === 3 ? 3 : 2;
});

function allerA(numero: number) {
    router.replace({ query: { etape: String(numero) } });
}

onMounted(async () => {
    try {
        const periodes = await comptesService.getPeriodes();
        const aujourdHui = versIso(new Date());
        periode.value =
            periodes.find(
                (p) => p.dateDebut <= aujourdHui && aujourdHui <= p.dateFin
            ) ??
            periodes[0] ??
            null;
    } catch (e: any) {
        errorMessage.value = messageErreur(
            e,
            "Impossible de charger vos périodes."
        );
    } finally {
        isLoading.value = false;
    }
});

// ── Étape 1 : première période, du jour du salaire à la veille du suivant ──

const maintenant = new Date();
const debut = ref(
    versIso(new Date(maintenant.getFullYear(), maintenant.getMonth(), 1))
);
const fin = ref(finDePeriode(debut.value));
// Une période = un mois de salaire : changer le début recale la fin
watch(debut, (d) => {
    if (d) fin.value = finDePeriode(d);
});
const erreurPeriode = ref<string | null>(null);
const creationEnCours = ref(false);

async function creerPeriode() {
    if (creationEnCours.value) return;
    erreurPeriode.value = null;
    if (fin.value < debut.value) {
        erreurPeriode.value =
            "La date de fin doit être postérieure ou égale à la date de début.";
        return;
    }
    creationEnCours.value = true;
    try {
        periode.value = await comptesService.creerPeriode(
            debut.value,
            fin.value
        );
        allerA(2);
    } catch (e: any) {
        erreurPeriode.value = messageErreur(
            e,
            "Impossible de créer la période."
        );
    } finally {
        creationEnCours.value = false;
    }
}

// ── Étape 2 : il faut au moins un compte proposé à la saisie pour continuer ──

// null tant que les comptes ne sont pas chargés
const nbComptesActifs = ref<number | null>(null);

function comptesCharges(comptes: Compte[]) {
    nbComptesActifs.value = comptes.filter((c) => !c.archive).length;
}

// ── Fin ──

function terminer(nbRecurrences: number) {
    notification.success(
        nbRecurrences > 0
            ? `Tout est prêt : ${nbRecurrences} récurrence(s) créée(s).`
            : "Tout est prêt. Appuyez sur N pour saisir une opération."
    );
    router.push({ name: "accueil" });
}
</script>

<template>
    <EnTeteComponent />

    <main class="page page-etroite reglages assistant">
        <h1 class="titre-page">Bienvenue sur Mes comptes</h1>

        <ol class="etapes">
            <li
                v-for="e in etapes"
                :key="e.numero"
                :class="{ active: etape === e.numero, faite: etape > e.numero }"
                :aria-current="etape === e.numero ? 'step' : undefined"
            >
                <span class="numero">
                    <Check
                        v-if="etape > e.numero"
                        :size="16"
                        :stroke-width="2.6"
                        aria-label="Faite"
                    />
                    <template v-else>{{ e.numero }}</template>
                </span>
                {{ e.titre }}
            </li>
        </ol>

        <p v-if="isLoading" class="message">Chargement...</p>
        <p v-else-if="errorMessage" class="message erreur">
            {{ errorMessage }}
        </p>

        <!-- Étape 1 : période -->
        <section v-else-if="etape === 1" class="carte">
            <h2>Votre première période</h2>
            <p class="aide">
                Une période est votre « mois de compte » : elle commence le jour
                de votre salaire et se termine la veille du suivant, pour qu'un
                salaire y soit compté une seule fois. Les totaux du tableau de
                bord sont calculés sur elle. Les suivantes seront ajoutées
                d'elles-mêmes, d'un mois chacune ; vous pourrez ajuster leurs
                dates dans les réglages.
            </p>
            <form class="formulaire periode" @submit.prevent="creerPeriode">
                <ChampDateComponent
                    id="bienvenue-debut"
                    v-model="debut"
                    label="Début (jour du salaire)"
                />
                <ChampDateComponent
                    id="bienvenue-fin"
                    v-model="fin"
                    label="Fin (veille du prochain salaire)"
                    :min="debut"
                />
                <button
                    type="submit"
                    class="btn btn-secondaire"
                    :disabled="creationEnCours"
                >
                    Continuer
                </button>
                <p v-if="erreurPeriode" class="erreur" role="alert">
                    <CircleAlert aria-hidden="true" />
                    {{ erreurPeriode }}
                </p>
            </form>
        </section>

        <!-- Étape 2 : comptes -->
        <template v-else-if="etape === 2">
            <p v-if="nbComptesActifs === 0" class="aide">
                Ajoutez le compte que vous voulez suivre (compte courant,
                livret…) avec son solde actuel.
            </p>
            <p v-else class="aide">
                Un premier compte a été créé à votre inscription : renommez-le
                et donnez son solde actuel avec le bouton « Modifier », puis
                ajoutez vos autres comptes (livret, compte joint…).
            </p>
            <ReglagesComptesComponent @charges="comptesCharges" />
            <div class="actions navigation">
                <span v-if="nbComptesActifs === 0" class="aide">
                    Ajoutez au moins un compte pour continuer.
                </span>
                <button
                    type="button"
                    class="btn btn-secondaire"
                    :disabled="!nbComptesActifs"
                    :title="
                        nbComptesActifs === 0
                            ? 'Ajoutez au moins un compte pour continuer'
                            : undefined
                    "
                    @click="allerA(3)"
                >
                    Continuer
                </button>
            </div>
        </template>

        <!-- Étape 3 : récurrences -->
        <template v-else-if="periode">
            <RecurrencesCourantesComponent
                :periode="periode"
                @terminee="terminer"
            />
            <div class="actions navigation">
                <button
                    type="button"
                    class="btn btn-secondaire"
                    @click="allerA(2)"
                >
                    <ArrowLeft aria-hidden="true" />
                    Comptes
                </button>
            </div>
        </template>

        <p v-if="!isLoading && periode" class="aide plus-tard">
            Vous pouvez quitter l'assistant à tout moment : tout ce qui est
            proposé ici se retrouve dans « Réglages » et « Récurrences ».
            <RouterLink :to="{ name: 'accueil' }"
                >Aller au tableau de bord</RouterLink
            >
        </p>
    </main>
</template>

<style scoped>
.etapes {
    display: flex;
    flex-wrap: wrap;
    gap: 8px 24px;
    margin: 0;
    padding: 0;
    list-style: none;
    color: var(--encre-douce);
    font-weight: 600;
}

.etapes li {
    display: flex;
    align-items: center;
    gap: 8px;
}

.etapes .numero {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 30px;
    height: 30px;
    border-radius: 50%;
    background: var(--blanc);
    box-shadow: var(--ombre-carte);
    font-weight: 800;
}

.etapes .active {
    color: var(--vert-900);
    font-weight: 700;
}

.etapes .active .numero {
    background: var(--vert-700);
    color: var(--blanc);
    box-shadow: none;
}

.etapes .faite .numero {
    background: var(--vert-100);
    color: var(--vert-700);
    box-shadow: none;
}

.periode {
    margin-top: 12px;
}

.periode .erreur {
    flex-basis: 100%;
}

.navigation {
    justify-content: flex-end;
    gap: 8px !important;
}

.plus-tard {
    text-align: center;
}
</style>
