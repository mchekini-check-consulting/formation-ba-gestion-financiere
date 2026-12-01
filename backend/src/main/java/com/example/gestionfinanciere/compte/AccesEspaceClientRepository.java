package com.example.gestionfinanciere.compte;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccesEspaceClientRepository extends JpaRepository<AccesEspaceClient, Long> {

	// US-14, US-17 : l'entreprise a-t-elle déjà un dirigeant invité ?
	boolean existsByDossierId(Long dossierId);

	// US-14 RG2 : dirigeant de l'entreprise, pour renvoyer son invitation.
	Optional<AccesEspaceClient> findFirstByDossierIdOrderByIdDesc(Long dossierId);

}
