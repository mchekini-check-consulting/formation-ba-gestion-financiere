package com.example.gestionfinanciere.rapprochement;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RapprochementRepository extends JpaRepository<Rapprochement, Long> {

	// US-25 : rapprochements validés du dossier.
	List<Rapprochement> findByDossierId(Long dossierId);

	// Fiche facture : l'opération rapprochée de la facture, si le rapprochement est validé.
	Optional<Rapprochement> findByDossierIdAndFactureId(Long dossierId, Long factureId);

}
