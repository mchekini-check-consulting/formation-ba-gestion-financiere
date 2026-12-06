package com.example.gestionfinanciere.ecriture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.gestionfinanciere.banque.OperationValidee;
import com.example.gestionfinanciere.banque.OperationValideeRepository;
import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureRepository;
import com.example.gestionfinanciere.plancomptable.CompteComptable;
import com.example.gestionfinanciere.plancomptable.CompteComptableRepository;

// US-59 Consulter la balance fournisseur (PTO-100).
class BalanceTiersServiceTest {

	private static final Instant MAINTENANT = Instant.parse("2026-07-10T09:00:00Z");

	private final EcritureRepository ecritures = mock(EcritureRepository.class);
	private final CompteComptableRepository comptes = mock(CompteComptableRepository.class);
	private final DossierRepository dossiers = mock(DossierRepository.class);
	private final FactureRepository factures = mock(FactureRepository.class);
	private final OperationValideeRepository operations = mock(OperationValideeRepository.class);
	private final BalanceTiersService service = new BalanceTiersService(ecritures,
			new EcritureService(ecritures, comptes), dossiers, factures, operations);
	private final EtatsComptablesService etats = new EtatsComptablesService(ecritures,
			new EcritureService(ecritures, comptes), dossiers);
	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, MAINTENANT, MAINTENANT);
	private final Compte lucie = Compte.administrateurDe(cabinet, "lucie@cabinet-test.fr", "x", "Lucie Moreau");
	private final List<Ecriture> journal = new ArrayList<>();
	private final List<Facture> lesFactures = new ArrayList<>();
	private final List<OperationValidee> lesOperations = new ArrayList<>();

	@BeforeEach
	void dossier() {
		Dossier boulangerie = mock(Dossier.class);
		when(boulangerie.getRaisonSociale()).thenReturn("Boulangerie Dupont");
		when(dossiers.findByIdAndCabinetId(eq(42L), any())).thenReturn(Optional.of(boulangerie));
		when(comptes.findByDossierIdOrderByNumero(42L)).thenReturn(List.of(
				CompteComptable.general(42L, "401", "Fournisseurs", MAINTENANT),
				CompteComptable.general(42L, "4011", "Fournisseurs – immobilisations", MAINTENANT)));
		when(ecritures.datesDuDossier(42L))
				.thenAnswer(appel -> journal.stream().map(Ecriture::getDateEcriture).distinct().toList());
		when(ecritures.findByDossierIdAndDateEcritureBetweenOrderByDateEcritureAscIdAsc(eq(42L), any(), any()))
				.thenAnswer(appel -> journal.stream()
						.filter(e -> !e.getDateEcriture().isBefore(appel.getArgument(1, LocalDate.class))
								&& !e.getDateEcriture().isAfter(appel.getArgument(2, LocalDate.class)))
						.toList());
		when(ecritures.findByDossierIdAndDateEcritureLessThanEqualOrderByDateEcritureAscIdAsc(eq(42L), any()))
				.thenAnswer(appel -> journal.stream()
						.filter(e -> !e.getDateEcriture().isAfter(appel.getArgument(1, LocalDate.class))).toList());
		when(factures.findAllById(anyCollection())).thenAnswer(appel -> lesFactures.stream()
				.filter(f -> appel.<Collection<Long>>getArgument(0).contains(f.getId())).toList());
		when(operations.findAllById(anyCollection())).thenAnswer(appel -> lesOperations.stream()
				.filter(o -> appel.<Collection<Long>>getArgument(0).contains(o.getId())).toList());
	}

	private static CalculEcriture.Ligne ligne(String compte, String debit, String credit) {
		return new CalculEcriture.Ligne(compte, "", new BigDecimal(debit), new BigDecimal(credit));
	}

	// Facture d'achat du tiers, au journal des achats.
	private void facture(long id, String tiers, String date, String piece, CalculEcriture.Ligne... lignes) {
		Facture facture = mock(Facture.class);
		when(facture.getId()).thenReturn(id);
		when(facture.getNomTiers()).thenReturn(tiers);
		lesFactures.add(facture);
		Ecriture ecriture = Ecriture.au(Ecriture.Journal.AC, 42L, id);
		ecriture.remplir(new CalculEcriture.Resultat(LocalDate.parse(date), piece, tiers + " " + piece,
				List.of(lignes)), lucie, MAINTENANT);
		journal.add(ecriture);
	}

	// Opération bancaire validée (paiement sur le 401).
	private void operation(long id, String tiers, String date, CalculEcriture.Ligne... lignes) {
		OperationValidee operation = mock(OperationValidee.class);
		when(operation.getId()).thenReturn(id);
		when(operation.getTiers()).thenReturn(tiers);
		lesOperations.add(operation);
		Ecriture ecriture = Ecriture.operation(42L, id);
		ecriture.remplir(new CalculEcriture.Resultat(LocalDate.parse(date), null, "Virement " + tiers,
				List.of(lignes)), lucie, MAINTENANT);
		journal.add(ecriture);
	}

	private static BigDecimal euros(String montant) {
		return new BigDecimal(montant);
	}

	private BalanceTiers.CompteTiers compte(BalanceTiers balance, String code) {
		return balance.comptes().stream().filter(c -> c.compte().equals(code)).findFirst().orElseThrow();
	}

	// CA1, RG1, RG2 : facture EDF non payée, crédit 186,40 €, solde créditeur 186,40 €.
	@Test
	void us59Ca1FactureNonPayee() {
		facture(1, "EDF", "2026-06-12", "F-EDF-06", ligne("606", "155.33", "0"), ligne("44566", "31.07", "0"),
				ligne("401", "0", "186.40"));
		facture(2, "Moulins Bertrand", "2026-06-18", "0142", ligne("607", "2450", "0"), ligne("401", "0", "2450"));

		BalanceTiers juin = service.fournisseurs(lucie, 42L, "2026-06").orElseThrow();

		assertEquals("2026-06", juin.periode());
		assertEquals("401", juin.racine());
		assertEquals("boulangerie-dupont", juin.dossier());
		assertEquals(List.of("401EDF", "401MOULINS"), juin.comptes().stream().map(BalanceTiers.CompteTiers::compte).toList());
		BalanceTiers.CompteTiers edf = compte(juin, "401EDF");
		assertEquals("EDF", edf.tiers());
		assertEquals(euros("0.00"), edf.debit());
		assertEquals(euros("186.40"), edf.credit());
		assertEquals(euros("186.40"), edf.soldeCrediteur());
		assertEquals(euros("0.00"), edf.soldeDebiteur());
		// RG4 : ses écritures.
		assertEquals(1, edf.ecritures().size());
		assertEquals("EDF F-EDF-06", edf.ecritures().get(0).libelle());
		assertEquals("F-EDF-06", edf.ecritures().get(0).piece());
		// RG2 : total général.
		assertEquals(euros("2636.40"), juin.credit());
		assertEquals(euros("2636.40"), juin.soldeCrediteur());
	}

	// CA2 : facture payée par un virement validé sur le 401 ; même tiers malgré la casse ; RG3 : total =
	// solde du 401 de la balance générale.
	@Test
	void us59Ca2FacturePayee() {
		facture(1, "EDF", "2026-06-12", "F-EDF-06", ligne("606", "186.40", "0"), ligne("401", "0", "186.40"));
		operation(5, "edf ", "2026-06-15", ligne("401", "186.40", "0"), ligne("512", "0", "186.40"));
		facture(2, "Moulins Bertrand", "2026-06-18", "0142", ligne("607", "2450", "0"), ligne("401", "0", "2450"));

		BalanceTiers juin = service.fournisseurs(lucie, 42L, null).orElseThrow();

		BalanceTiers.CompteTiers edf = compte(juin, "401EDF");
		assertEquals(euros("186.40"), edf.debit());
		assertEquals(euros("186.40"), edf.credit());
		assertEquals(euros("0.00"), edf.soldeCrediteur());
		assertEquals(euros("0.00"), edf.soldeDebiteur());
		assertEquals(2, edf.ecritures().size());
		assertEquals(2, juin.comptes().size());

		Balance.LigneBalance compte401 = etats.balance(lucie, 42L, "2026-06").orElseThrow().classes().stream()
				.flatMap(c -> c.comptes().stream()).filter(l -> l.numero().equals("401")).findFirst().orElseThrow();
		assertEquals(compte401.debit(), juin.debit());
		assertEquals(compte401.credit(), juin.credit());
		assertEquals(compte401.soldeCrediteur(), juin.soldeCrediteur().subtract(juin.soldeDebiteur()));
	}

	// Sous-compte du plan, tiers absent, période passée et autres comptes ignorés.
	@Test
	void us59SousCompteEtTiersAbsent() {
		facture(1, "Brico Pro", "2026-05-20", "B-1", ligne("2154", "900", "0"), ligne("4011", "0", "900"));
		facture(2, null, "2026-05-22", "X", ligne("606", "10", "0"), ligne("401", "0", "10"));
		operation(3, "Client Café", "2026-05-25", ligne("512", "50", "0"), ligne("706", "0", "50"));
		facture(4, "EDF", "2026-06-12", "F-EDF-06", ligne("606", "186.40", "0"), ligne("401", "0", "186.40"));

		BalanceTiers mai = service.fournisseurs(lucie, 42L, "2026-05").orElseThrow();

		assertEquals(List.of("401", "4011"), mai.comptes().stream().map(BalanceTiers.CompteTiers::compte).toList());
		assertEquals(BalanceTiersService.SANS_TIERS, mai.comptes().get(0).tiers());
		assertEquals("Fournisseurs – immobilisations", mai.comptes().get(1).tiers());
		assertEquals(euros("910.00"), mai.credit());
		// Exercice : mai et juin.
		assertEquals(3, service.fournisseurs(lucie, 42L, "2026").orElseThrow().comptes().size());
	}

	// CA3 : aucune écriture ; RG5 : dossier non attribué.
	@Test
	void us59Ca3AucuneEcritureEtDossierInaccessible() {
		BalanceTiers vide = service.fournisseurs(lucie, 42L, "2026-06").orElseThrow();
		assertNull(vide.periode());
		assertTrue(vide.comptes().isEmpty());
		assertEquals(euros("0.00"), vide.soldeCrediteur());

		when(dossiers.findByIdAndCabinetId(eq(99L), any())).thenReturn(Optional.empty());
		assertTrue(service.fournisseurs(lucie, 99L, null).isEmpty());
	}

	@Test
	void us59Codes() {
		assertEquals("401MOULINS", BalanceTiersService.code("401", "Moulins Bertrand"));
		assertEquals("401ETS", BalanceTiersService.code("401", "Éts. Lefèvre"));
		assertEquals("401LOREAL", BalanceTiersService.code("401", "L'Oréal"));
		assertEquals("401", BalanceTiersService.code("401", BalanceTiersService.SANS_TIERS));
		assertEquals("cafe lumiere", BalanceTiersService.cle("  Café   Lumière "));
	}

	// US-60 Facture de vente du client, au journal des ventes.
	private void vente(long id, String tiers, String date, String piece, CalculEcriture.Ligne... lignes) {
		Facture facture = mock(Facture.class);
		when(facture.getId()).thenReturn(id);
		when(facture.getNomTiers()).thenReturn(tiers);
		lesFactures.add(facture);
		Ecriture ecriture = Ecriture.au(Ecriture.Journal.VT, 42L, id);
		ecriture.remplir(new CalculEcriture.Resultat(LocalDate.parse(date), piece, tiers + " " + piece,
				List.of(lignes)), lucie, MAINTENANT);
		journal.add(ecriture);
	}

	// US-60 CA1 : facture F-2026-014 non encaissée, débit et solde débiteur de 1 440,00 € ; les
	// fournisseurs n'y figurent pas.
	@Test
	void us60Ca1FactureNonEncaissee() {
		vente(10, "Mairie de Lyon", "2026-06-12", "F-2026-014", ligne("411", "1440", "0"), ligne("706", "0", "1200"),
				ligne("44571", "0", "240"));
		facture(1, "EDF", "2026-06-12", "F-EDF-06", ligne("606", "186.40", "0"), ligne("401", "0", "186.40"));

		BalanceTiers juin = service.clients(lucie, 42L, "2026-06").orElseThrow();

		assertEquals("411", juin.racine());
		assertEquals(1, juin.comptes().size());
		BalanceTiers.CompteTiers mairie = compte(juin, "411MAIRIE");
		assertEquals("Mairie de Lyon", mairie.tiers());
		assertEquals(euros("1440.00"), mairie.debit());
		assertEquals(euros("1440.00"), mairie.soldeDebiteur());
		assertEquals(euros("0.00"), mairie.soldeCrediteur());
		assertEquals(euros("1440.00"), juin.soldeDebiteur());
	}

	// US-60 CA2 : encaissement validé sur le 411, solde nul ; RG3 : total = solde du 411 de la balance générale.
	@Test
	void us60Ca2FactureEncaissee() {
		vente(10, "Mairie de Lyon", "2026-06-12", "F-2026-014", ligne("411", "1440", "0"), ligne("706", "0", "1440"));
		operation(6, "MAIRIE DE LYON", "2026-06-18", ligne("512", "1440", "0"), ligne("411", "0", "1440"));

		BalanceTiers juin = service.clients(lucie, 42L, "2026-06").orElseThrow();

		BalanceTiers.CompteTiers mairie = compte(juin, "411MAIRIE");
		assertEquals(euros("1440.00"), mairie.credit());
		assertEquals(euros("0.00"), mairie.soldeDebiteur());
		assertEquals(euros("0.00"), mairie.soldeCrediteur());
		assertEquals(2, mairie.ecritures().size());
		Balance.LigneBalance compte411 = etats.balance(lucie, 42L, "2026-06").orElseThrow().classes().stream()
				.flatMap(c -> c.comptes().stream()).filter(l -> l.numero().equals("411")).findFirst().orElseThrow();
		assertEquals(compte411.debit(), juin.debit());
		assertEquals(compte411.credit(), juin.credit());
	}

	// US-60 CA3 : aucune facture client ; RG5 : dossier non attribué.
	@Test
	void us60Ca3AucuneEcriture() {
		facture(1, "EDF", "2026-06-12", "F-EDF-06", ligne("606", "186.40", "0"), ligne("401", "0", "186.40"));
		assertTrue(service.clients(lucie, 42L, "2026-06").orElseThrow().comptes().isEmpty());
		when(dossiers.findByIdAndCabinetId(eq(99L), any())).thenReturn(Optional.empty());
		assertTrue(service.clients(lucie, 99L, null).isEmpty());
	}

}
