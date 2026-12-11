package com.mescomptes.backend.model;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class Noms {

    private static final Pattern DIACRITIQUES = Pattern.compile("[\u0300-\u036f]");

    private Noms() {
    }

    /**
     * Supprime les espaces en trop : "  grande   surface " devient "grande surface".
     */
    public static String nettoyer(String nom) {
        return nom.trim().replaceAll("\\s+", " ");
    }

    /**
     * Forme utilisée pour l'unicité des noms, sans tenir compte de la casse, des accents ni des espaces en trop :
     * « Équipement  moto » devient « equipement moto ». Même calcul que la migration V5 (NFD, puis retrait
     * des diacritiques U+0300 à U+036F).
     */
    public static String normaliser(String nom) {
        String decompose = Normalizer.normalize(nettoyer(nom).toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return DIACRITIQUES.matcher(decompose).replaceAll("");
    }

    /**
     * Texte de recherche normalisé, prêt pour un LIKE … ESCAPE '\' : % et _ y sont pris littéralement.
     */
    public static String motifRecherche(String texte) {
        return normaliser(texte).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
