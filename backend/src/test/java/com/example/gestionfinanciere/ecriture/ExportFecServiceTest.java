package com.example.gestionfinanciere.ecriture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.gestionfinanciere.banque.OperationValidee;
import com.example.gestionfinanciere.banque.OperationValideeRepository;
import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.banque.TransactionService;
import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.ecriture.ResultatExportFec.Statut;
import com.example.gestionfinanciere.plancomptable.CompteComptableRepository;

// US-40 Exporter les écritures d'une période au format FEC (RG1 à RG3, CA1, CA2).
class ExportFecServiceTest {

	private static final Instant MAINTENANT = Instant.parse("2026-07-01T09:00:00Z");
	private static final LocalDate DU = LocalDate.of(2026, 6, 1);
	private static final LocalDate AU = LocalDate.of(2026, 6, 30);
	private static final DemandeExportFec JUIN = new DemandeExportFec("2026-06-01", "2026-06-30");

	private final EcritureRepository ecritures = mock(EcritureRepository.class);
	private final CompteComptableRepository comptes = mock(CompteComptableRepository.class);
	private final DossierRepository dossiers = mock(DossierRepository.class);
	private final TransactionService transactions = mock(TransactionService.class);
	private final OperationValideeRepository operations = mock(OperationValideeRepository.class);
	private final ExportFecService service = new ExportFecService(ecritures, new EcritureService(ecritures, comptes),
			dossiers, transactions, operations, Clock.fixed(MAINTENANT, ZoneOffset.UTC));
	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, MAINTENANT, MAINTENANT);
	private final Compte lucie = Compte.administrateurDe(cabinet, "lucie@cabinet-test.fr", "x", "Lucie Moreau");
	private final Dossier boulangerie = new Dossier(cabinet, "Boulangerie Dupont", "812345679", lucie, MAINTENANT);

	@BeforeEach
	void dossier() {
		ReflectionTestUtils.setField(boulangerie, "id", 42L);
		when(dossiers.findByIdAndCabinetId(eq(42L), any())).thenReturn(Optional.of(boulangerie));
		when(comptes.findByDossierIdOrderByNumero(42L)).thenReturn(List.of());
		when(transactions.transactions(boulangerie)).thenReturn(List.of());
		when(operations.findByDossierId(42L)).thenReturn(List.of());
	}

	private Ecriture ecriture(long id, String debit, String credit) {
		Ecriture ecriture = Ecriture.operation(42L, id);
		ecriture.remplir(new CalculEcriture.Resultat(LocalDate.of(2026, 6, 10), null, "Opération " + id,
				List.of(new CalculEcriture.Ligne("627", "Opération " + id, new BigDecimal(debit), BigDecimal.ZERO),
						new CalculEcriture.Ligne("512", "Opération " + id, BigDecimal.ZERO, new BigDecimal(credit)))),
				lucie, MAINTENANT);
		ReflectionTestUtils.setField(ecriture, "id", id);
		return ecriture;
	}

	private static Transaction transaction(String reference, LocalDate date) {
		return new Transaction(reference, date, "Opération", "Banque", BigDecimal.TEN, Transaction.Sens.SORTIE,
				Transaction.Source.BOUCHON);
	}

	// CA1 : les écritures équilibrées de la période partent dans le fichier et sont marquées exportées (RG2).
	@Test
	void exporter() {
		List<Ecriture> juin = List.of(ecriture(1, "10", "10"), ecriture(2, "20", "20"), ecriture(3, "30", "30"));
		when(ecritures.aExporter(42L, DU, AU)).thenReturn(juin);

		ResultatExportFec resultat = service.exporter(lucie, 42L, JUIN);

		assertEquals(Statut.EXPORTE, resultat.statut());
		ExportFec export = resultat.export();
		assertEquals(3, export.ecritures());
		assertEquals(0, export.ecrituresDesequilibrees());
		assertEquals("812345679FEC20260630.txt", export.nomFichier());
		assertEquals(1 + 3 * 2, export.contenu().split("\r\n").length);
		assertTrue(export.contenu().contains("\t20260701\t"));
		assertTrue(juin.stream().allMatch(e -> MAINTENANT.equals(e.getExporteeLe())));
		verify(ecritures).saveAll(juin);
	}

	// CA2 : rien de nouveau depuis le dernier export : pas de fichier, rien n'est marqué.
	@Test
	void rienDeNouveau() {
		when(ecritures.aExporter(42L, DU, AU)).thenReturn(List.of());

		ExportFec export = service.exporter(lucie, 42L, JUIN).export();

		assertEquals(0, export.ecritures());
		assertNull(export.nomFichier());
		assertNull(export.contenu());
		verify(ecritures, never()).saveAll(any());
	}

	// Contrôle de l'US-30 relancé : une écriture déséquilibrée ne part pas et reste modifiable.
	@Test
	void desequilibree() {
		Ecriture bonne = ecriture(1, "10", "10");
		Ecriture fausse = ecriture(2, "20", "15");
		when(ecritures.aExporter(42L, DU, AU)).thenReturn(List.of(bonne, fausse));

		ExportFec export = service.exporter(lucie, 42L, JUIN).export();

		assertEquals(1, export.ecritures());
		assertEquals(1, export.ecrituresDesequilibrees());
		assertTrue(bonne.isExportee());
		assertFalse(fausse.isExportee());
	}

	// RG3 : opérations bancaires de la période pas encore validées, comptées ; hors période : ignorées.
	@Test
	void operationsNonValidees() {
		OperationValidee validee = mock(OperationValidee.class);
		when(validee.getReference()).thenReturn("A");
		when(operations.findByDossierId(42L)).thenReturn(List.of(validee));
		when(transactions.transactions(boulangerie)).thenReturn(List.of(transaction("A", LocalDate.of(2026, 6, 5)),
				transaction("B", DU), transaction("C", AU), transaction("D", LocalDate.of(2026, 7, 1)),
				transaction("E", LocalDate.of(2026, 5, 31))));
		when(ecritures.aExporter(42L, DU, AU)).thenReturn(List.of());

		assertEquals(2, service.exporter(lucie, 42L, JUIN).export().operationsNonValidees());
	}

	// RG1 : période obligatoire, la fin après le début ; dossier inaccessible : introuvable.
	@Test
	void refus() {
		for (DemandeExportFec demande : List.of(new DemandeExportFec(null, "2026-06-30"),
				new DemandeExportFec("2026-06-01", " "), new DemandeExportFec("juin", "2026-06-30"),
				new DemandeExportFec("2026-06-30", "2026-06-01"))) {
			ResultatExportFec resultat = service.exporter(lucie, 42L, demande);
			assertEquals(Statut.INVALIDE, resultat.statut());
			assertEquals(ExportFecService.MESSAGE_PERIODE, resultat.message());
		}
		assertEquals(Statut.INVALIDE, service.exporter(lucie, 42L, null).statut());
		when(dossiers.findByIdAndCabinetId(eq(99L), any())).thenReturn(Optional.empty());
		assertEquals(Statut.DOSSIER_INTROUVABLE, service.exporter(lucie, 99L, JUIN).statut());
		verify(ecritures, never()).aExporter(anyLong(), any(), any());
	}

}
