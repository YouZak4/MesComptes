package com.mescomptes.backend.controller;

import com.mescomptes.backend.model.CustomUserDetails;
import com.mescomptes.backend.model.dto.DtoAnalyseImport;
import com.mescomptes.backend.model.dto.DtoImportSaisie;
import com.mescomptes.backend.model.dto.DtoResultatImport;
import com.mescomptes.backend.service.ImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Imports", description = "Import de relevés bancaires OFX : analyse du fichier, puis enregistrement des lignes retenues")
@RestController
@RequestMapping("/imports")
@RequiredArgsConstructor
public class ImportController {

    private final ImportService importService;

    @Operation(summary = "Analyse un relevé OFX", description = "Lit le fichier en mémoire et n'enregistre rien. "
            + "Sans compteId, le compte est reconnu par son numéro bancaire s'il est mémorisé. "
            + "Chaque ligne a son état (NOUVELLE, DEJA_IMPORTEE, ERREUR) et une catégorie proposée.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lignes du relevé, prêtes pour l'écran de vérification"),
            @ApiResponse(responseCode = "404", description = "Compte introuvable"),
            @ApiResponse(responseCode = "413", description = "Fichier de plus de 1 Mo, refusé avant lecture"),
            @ApiResponse(responseCode = "422", description = "Fichier illisible, trop gros, hors euros, à plusieurs comptes ou sans opération ; compte archivé")
    })
    @PostMapping(value = "/analyse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DtoAnalyseImport analyser(@AuthenticationPrincipal CustomUserDetails utilisateur,
                                     @Parameter(description = "Relevé .ofx ou .qfx, 1 Mo au plus") @RequestPart(value = "fichier", required = false) MultipartFile fichier,
                                     @Parameter(description = "Compte choisi ; absent : reconnu par son numéro bancaire") @RequestParam(required = false) Long compteId) {
        return importService.analyser(utilisateur.getId(), fichier, compteId);
    }

    @Operation(summary = "Importe les lignes retenues", description = "Crée ou rapproche toutes les opérations, ou aucune. "
            + "Les lignes dont l'identifiant bancaire existe déjà sur le compte sont écartées et comptées. "
            + "operationRapprocheeId : l'opération existante est complétée au lieu d'en créer une. "
            + "nouveauLibelle : le libellé est créé avec l'import. "
            + "numeroBancaire renseigné : mémorisé sur le compte.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Récapitulatif de l'import"),
            @ApiResponse(responseCode = "404", description = "Compte, catégorie, libellé ou opération à rapprocher introuvable"),
            @ApiResponse(responseCode = "409", description = "Numéro bancaire déjà pris par un autre compte, ou import concurrent du même relevé"),
            @ApiResponse(responseCode = "422", description = "Compte archivé, ou ligne refusée (catégorie d'un autre type, élément archivé, rapprochement qui ne correspond plus) : rien n'est créé")
    })
    @PostMapping
    public ResponseEntity<DtoResultatImport> importer(@AuthenticationPrincipal CustomUserDetails utilisateur,
                                                      @Valid @RequestBody DtoImportSaisie dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(importService.importer(utilisateur.getId(), dto));
    }
}
