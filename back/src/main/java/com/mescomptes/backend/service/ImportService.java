package com.mescomptes.backend.service;

import com.mescomptes.backend.exception.AlreadyExist;
import com.mescomptes.backend.exception.BusinessRuleException;
import com.mescomptes.backend.exception.ResourceNotFoundException;
import com.mescomptes.backend.importation.LecteurOfx;
import com.mescomptes.backend.importation.LigneOfx;
import com.mescomptes.backend.importation.ReleveOfx;
import com.mescomptes.backend.model.Noms;
import com.mescomptes.backend.model.dto.DtoAnalyseImport;
import com.mescomptes.backend.model.dto.DtoImportSaisie;
import com.mescomptes.backend.model.dto.DtoLigneAnalysee;
import com.mescomptes.backend.model.dto.DtoLigneImportSaisie;
import com.mescomptes.backend.model.dto.DtoRapprochement;
import com.mescomptes.backend.model.dto.DtoResultatImport;
import com.mescomptes.backend.model.entities.Categorie;
import com.mescomptes.backend.model.entities.Compte;
import com.mescomptes.backend.model.entities.Libelle;
import com.mescomptes.backend.model.entities.Operation;
import com.mescomptes.backend.model.enums.EtatLigneImport;
import com.mescomptes.backend.model.enums.TypeOperation;
import com.mescomptes.backend.repository.CategorieRepository;
import com.mescomptes.backend.repository.CompteRepository;
import com.mescomptes.backend.repository.OperationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Import des relevés bancaires OFX (lot 1, voir docs/explanation/import-releves-bancaires.md).
 * <p>
 * L'analyse lit le fichier en mémoire et n'écrit rien ; le fichier n'est ni gardé ni journalisé (ADR 0010).
 * L'enregistrement reçoit les lignes retenues par l'utilisateur et revérifie tout : compte, doublons, catégories.
 */
@Service
@RequiredArgsConstructor
public class ImportService {

