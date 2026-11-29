package com.example.gestionfinanciere.ecriture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.plancomptable.CompteComptable;
import com.example.gestionfinanciere.plancomptable.CompteComptableRepository;

// US-49 Grand livre et US-50 Balance générale d'un dossier.
class EtatsComptablesServiceTest {

	private static final Instant MAINTENANT = Instant.parse("2026-07-10T09:00:00Z");

	private final EcritureRepository ecritures = mock(EcritureRepository.class);
	private final CompteComptableRepository comptes = mock(CompteComptableRepository.class);
	private final DossierRepository dossiers = mock(DossierRepository.class);
	private final EtatsComptablesService etats = new EtatsComptablesService(ecritures,
			new EcritureService(ecritures, comptes), dossiers);
	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, MAINTENANT, MAINTENANT);
	private final Compte lucie = Compte.administrateurDe(cabinet, "lucie@cabinet-test.fr", "x", "Lucie Moreau");
	private final List<Ecriture> journal = new ArrayList<>();

	@BeforeEach
	void dossier() {
		Dossier boulangerie = mock(Dossier.class);
		when(boulangerie.getRaisonSociale()).thenReturn("Boulangerie Dupont");
		when(dossiers.findByIdAndCabinetId(eq(42L), any())).thenReturn(Optional.of(boulangerie));
		when(comptes.findByDossierIdOrderByNumero(42L)).thenReturn(List.of(
				CompteComptable.general(42L, "607", "Achats de marchandises", MAINTENANT),
				CompteComptable.general(42L, "613", "Locations", MAINTENANT),
				CompteComptable.general(42L, "512", "Banque", MAINTENANT)));
		// Mai : loyer (avant juin : soldes d'ouverture). Juin : EDF, loyer, vente. Juillet : un achat.
		ecriture("2026-05-20", "LOY-05", "Loyer mai", ligne("613", "950", "0"), ligne("512", "0", "950"));
		ecriture("2026-06-05", "F-EDF-06", "EDF juin", ligne("607", "186.40", "0"), ligne("401", "0", "186.40"));
		ecriture("2026-06-10", "LOY-06", "Loyer juin", ligne("613", "950", "0"), ligne("512", "0", "950"));
		ecriture("2026-06-20", "F-2026-014", "Vente Café Lumière", ligne("512", "1200", "0"),
				ligne("707", "0", "1000"), ligne("44571", "0", "200"));
		ecriture("2026-07-03", "F-METRO", "Metro juillet", ligne("607", "50", "0"), ligne("401", "0", "50"));
		when(ecritures.datesDuDossier(42L))
				.thenAnswer(appel -> journal.stream().map(Ecriture::getDateEcriture).distinct().toList());
		when(ecritures.findByDossierIdAndDateEcritureLessThanEqualOrderByDateEcritureAscIdAsc(eq(42L), any()))
				.thenAnswer(appel -> journal.stream()
						.filter(e -> !e.getDateEcriture().isAfter(appel.getArgument(1, LocalDate.class))).toList());
	}

	private static CalculEcriture.Ligne ligne(String compte, String debit, String credit) {
		return new CalculEcriture.Ligne(compte, "", new BigDecimal(debit), new BigDecimal(credit));
	}

	private void ecriture(String date, String piece, String libelle, CalculEcriture.Ligne... lignes) {
		Ecriture ecriture = Ecriture.au(Ecriture.Journal.AC, 42L, (long) journal.size() + 1);
		ecriture.remplir(new CalculEcriture.Resultat(LocalDate.parse(date), piece, libelle, List.of(lignes)), lucie,
				MAINTENANT);
		journal.add(ecriture);
	}

	private static BigDecimal euros(String montant) {
		return new BigDecimal(montant);
	}

	private GrandLivre.CompteGrandLivre compte(GrandLivre grandLivre, String numero) {
		return grandLivre.comptes().stream().filter(c -> c.numero().equals(numero)).findFirst().orElseThrow();
	}

	// US-49 CA1, RG1, RG2 : comptes triés ; 607 : une ligne de 186,40 €, clôture 186,40 € débiteur.
	@Test
	void us49GrandLivreDeJuin() {
		GrandLivre grandLivre = etats.grandLivre(lucie, 42L, "2026-06", null, " ").orElseThrow();

		assertEquals("2026-06", grandLivre.periode());
		assertEquals("boulangerie-dupont", grandLivre.dossier());
		assertNull(grandLivre.du());
		assertNull(grandLivre.au());
		assertEquals(List.of("401", "44571", "512", "607", "613", "707"),
				grandLivre.comptes().stream().map(GrandLivre.CompteGrandLivre::numero).toList());
		GrandLivre.CompteGrandLivre edf = compte(grandLivre, "607");
		assertEquals("Achats de marchandises", edf.libelle());
		assertEquals(List.of(new GrandLivre.Mouvement(LocalDate.of(2026, 6, 5), "F-EDF-06", "EDF juin",
				euros("186.40"), euros("0.00"), euros("186.40"))), edf.mouvements());
		assertEquals(euros("0.00"), edf.soldeOuverture());
		assertEquals(euros("186.40"), edf.soldeCloture());

		// RG2 : solde d'ouverture (loyer de mai) et solde progressif ; créditeur = négatif.
		GrandLivre.CompteGrandLivre banque = compte(grandLivre, "512");
		assertEquals(euros("-950.00"), banque.soldeOuverture());
		assertEquals(List.of(euros("-1900.00"), euros("-700.00")),
				banque.mouvements().stream().map(GrandLivre.Mouvement::solde).toList());
		assertEquals(euros("1200.00"), banque.totalDebit());
		assertEquals(euros("950.00"), banque.totalCredit());
		assertEquals(euros("-700.00"), banque.soldeCloture());
		assertEquals(euros("2336.40"), grandLivre.totalDebit());
		assertEquals(euros("2336.40"), grandLivre.totalCredit());
	}

	// US-49 RG3 : plage de comptes 6 à 6999 ; CA3 : 613 sans mouvement en juillet, avec son solde d'ouverture.
	@Test
	void us49FiltresEtCompteSansMouvement() {
		GrandLivre charges = etats.grandLivre(lucie, 42L, "2026-06", "6", "6999").orElseThrow();
		assertEquals(List.of("607", "613"),
				charges.comptes().stream().map(GrandLivre.CompteGrandLivre::numero).toList());
		assertEquals("6", charges.du());

		GrandLivre loyer = etats.grandLivre(lucie, 42L, "2026-07", "613", "613").orElseThrow();
		GrandLivre.CompteGrandLivre compte = compte(loyer, "613");
		assertTrue(compte.mouvements().isEmpty());
		assertEquals(euros("1900.00"), compte.soldeOuverture());
		assertEquals(euros("1900.00"), compte.soldeCloture());
		assertEquals(euros("0.00"), loyer.totalDebit());

		// Exercice 2026 : toutes les écritures, aucun solde d'ouverture.
		GrandLivre exercice = etats.grandLivre(lucie, 42L, "2026", null, null).orElseThrow();
		assertEquals(euros("0.00"), compte(exercice, "613").soldeOuverture());
		assertEquals(2, compte(exercice, "607").mouvements().size());
	}

	@Test
	void plageDeComptes() {
		assertTrue(EtatsComptablesService.dansLaPlage("607", "6", "6999"));
		assertTrue(EtatsComptablesService.dansLaPlage("6071", "607", "607"));
		assertFalse(EtatsComptablesService.dansLaPlage("706", "6", "6999"));
		assertFalse(EtatsComptablesService.dansLaPlage("512", "6", null));
		assertTrue(EtatsComptablesService.dansLaPlage("512", null, null));
		assertFalse(EtatsComptablesService.plageInvalide(null, " "));
		assertFalse(EtatsComptablesService.plageInvalide("6", "6999"));
		assertTrue(EtatsComptablesService.plageInvalide("six", null));
		assertTrue(EtatsComptablesService.plageInvalide(null, "6-7"));
	}

	// US-50 CA1, CA2, RG1 à RG3 : mouvements de juin seulement, sous-totaux par classe, balance équilibrée ;
	// 607 : solde débiteur de 186,40 €, comme son solde de clôture au grand livre.
	@Test
	void us50BalanceDeJuin() {
		Balance balance = etats.balance(lucie, 42L, "2026-06").orElseThrow();

		assertEquals("boulangerie-dupont", balance.dossier());
		assertEquals(List.of("4", "5", "6", "7"), balance.classes().stream().map(Balance.Classe::classe).toList());
		Balance.Classe charges = balance.classes().get(2);
		assertEquals("Comptes de charges", charges.libelle());
		assertEquals(List.of(
				new Balance.LigneBalance("607", "Achats de marchandises", euros("186.40"), euros("0.00"),
						euros("186.40"), euros("0.00")),
				new Balance.LigneBalance("613", "Locations", euros("950.00"), euros("0.00"), euros("950.00"),
						euros("0.00"))),
				charges.comptes());
		assertEquals(euros("1136.40"), charges.soldeDebiteur());
		Balance.LigneBalance banque = balance.classes().get(1).comptes().get(0);
		assertEquals(euros("250.00"), banque.soldeDebiteur());
		Balance.Classe tiers = balance.classes().get(0);
		assertEquals(euros("386.40"), tiers.soldeCrediteur());
		assertNull(tiers.comptes().get(0).libelle());

		assertEquals(euros("2336.40"), balance.debit());
		assertEquals(euros("2336.40"), balance.credit());
		assertEquals(balance.soldeDebiteur(), balance.soldeCrediteur());
		assertTrue(balance.equilibree());
		assertEquals(euros("0.00"), balance.ecart());
	}

	// US-50 CA3 : une anomalie crée 10 € d'écart entre débits et crédits.
	@Test
	void us50BalanceDesequilibree() {
		ecriture("2026-06-25", "ANOMALIE", "Anomalie", ligne("607", "20", "0"), ligne("401", "0", "10"));
		Balance balance = etats.balance(lucie, 42L, "2026-06").orElseThrow();
		assertFalse(balance.equilibree());
		assertEquals(euros("10.00"), balance.ecart());
	}

	// Période inconnue : le mois le plus récent ; aucune écriture : période vide ; dossier inaccessible : vide.
	@Test
	void periodesEtDossier() {
		assertEquals("2026-07", etats.balance(lucie, 42L, "1999-01").orElseThrow().periode());
		assertTrue(etats.grandLivre(lucie, 99L, null, null, null).isEmpty());
		assertTrue(etats.balance(lucie, 99L, null).isEmpty());

		journal.clear();
		Balance vide = etats.balance(lucie, 42L, null).orElseThrow();
		assertNull(vide.periode());
		assertTrue(vide.classes().isEmpty());
		assertTrue(vide.equilibree());
		assertTrue(etats.grandLivre(lucie, 42L, null, null, null).orElseThrow().comptes().isEmpty());
	}

	@Test
	void nomDuFichier() {
		assertEquals("boulangerie-dupont", EtatsComptablesService.nomFichier("Boulangerie Dupont"));
		assertEquals("cafe-l-etoile-sarl", EtatsComptablesService.nomFichier("  Café L'Étoile (SARL) "));
		assertEquals("dossier", EtatsComptablesService.nomFichier(null));
	}

}
