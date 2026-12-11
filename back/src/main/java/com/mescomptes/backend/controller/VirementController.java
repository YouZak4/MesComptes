package com.mescomptes.backend.controller;

import com.mescomptes.backend.model.CustomUserDetails;
import com.mescomptes.backend.model.dto.DtoDissociationSaisie;
import com.mescomptes.backend.model.dto.DtoOperationsDissociees;
import com.mescomptes.backend.model.dto.DtoVirement;
import com.mescomptes.backend.model.dto.DtoVirementModification;
import com.mescomptes.backend.model.dto.DtoVirementSaisie;
import com.mescomptes.backend.service.VirementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Virements", description = "Virements entre deux comptes de l'utilisateur : une sortie et une entrée liées, ni dépense ni revenu")
@RestController
@RequestMapping("/virements")
@RequiredArgsConstructor
public class VirementController {

    private final VirementService virementService;

    @Operation(summary = "Crée un virement", description = "Une sortie sur le compte de départ et une entrée sur le compte d'arrivée, "
            + "à la même date. Date vide : aujourd'hui. Crée les périodes manquantes pour couvrir sa date.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Virement créé"),
            @ApiResponse(responseCode = "404", description = "Compte introuvable"),
            @ApiResponse(responseCode = "422", description = "Même compte au départ et à l'arrivée, compte archivé, ou montant nul une fois arrondi")
    })
    @PostMapping
    public ResponseEntity<DtoVirement> creer(@AuthenticationPrincipal CustomUserDetails utilisateur,
                                             @Valid @RequestBody DtoVirementSaisie dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(virementService.creer(utilisateur.getId(), dto));
    }

    @Operation(summary = "Lit un virement et ses deux côtés")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Virement"),
            @ApiResponse(responseCode = "404", description = "Virement introuvable")
    })
    @GetMapping("/{id}")
    public DtoVirement lire(@AuthenticationPrincipal CustomUserDetails utilisateur, @PathVariable Long id) {
        return virementService.lire(utilisateur.getId(), id);
    }

    @Operation(summary = "Modifie le montant et les comptes d'un virement",
            description = "Changer un compte déplace le côté correspondant. Dates et notes se modifient par PUT /operations/{id}.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Virement modifié"),
            @ApiResponse(responseCode = "404", description = "Virement ou compte introuvable"),
            @ApiResponse(responseCode = "422", description = "Même compte au départ et à l'arrivée, compte archivé, ou montant nul une fois arrondi")
    })
    @PutMapping("/{id}")
    public DtoVirement modifier(@AuthenticationPrincipal CustomUserDetails utilisateur, @PathVariable Long id,
                                @Valid @RequestBody DtoVirementModification dto) {
        return virementService.modifier(utilisateur.getId(), id, dto);
    }

    @Operation(summary = "Supprime un virement et ses deux côtés")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Virement supprimé"),
            @ApiResponse(responseCode = "404", description = "Virement introuvable")
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@AuthenticationPrincipal CustomUserDetails utilisateur, @PathVariable Long id) {
        virementService.supprimer(utilisateur.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Dissocie un virement en une dépense et un revenu",
            description = "La sortie prend la catégorie de dépense choisie, l'entrée la catégorie de revenu ; le reste ne change pas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "La dépense et le revenu obtenus"),
            @ApiResponse(responseCode = "404", description = "Virement ou catégorie introuvable"),
            @ApiResponse(responseCode = "422", description = "Catégorie archivée ou du mauvais type")
    })
    @PostMapping("/{id}/dissocier")
    public DtoOperationsDissociees dissocier(@AuthenticationPrincipal CustomUserDetails utilisateur, @PathVariable Long id,
                                             @Valid @RequestBody DtoDissociationSaisie dto) {
        return virementService.dissocier(utilisateur.getId(), id, dto);
    }
}
