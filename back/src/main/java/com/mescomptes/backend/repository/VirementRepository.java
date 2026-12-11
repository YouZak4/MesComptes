package com.mescomptes.backend.repository;

import com.mescomptes.backend.model.entities.Virement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface VirementRepository extends JpaRepository<Virement, Long> {

    Optional<Virement> findByIdAndUtilisateurId(Long id, UUID utilisateurId);
}