    // 1 Mo : plusieurs années d'opérations
    static final long TAILLE_MAX = 1024 * 1024;
    public static final String FICHIER_TROP_GROS = "Le fichier dépasse 1 Mo. Exportez une période plus courte.";
    static final String CATEGORIE_DEPENSE_PAR_DEFAUT = "Autres dépenses";
    static final String CATEGORIE_REVENU_PAR_DEFAUT = "Autres revenus";
    private static final String PREFIXE_EMPREINTE = "EMPREINTE-";
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DecimalFormat MONTANT = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.FRANCE));

    private final CompteService compteService;
    private final PeriodeService periodeService;
    private final SaisieOperationResolver resolver;
    private final LibelleService libelleService;
    private final CompteRepository compteRepository;
    private final CategorieRepository categorieRepository;
    private final OperationRepository operationRepository;

    /**
     * Lit un relevé et prépare l'écran de vérification, sans rien enregistrer.
     *
     * @param utilisateurId id de l'utilisateur connecté
     * @param fichier       relevé OFX 1 ou 2
     * @param compteId      compte choisi par l'utilisateur ; null pour le reconnaître par son numéro bancaire
     * @return le compte retenu (ou null), la plage du relevé et ses lignes avec leur état
     */
    @Transactional(readOnly = true)
    public DtoAnalyseImport analyser(UUID utilisateurId, MultipartFile fichier, Long compteId) {
        ReleveOfx releve = LecteurOfx.lire(lireFichier(fichier));
        if (releve.devise() != null && !releve.devise().equalsIgnoreCase("EUR")) {
            throw new BusinessRuleException("Seuls les relevés en euros sont acceptés.");
        }
        // Un montant nul n'est pas une opération
        List<LigneOfx> lignes = releve.lignes().stream()
                .filter(l -> l.montant() == null || l.montant().setScale(2, RoundingMode.HALF_UP).signum() != 0)
                .toList();
        if (lignes.isEmpty()) throw new BusinessRuleException("Ce relevé ne contient aucune opération.");

        String numero = CompteService.normaliserNumeroBancaire(releve.numeroCompte());
        Compte compte = compteId != null ? compteNonArchive(utilisateurId, compteId)
                : numero == null ? null
                : compteRepository.findByUtilisateurIdAndNumeroBancaire(utilisateurId, numero).filter(c -> !c.isArchive()).orElse(null);
        List<Compte> autresComptes = compteRepository.findByUtilisateurIdOrderByNom(utilisateurId).stream()
                .filter(c -> compte == null || !c.getId().equals(compte.getId()))
                .toList();

        // Identifiants : FITID, ou empreinte ; deux lignes identiques sont distinguées par leur ordre
        Map<String, Integer> occurrences = new HashMap<>();
        List<String> identifiants = lignes.stream().map(l -> identifiant(l, occurrences)).toList();
        List<String> connus = identifiants.stream().filter(Objects::nonNull).toList();
        Set<String> dejaImportes = compte == null || connus.isEmpty() ? Set.of()
                : new HashSet<>(operationRepository.identifiantsBancairesExistants(compte.getId(), connus));
        Map<TypeOperation, Long> parDefaut = categoriesParDefaut();

        Set<String> vus = new HashSet<>();
        List<DtoLigneAnalysee> resultat = new ArrayList<>();
        for (int i = 0; i < lignes.size(); i++) {
            resultat.add(analyserLigne(lignes.get(i), identifiants.get(i), compte, autresComptes, dejaImportes, vus, parDefaut));
        }
        if (compte != null) proposerRapprochements(compte, resultat);
        return new DtoAnalyseImport(compte == null ? null : compte.getId(), compte != null && compteId == null,
                numero, releve.dateDebut(), releve.dateFin(), resultat);
    }

    /**
     * Crée les opérations des lignes retenues et complète celles qu'elles rapprochent, toutes ou aucune.
     * Les lignes déjà présentes sur le compte sont écartées.
     *
     * @param utilisateurId id de l'utilisateur connecté
     * @param dto           compte, numéro bancaire à mémoriser (facultatif) et lignes retenues
     * @return le nombre d'opérations créées, de lignes écartées et d'opérations rapprochées
     */
    @Transactional
    public DtoResultatImport importer(UUID utilisateurId, DtoImportSaisie dto) {
        Compte compte = compteNonArchive(utilisateurId, dto.getCompteId());
        if (dto.getNumeroBancaire() != null) compteService.memoriserNumeroBancaire(utilisateurId, compte, dto.getNumeroBancaire());

        Set<String> dejaImportes = new HashSet<>(operationRepository.identifiantsBancairesExistants(compte.getId(),
                dto.getLignes().stream().map(l -> l.getIdentifiantBancaire().trim()).toList()));
        List<Operation> operations = new ArrayList<>();
        // Opérations classées sous un libellé tapé qui n'existe peut-être pas encore, avec ce nom
        List<Map.Entry<Operation, String>> aNommer = new ArrayList<>();
        List<Operation> rapprochees = new ArrayList<>();
        Set<Long> dejaRapprochees = new HashSet<>();
        int dejaPresentes = 0;
        for (DtoLigneImportSaisie ligne : dto.getLignes()) {
            String identifiant = ligne.getIdentifiantBancaire().trim();
            if (!dejaImportes.add(identifiant)) {
                dejaPresentes++;
                continue;
            }
            if (ligne.getOperationRapprocheeId() != null) {
                rapprochees.add(rapprocher(utilisateurId, compte, identifiant, ligne, dejaRapprochees));
                continue;
            }
            Operation operation = creerOperation(utilisateurId, compte, identifiant, ligne);
            if (estRenseigne(ligne.getNouveauLibelle())) aNommer.add(Map.entry(operation, ligne.getNouveauLibelle()));
            operations.add(operation);
        }
        if (operations.isEmpty() && rapprochees.isEmpty()) return new DtoResultatImport(0, dejaPresentes, 0, null, null);
        // Toutes les lignes sont valides : les nouveaux libellés sont créés maintenant, dans la même transaction
        attribuerNouveauxLibelles(utilisateurId, aNommer);

        List<LocalDate> dates = new ArrayList<>();
        operations.forEach(o -> dates.add(o.getDate()));
        rapprochees.forEach(o -> dates.add(o.getDate()));
        LocalDate dateMin = dates.stream().min(Comparator.naturalOrder()).orElseThrow();
        LocalDate dateMax = dates.stream().max(Comparator.naturalOrder()).orElseThrow();
        // Les périodes se suivent sans trou : couvrir les deux extrêmes couvre toutes les dates
        periodeService.couvrir(utilisateurId, dateMin);
        periodeService.couvrir(utilisateurId, dateMax);
        try {
            operationRepository.saveAll(operations);
            operationRepository.flush();
        } catch (DataIntegrityViolationException e) {
            // Unicité (compte, identifiant bancaire) : un autre import du même relevé vient de passer
            throw new AlreadyExist("Des opérations de ce relevé viennent d'être importées. Relancez l'analyse du fichier.");
        }
        return new DtoResultatImport(operations.size(), dejaPresentes, rapprochees.size(), dateMin, dateMax);
    }

    // ----- Analyse -----

    private byte[] lireFichier(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) throw new BusinessRuleException(LecteurOfx.FICHIER_ILLISIBLE);
        if (fichier.getSize() > TAILLE_MAX) throw new BusinessRuleException(FICHIER_TROP_GROS);
        try {
            return fichier.getBytes();
        } catch (IOException e) {
            throw new BusinessRuleException(LecteurOfx.FICHIER_ILLISIBLE);
        }
    }

    private DtoLigneAnalysee analyserLigne(LigneOfx ligne, String identifiant, Compte compte, List<Compte> autresComptes,
                                           Set<String> dejaImportes, Set<String> vus, Map<TypeOperation, Long> parDefaut) {
        DtoLigneAnalysee dto = new DtoLigneAnalysee();
        dto.setRang(ligne.rang());
        dto.setIdentifiantBancaire(identifiant);
        dto.setDate(ligne.date());
        dto.setLibelleBancaire(libelleBancaire(ligne.nom(), ligne.memo()));

        if (ligne.date() == null || ligne.montant() == null) {
            dto.setEtat(EtatLigneImport.ERREUR);
            dto.setErreur(ligne.date() == null ? "Date absente ou illisible." : "Montant absent ou illisible.");
            return dto;
        }
        TypeOperation type = ligne.montant().signum() < 0 ? TypeOperation.DEPENSE : TypeOperation.REVENU;
        dto.setType(type);
        dto.setMontant(ligne.montant().abs().setScale(2, RoundingMode.HALF_UP));
        dto.setCategorieId(parDefaut.get(type));
        dto.setAvantSoldeInitial(compte != null && ligne.date().isBefore(compte.getDateSoldeInitial()));
        dto.setVirement(ressembleAUnVirement(dto.getLibelleBancaire(), autresComptes));

        boolean doublon = dejaImportes.contains(identifiant) || !vus.add(identifiant);
        dto.setEtat(doublon ? EtatLigneImport.DEJA_IMPORTEE : EtatLigneImport.NOUVELLE);
        dto.setCochee(!doublon && !dto.isVirement());
        return dto;
    }

    // Les lignes nouvelles qui correspondent à une opération déjà sur le compte deviennent « Rapprochée », cochées
    private void proposerRapprochements(Compte compte, List<DtoLigneAnalysee> lignes) {
        List<RapprochementImport.Ligne> nouvelles = new ArrayList<>();
        for (int i = 0; i < lignes.size(); i++) {
            DtoLigneAnalysee ligne = lignes.get(i);
            if (ligne.getEtat() == EtatLigneImport.NOUVELLE) {
                nouvelles.add(new RapprochementImport.Ligne(i, ligne.getDate(), ligne.getType(), ligne.getMontant()));
            }
        }
        if (nouvelles.isEmpty()) return;
        LocalDate debut = nouvelles.stream().map(RapprochementImport.Ligne::date).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate fin = nouvelles.stream().map(RapprochementImport.Ligne::date).max(Comparator.naturalOrder()).orElseThrow();
        List<Operation> candidates = operationRepository.candidatesAuRapprochement(compte.getId(),
                debut.minusDays(RapprochementImport.ECART_JOURS), fin.plusDays(RapprochementImport.ECART_JOURS));
        RapprochementImport.associer(nouvelles, candidates).forEach((index, operation) -> {
            DtoLigneAnalysee ligne = lignes.get(index);
            ligne.setEtat(EtatLigneImport.RAPPROCHEE);
            ligne.setCochee(true);
            ligne.setRapprochement(new DtoRapprochement(operation.getId(), operation.getDate(), operation.getMontant(),
                    operation.getLibelle() != null ? operation.getLibelle().getNom() : operation.getCategorie().getNom(),
                    operation.getRecurrence() != null));
        });
    }

    /**
     * Identifiant d'une ligne : son FITID, ou à défaut une empreinte de la date, du montant signé et du libellé,
     * complétée par le rang de la ligne parmi ses semblables (deux cafés à 2 € le même jour).
     */
    static String identifiant(LigneOfx ligne, Map<String, Integer> occurrences) {
        if (ligne.fitid() != null) return ligne.fitid().trim();
        if (ligne.date() == null || ligne.montant() == null) return null;
        String cle = ligne.date() + "|" + ligne.montant().setScale(2, RoundingMode.HALF_UP).toPlainString() + "|"
                + Objects.requireNonNullElse(libelleBancaire(ligne.nom(), ligne.memo()), "").toUpperCase(Locale.ROOT);
        int rang = occurrences.merge(cle, 1, Integer::sum);
        try {
            byte[] hache = MessageDigest.getInstance("SHA-256").digest((cle + "|" + rang).getBytes(StandardCharsets.UTF_8));
            return PREFIXE_EMPREINTE + HexFormat.of().formatHex(hache, 0, 20);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Libellé bancaire : NAME, complété par MEMO quand celui-ci apporte du texte absent de NAME ; espaces multiples réduits.
     */
    static String libelleBancaire(String nom, String memo) {
        String n = nettoyer(nom);
        String m = nettoyer(memo);
        String libelle;
        if (m == null || (n != null && n.contains(m))) libelle = n;
        else if (n == null || m.contains(n)) libelle = m;
        else libelle = n + " " + m;
        return libelle == null || libelle.length() <= 255 ? libelle : libelle.substring(0, 255);
    }

    /**
     * « Virement ? » : le libellé commence par VIR, ou contient le numéro bancaire ou le nom d'un autre compte de l'utilisateur.
     */
    static boolean ressembleAUnVirement(String libelle, List<Compte> autresComptes) {
        if (libelle == null) return false;
        String texte = libelle.toUpperCase(Locale.ROOT);
        if (texte.startsWith("VIR")) return true;
        String sansEspaces = texte.replace(" ", "");
        return autresComptes.stream().anyMatch(c ->
                (c.getNumeroBancaire() != null && sansEspaces.contains(c.getNumeroBancaire()))
                        || texte.contains(c.getNom().toUpperCase(Locale.ROOT)));
    }

    private static String nettoyer(String texte) {
        if (texte == null || texte.isBlank()) return null;
        return texte.trim().replaceAll("\\s+", " ");
    }

    private Map<TypeOperation, Long> categoriesParDefaut() {
        Map<TypeOperation, Long> parDefaut = new HashMap<>();
        for (Categorie categorie : categorieRepository.findFournies()) {
            if (categorie.getNom().equals(CATEGORIE_DEPENSE_PAR_DEFAUT)) parDefaut.put(TypeOperation.DEPENSE, categorie.getId());
            if (categorie.getNom().equals(CATEGORIE_REVENU_PAR_DEFAUT)) parDefaut.put(TypeOperation.REVENU, categorie.getId());
        }
        return parDefaut;
    }

    // ----- Enregistrement -----

    private Compte compteNonArchive(UUID utilisateurId, Long compteId) {
        Compte compte = compteService.trouver(utilisateurId, compteId);
        if (compte.isArchive()) throw new BusinessRuleException("Le compte « " + compte.getNom() + " » est archivé.");
        return compte;
    }

    // Applique les règles de la saisie (catégorie, libellé, montant) ; une erreur nomme la ligne concernée
    private Operation creerOperation(UUID utilisateurId, Compte compte, String identifiant, DtoLigneImportSaisie ligne) {
        String nomLigne = nomLigne(ligne);
        SaisieOperationResolver.Resolue saisie;
        try {
            verifierNouveauLibelle(ligne);
            saisie = resolver.resoudre(utilisateurId,
                    new SaisieOperationResolver.Saisie(compte.getId(), ligne.getCategorieId(), ligne.getLibelleId(), ligne.getMontant()), null);
        } catch (BusinessRuleException e) {
            throw new BusinessRuleException(nomLigne + minusculeInitiale(e.getMessage()));
        }
        if (saisie.categorie().getType() != ligne.getType()) {
            throw new BusinessRuleException(nomLigne + "la catégorie « " + saisie.categorie().getNom() + " » est réservée aux "
                    + (saisie.categorie().getType() == TypeOperation.REVENU ? "revenus" : "dépenses") + ".");
        }

        Operation operation = new Operation();
        operation.setCompte(compte);
        operation.setDate(ligne.getDate());
        operation.setType(ligne.getType());
        operation.setMontant(saisie.montant());
        operation.setCategorie(saisie.categorie());
        operation.setLibelle(saisie.libelle());
        operation.setIdentifiantBancaire(identifiant);
        operation.setLibelleBancaire(nettoyer(ligne.getLibelleBancaire()));
        return operation;
    }

    /**
     * Complète une opération existante avec la ligne du relevé : identifiant et libellé bancaires, et montant de la banque
     * pour une opération de récurrence. Sa date, son libellé et sa catégorie ne changent pas. La correspondance est
     * revérifiée : l'opération a pu changer depuis l'analyse.
     */
    private Operation rapprocher(UUID utilisateurId, Compte compte, String identifiant, DtoLigneImportSaisie ligne,
                                 Set<Long> dejaRapprochees) {
        Operation operation = operationRepository.findByIdAndUtilisateurId(ligne.getOperationRapprocheeId(), utilisateurId)
                .filter(o -> o.getCompte().getId().equals(compte.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Cette opération n'existe pas."));
        BigDecimal montant = ligne.getMontant().setScale(2, RoundingMode.HALF_UP);
        if (!dejaRapprochees.add(operation.getId())
                || !RapprochementImport.correspond(ligne.getDate(), ligne.getType(), montant, operation)) {
            throw new BusinessRuleException(nomLigne(ligne)
                    + "l'opération proposée au rapprochement ne lui correspond plus. Relancez l'analyse du fichier.");
        }
        operation.setIdentifiantBancaire(identifiant);
        operation.setLibelleBancaire(nettoyer(ligne.getLibelleBancaire()));
        operation.setMontant(montant);
        return operation;
    }

    // Le libellé bancaire n'est pas repris : les messages d'erreur peuvent finir dans les journaux du serveur
    private static String nomLigne(DtoLigneImportSaisie ligne) {
        return "Ligne du " + JOUR.format(ligne.getDate()) + " de " + MONTANT.format(ligne.getMontant()) + " € : ";
    }

    // Un nouveau libellé prend la catégorie de sa ligne : elle est obligatoire, et exclut un libellé existant
    private static void verifierNouveauLibelle(DtoLigneImportSaisie ligne) {
        if (!estRenseigne(ligne.getNouveauLibelle())) return;
        if (ligne.getLibelleId() != null) {
            throw new BusinessRuleException("Choisissez un libellé existant ou un nouveau libellé, pas les deux.");
        }
        if (ligne.getCategorieId() == null) throw new BusinessRuleException("La catégorie d'un nouveau libellé est obligatoire.");
    }

    /**
     * Libellés tapés : un nom déjà pris (que l'écran n'a pas reconnu) désigne le libellé existant, sinon il est créé
     * une seule fois, avec la catégorie de la première ligne qui le porte.
     */
    private void attribuerNouveauxLibelles(UUID utilisateurId, List<Map.Entry<Operation, String>> aNommer) {
        Map<String, Libelle> parNom = new HashMap<>();
        for (Map.Entry<Operation, String> entree : aNommer) {
            Operation operation = entree.getKey();
            Libelle libelle = parNom.computeIfAbsent(Noms.normaliser(entree.getValue()),
                    cle -> libelleService.trouverOuCreer(utilisateurId, entree.getValue(), operation.getCategorie().getId()));
            if (libelle.isArchive()) throw new BusinessRuleException("Le libellé « " + libelle.getNom() + " » est archivé.");
            operation.setLibelle(libelle);
        }
    }

    private static boolean estRenseigne(String texte) {
        return texte != null && !texte.isBlank();
    }

    private static String minusculeInitiale(String message) {
        return message.isEmpty() ? message : Character.toLowerCase(message.charAt(0)) + message.substring(1);
    }
}
