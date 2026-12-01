package com.example.gestionfinanciere.ecriture;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EcritureRepository extends JpaRepository<Ecriture, Long> {

	// US-56 : l'écriture d'une facture (une au plus).
	Optional<Ecriture> findByFactureId(Long factureId);

	// US-47 : dates des écritures d'un dossier, pour proposer les périodes du journal.
	@Query("select distinct e.dateEcriture from Ecriture e where e.dossierId = :dossierId")
	List<LocalDate> datesDuDossier(@Param("dossierId") Long dossierId);

	// US-47 RG1 : écritures d'un dossier sur une période, avec leurs lignes, dans l'ordre du journal.
	@EntityGraph(attributePaths = "lignes")
	List<Ecriture> findByDossierIdAndDateEcritureBetweenOrderByDateEcritureAscIdAsc(Long dossierId, LocalDate du,
			LocalDate au);

	// US-49, US-50 : écritures d'un dossier jusqu'à une date (soldes d'ouverture et mouvements de la période),
	// avec leurs lignes, dans l'ordre du journal.
	@EntityGraph(attributePaths = "lignes")
	List<Ecriture> findByDossierIdAndDateEcritureLessThanEqualOrderByDateEcritureAscIdAsc(Long dossierId,
			LocalDate au);

	// US-47 : une écriture du dossier.
	Optional<Ecriture> findByIdAndDossierId(Long id, Long dossierId);

	// US-30 : l'écriture d'une opération bancaire validée (une au plus).
	Optional<Ecriture> findByOperationId(Long operationId);

	// US-40 RG2, CA2 : écritures d'une période jamais exportées, dans l'ordre du journal. Verrouillées jusqu'à la
	// fin de l'export : deux exports lancés en même temps ne peuvent pas prendre les mêmes écritures.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from Ecriture e where e.dossierId = :dossierId and e.dateEcriture between :du and :au"
			+ " and e.exporteeLe is null order by e.dateEcriture, e.id")
	List<Ecriture> aExporter(@Param("dossierId") Long dossierId, @Param("du") LocalDate du,
			@Param("au") LocalDate au);

}
