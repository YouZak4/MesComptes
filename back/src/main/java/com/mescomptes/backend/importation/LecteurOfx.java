package com.mescomptes.backend.importation;

import com.mescomptes.backend.exception.BusinessRuleException;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lecteur de relevés OFX, tolérant et sans dépendance à Spring.
 * <p>
 * Un seul lecteur de balises sert pour l'OFX 1 (SGML, balises fermantes facultatives) et l'OFX 2 (XML).
 * Ce n'est pas un parseur XML : il n'interprète ni DTD, ni entité déclarée, ni instruction de traitement,
 * ce qui écarte par construction les attaques XXE. Seules les entités prédéfinies (&amp;amp; …) et numériques
 * sont décodées dans les textes.
 * <p>
 * Tolérances : majuscules et minuscules dans les noms de balises, balises fermantes absentes ou en trop,
 * espaces, dates avec ou sans heure ni fuseau, virgule ou point décimal, encodage Windows-1252 ou UTF-8.
 * <p>
 * Le lecteur ne fait que lire : doublons, sens, libellés et catégories relèvent du service d'import.
 */
public final class LecteurOfx {

    public static final String FICHIER_ILLISIBLE = "Ce fichier n'est pas un relevé OFX lisible.";
    public static final String PLUSIEURS_COMPTES = "Ce fichier contient plusieurs comptes. Exportez un compte à la fois.";

    // Longueur maximale gardée pour un texte lu ; au-delà, il est coupé
    static final int LONGUEUR_MAX_TEXTE = 255;

