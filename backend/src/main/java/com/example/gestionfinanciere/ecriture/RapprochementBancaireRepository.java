package com.example.gestionfinanciere.ecriture;

import java.time.LocalDate;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RapprochementBancaireRepository extends JpaRepository<RapprochementBancaire, Long> {

	Optional<RapprochementBancaire> findByDossierIdAndMois(Long dossierId, LocalDate mois);

}
