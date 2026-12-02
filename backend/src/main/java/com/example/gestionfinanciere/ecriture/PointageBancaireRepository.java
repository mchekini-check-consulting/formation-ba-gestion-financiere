package com.example.gestionfinanciere.ecriture;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PointageBancaireRepository extends JpaRepository<PointageBancaire, Long> {

	List<PointageBancaire> findByLigneEcritureIdIn(Collection<Long> lignes);

	Optional<PointageBancaire> findByLigneEcritureId(Long ligneEcritureId);

}