    // [^<>] et non [^>] : une balise jamais fermée ne fait pas relire tout le reste du fichier (temps linéaire)
    private static final Pattern BALISE = Pattern.compile("<(/?)([A-Za-z0-9._]+)[^<>]*>");
    private static final Pattern DECLARATION = Pattern.compile("<[!?][^<>]*>");
    private static final Pattern DATE = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})");
    private static final Pattern ENTITE = Pattern.compile("&(#x[0-9A-Fa-f]{1,6}|#[0-9]{1,7}|amp|lt|gt|quot|apos|nbsp);");
    private static final Pattern MONTANT = Pattern.compile("^[+-]?\\d+(\\.\\d+)?$");

    private LecteurOfx() {
    }

    /**
     * Lit un relevé OFX 1 ou 2.
     *
     * @param contenu octets du fichier
     * @return le relevé : compte, devise, plage et lignes ; une ligne sans date ou sans montant lisible a ces champs à null
     * @throws BusinessRuleException si le fichier n'est pas un relevé de compte OFX, ou s'il contient plusieurs comptes
     */
    public static ReleveOfx lire(byte[] contenu) {
        String texte = decoder(contenu);
        int debut = indexOfIgnoreCase(texte, "<OFX>");
        if (debut < 0) throw new BusinessRuleException(FICHIER_ILLISIBLE);

        Noeud racine = analyser(texte.substring(debut));
        List<Noeud> releves = racine.descendants("STMTRS");
        if (releves.isEmpty()) throw new BusinessRuleException(FICHIER_ILLISIBLE);
        if (releves.size() > 1) throw new BusinessRuleException(PLUSIEURS_COMPTES);

        Noeud releve = releves.getFirst();
        Noeud compte = releve.enfant("BANKACCTFROM");
        Noeud operations = releve.enfant("BANKTRANLIST");

        List<LigneOfx> lignes = new ArrayList<>();
        if (operations != null) {
            for (Noeud trn : operations.enfants("STMTTRN")) {
                lignes.add(new LigneOfx(lignes.size() + 1, trn.valeur("FITID"), date(trn.valeur("DTPOSTED")),
                        montant(trn.valeur("TRNAMT")), trn.valeur("NAME"), trn.valeur("MEMO")));
            }
        }
        return new ReleveOfx(compte == null ? null : compte.valeur("ACCTID"), releve.valeur("CURDEF"),
                operations == null ? null : date(operations.valeur("DTSTART")),
                operations == null ? null : date(operations.valeur("DTEND")), lignes);
    }

    // ----- Encodage -----

    /**
     * Décode le fichier. UTF-8 s'il est valide et contient des caractères non ASCII (un texte Windows-1252 accentué
     * ne l'est presque jamais), sinon l'encodage annoncé par l'en-tête, sinon Windows-1252.
     */
    static String decoder(byte[] contenu) {
        try {
            String utf8 = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(contenu)).toString();
            if (utf8.chars().anyMatch(c -> c > 127)) return sansBom(utf8);
        } catch (CharacterCodingException e) {
            // Pas de l'UTF-8 : on suit l'en-tête
        }
        return sansBom(new String(contenu, encodageAnnonce(contenu)));
    }

    private static Charset encodageAnnonce(byte[] contenu) {
        // L'en-tête est en ASCII : on le lit octet pour octet
        String entete = new String(contenu, 0, Math.min(contenu.length, 1024), StandardCharsets.ISO_8859_1).toUpperCase(Locale.ROOT);
        Matcher xml = Pattern.compile("ENCODING\\s*=\\s*[\"']([A-Z0-9_-]+)[\"']").matcher(entete);
        if (xml.find()) return charset(xml.group(1));
        Matcher sgml = Pattern.compile("CHARSET\\s*:\\s*([A-Z0-9_-]+)").matcher(entete);
        if (sgml.find()) return charset(sgml.group(1));
        return Charset.forName("windows-1252");
    }

    private static Charset charset(String nom) {
        return switch (nom) {
            case "UTF-8", "UTF8" -> StandardCharsets.UTF_8;
            case "ISO-8859-1", "8859-1", "LATIN1" -> StandardCharsets.ISO_8859_1;
            default -> Charset.forName("windows-1252");
        };
    }

    private static String sansBom(String texte) {
        return texte.startsWith("\uFEFF") ? texte.substring(1) : texte;
    }

    // ----- Arbre des balises -----

    /**
     * Construit l'arbre des balises. Une balise suivie d'un texte est une feuille (balise fermante facultative) ;
     * une balise suivie d'une autre balise ouvre un agrégat, fermé par sa balise fermante ou par celle d'un parent.
     * Commentaires, déclarations et instructions de traitement (&lt;! … &gt;, &lt;? … ?&gt;) sont ignorés.
     */
    private static Noeud analyser(String texte) {
        String sansDeclarations = DECLARATION.matcher(texte).replaceAll("");
        Noeud racine = new Noeud("");
        List<Noeud> pile = new ArrayList<>();
        pile.add(racine);

        Matcher balise = BALISE.matcher(sansDeclarations);
        int position = 0;
        Noeud feuilleOuverte = null;
        while (balise.find()) {
            String texteAvant = sansDeclarations.substring(position, balise.start()).trim();
            position = balise.end();
            if (feuilleOuverte != null && !texteAvant.isEmpty()) {
                feuilleOuverte.valeur = couper(decoderEntites(texteAvant));
            } else if (feuilleOuverte != null) {
                // Balise ouvrante suivie directement d'une balise : c'était un agrégat
                pile.add(feuilleOuverte);
            }
            feuilleOuverte = null;

            String nom = balise.group(2).toUpperCase(Locale.ROOT);
            if (balise.group(1).isEmpty()) {
                Noeud noeud = new Noeud(nom);
                pile.getLast().enfants.add(noeud);
                if (balise.group(0).endsWith("/>")) continue;
                feuilleOuverte = noeud;
            } else {
                fermer(pile, nom);
            }
        }
        return racine;
    }

    // Ferme l'agrégat nommé et ceux qu'il contient encore ; une fermante sans ouvrante (feuille fermée) est ignorée
    private static void fermer(List<Noeud> pile, String nom) {
        for (int i = pile.size() - 1; i > 0; i--) {
            if (pile.get(i).nom.equals(nom)) {
                pile.subList(i, pile.size()).clear();
                return;
            }
        }
    }

    private static String decoderEntites(String texte) {
        Matcher entite = ENTITE.matcher(texte);
        StringBuilder resultat = new StringBuilder();
        while (entite.find()) {
            String code = entite.group(1);
            String remplacement = switch (code) {
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "quot" -> "\"";
                case "apos" -> "'";
                case "nbsp" -> " ";
                default -> {
                    int point = code.startsWith("#x") ? Integer.parseInt(code.substring(2), 16) : Integer.parseInt(code.substring(1));
                    yield Character.isValidCodePoint(point) ? Character.toString(point) : "";
                }
            };
            entite.appendReplacement(resultat, Matcher.quoteReplacement(remplacement));
        }
        entite.appendTail(resultat);
        return resultat.toString();
    }

    private static String couper(String texte) {
        return texte.length() > LONGUEUR_MAX_TEXTE ? texte.substring(0, LONGUEUR_MAX_TEXTE) : texte;
    }

    // ----- Valeurs -----

    // AAAAMMJJ, suivi ou non de l'heure et du fuseau (20260825120000.000[+1:CET]) : seule la date compte
    static LocalDate date(String valeur) {
        if (valeur == null) return null;
        Matcher m = DATE.matcher(valeur.trim());
        if (!m.find()) return null;
        try {
            return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        } catch (DateTimeException e) {
            return null;
        }
    }

    // « -60.33 », « -60,33 », « + 1 200,00 » : signe gardé, virgule ou point décimal, espaces ignorés
    static BigDecimal montant(String valeur) {
        if (valeur == null) return null;
        String nettoye = valeur.replaceAll("[\\s\u00A0]", "").replace(',', '.');
        return MONTANT.matcher(nettoye).matches() ? new BigDecimal(nettoye) : null;
    }

    private static int indexOfIgnoreCase(String texte, String motif) {
        return texte.toUpperCase(Locale.ROOT).indexOf(motif);
    }

    private static final class Noeud {
        private final String nom;
        private final List<Noeud> enfants = new ArrayList<>();
        private String valeur;

        private Noeud(String nom) {
            this.nom = nom;
        }

        private Noeud enfant(String nomEnfant) {
            return enfants.stream().filter(n -> n.nom.equals(nomEnfant)).findFirst().orElse(null);
        }

        private List<Noeud> enfants(String nomEnfant) {
            return enfants.stream().filter(n -> n.nom.equals(nomEnfant)).toList();
        }

        // Texte d'une feuille enfant, null si elle manque ou est vide
        private String valeur(String nomEnfant) {
            Noeud enfant = enfant(nomEnfant);
            return enfant == null || enfant.valeur == null || enfant.valeur.isBlank() ? null : enfant.valeur;
        }

        // Parcours sans récursion : un fichier piégé de balises imbriquées ne fait pas déborder la pile
        private List<Noeud> descendants(String nomCherche) {
            List<Noeud> trouves = new ArrayList<>();
            Deque<Noeud> aVisiter = new ArrayDeque<>(enfants.reversed());
            while (!aVisiter.isEmpty()) {
                Noeud noeud = aVisiter.pop();
                if (noeud.nom.equals(nomCherche)) trouves.add(noeud);
                else noeud.enfants.reversed().forEach(aVisiter::push);
            }
            return trouves;
        }
    }
}
