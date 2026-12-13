package com.example.gestionfinanciere.rapprochement;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LettrageRepository extends JpaRepository<Lettrage, Long> {

	// US-26 : le lettrage en cours de la facture (un seul à la fois).
	Optional<Lettrage> findByDossierIdAndFactureIdAndAnnuleLeIsNull(Long dossierId, Long factureId);

	// US-26 : les lettrages en cours du dossier (colonne « Lettrage » des listes de factures).
	List<Lettrage> findByDossierIdAndAnnuleLeIsNull(Long dossierId);

	// RG3 : tous les lettrages de la facture, annulés compris, du plus ancien au plus récent.
	List<Lettrage> findByDossierIdAndFactureIdOrderByLettreLeAscIdAsc(Long dossierId, Long factureId);

}
