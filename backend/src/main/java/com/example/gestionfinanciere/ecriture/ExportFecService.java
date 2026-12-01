package com.example.gestionfinanciere.ecriture;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.gestionfinanciere.banque.OperationValidee;
import com.example.gestionfinanciere.banque.OperationValideeRepository;
import com.example.gestionfinanciere.banque.TransactionService;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.AccesDossier;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.ecriture.ResultatExportFec.Statut;
import com.example.gestionfinanciere.logging.EvenementMetier;
import com.example.gestionfinanciere.logging.Loggable;

/**
 * US-40 Exporter les écritures d'une période au format FEC. Mêmes droits que le dossier (US-11 RG3,
 * US-20) : un dossier inaccessible donne la même réponse qu'un dossier inexistant.
 * RG1 : par dossier et par période. RG2 : seules les écritures jamais exportées partent, puis elles sont
 * marquées exportées (plus modifiables, jamais exportées deux fois : CA2). Contrôle de l'US-30 relancé :
 * une écriture déséquilibrée ne part pas, elle est comptée. RG3 : les opérations bancaires non validées
 * n'ont pas d'écriture, elles ne partent donc pas ; leur nombre est renvoyé.
 */
@Service
@Loggable
public class ExportFecService {

	static final String MESSAGE_PERIODE = "Indiquez une période valide : une date de début et une date de fin";

	private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

	private final EcritureRepository ecritures;
	private final EcritureService service;
	private final DossierRepository dossiers;
	private final TransactionService transactions;
	private final OperationValideeRepository operations;
	private final Clock horloge;

	public ExportFecService(EcritureRepository ecritures, EcritureService service, DossierRepository dossiers,
			TransactionService transactions, OperationValideeRepository operations, Clock horloge) {
		this.ecritures = ecritures;
		this.service = service;
		this.dossiers = dossiers;
		this.transactions = transactions;
		this.operations = operations;
		this.horloge = horloge;
	}

	@Transactional
	public ResultatExportFec exporter(Compte collaborateur, Long dossierId, DemandeExportFec demande) {
		Optional<Dossier> dossier = AccesDossier.dossierAccessible(dossiers, collaborateur, dossierId);
		if (dossier.isEmpty()) {
			return ResultatExportFec.refus(Statut.DOSSIER_INTROUVABLE, null);
		}
		Optional<LocalDate> du = date(demande == null ? null : demande.du());
		Optional<LocalDate> au = date(demande == null ? null : demande.au());
		if (du.isEmpty() || au.isEmpty() || au.get().isBefore(du.get())) {
			return ResultatExportFec.refus(Statut.INVALIDE, MESSAGE_PERIODE);
		}
		List<Ecriture> periode = ecritures.aExporter(dossierId, du.get(), au.get());
		List<Ecriture> equilibrees = periode.stream().filter(e -> e.enValeur().equilibree()).toList();
		int nonValidees = operationsNonValidees(dossier.get(), du.get(), au.get());
		Instant maintenant = horloge.instant();
		String nom = null;
		String contenu = null;
		if (!equilibrees.isEmpty()) {
			nom = FichierFec.nom(dossier.get().getSiren(), au.get());
			contenu = FichierFec.contenu(equilibrees, service.libelles(dossierId),
					LocalDate.ofInstant(maintenant, PARIS));
			equilibrees.forEach(ecriture -> ecriture.marquerExportee(maintenant));
			ecritures.saveAll(equilibrees);
		}
		ExportFec export = new ExportFec(du.get(), au.get(), nom, contenu, equilibrees.size(),
				periode.size() - equilibrees.size(), nonValidees);
		EvenementMetier.de("ecriture.export_fec", equilibrees.isEmpty() ? "vide" : "exporte")
				.avec(collaborateur.identifiantsPourLogs()).avec("dossierId", dossierId)
				.avec("ecritures", export.ecritures()).avec("ecrituresDesequilibrees", export.ecrituresDesequilibrees())
				.avec("operationsNonValidees", nonValidees).info();
		return ResultatExportFec.exporte(export);
	}

	// RG3 : opérations bancaires de la période qui n'ont pas (encore) été validées.
	private int operationsNonValidees(Dossier dossier, LocalDate du, LocalDate au) {
		Set<String> validees = operations.findByDossierId(dossier.getId()).stream()
				.map(OperationValidee::getReference).collect(Collectors.toSet());
		return (int) transactions.transactions(dossier).stream()
				.filter(t -> !t.date().isBefore(du) && !t.date().isAfter(au) && !validees.contains(t.reference()))
				.count();
	}

	private static Optional<LocalDate> date(String valeur) {
		if (valeur == null || valeur.isBlank()) {
			return Optional.empty();
		}
		try {
			return Optional.of(LocalDate.parse(valeur.trim()));
		} catch (DateTimeParseException e) {
			return Optional.empty();
		}
	}

}
