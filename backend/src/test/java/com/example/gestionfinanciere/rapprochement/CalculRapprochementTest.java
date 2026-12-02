package com.example.gestionfinanciere.rapprochement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.rapprochement.CalculRapprochement.Motif;
import com.example.gestionfinanciere.rapprochement.CalculRapprochement.Proposition;
import com.example.gestionfinanciere.rapprochement.CalculRapprochement.Statut;

// US-25 Rapprocher les opérations avec les factures : règles RG1 et RG2.
class CalculRapprochementTest {

	static final LocalDate JOUR = LocalDate.of(2026, 11, 20);

	static Transaction operation(String reference, String libelle, String tiers, String montant,
			Transaction.Sens sens) {
		return new Transaction(reference, JOUR, libelle, tiers, new BigDecimal(montant), sens,
				Transaction.Source.BOUCHON);
	}

	static Facture facture(long id, Facture.Sens sens, String tiers, String ttc, LocalDate date) {
		Facture facture = new Facture(null, sens, "facture-" + id + ".pdf", "application/pdf", Instant.EPOCH, null);
		ReflectionTestUtils.setField(facture, "id", id);
		ReflectionTestUtils.setField(facture, "nomTiers", tiers);
		ReflectionTestUtils.setField(facture, "montantTtc", ttc == null ? null : new BigDecimal(ttc));
		ReflectionTestUtils.setField(facture, "dateEmission", date);
		return facture;
	}

	private final Transaction edf = operation("bouchon-22", "PRLV SEPA EDF - Facture electricite octobre", "EDF",
			"186.40", Transaction.Sens.SORTIE);
	private final Transaction virement = operation("bouchon-40", "VIR Traiteur Rousseau - Facture F-107",
			"Traiteur Rousseau", "1480.00", Transaction.Sens.ENTREE);
	private final Transaction paiement = operation("bouchon-41", "CB Materiel cuisine", "Cuisine Pro", "349.00",
			Transaction.Sens.SORTIE);

	private static Proposition seule(List<Transaction> operations, List<Facture> factures) {
		return CalculRapprochement.proposer(operations, factures, Map.of()).get(0);
	}

	// CA1 : prélèvement EDF de 186,40 € et facture EDF de 186,40 € -> « Rapprochée » avec la facture EDF.
	@Test
	void ca1Rapprochee() {
		Facture factureEdf = facture(1, Facture.Sens.ACHAT, "EDF", "186.40", JOUR.minusDays(5));

		Proposition p = seule(List.of(edf), List.of(factureEdf));

		assertEquals(Statut.RAPPROCHEE, p.statut());
		assertSame(factureEdf, p.facture());
		assertNull(p.motif());
		assertEquals(0, p.ecart().signum());
		assertFalse(p.validee());
	}

	// CA2 : virement de 1 480 € et facture F-107 de 1 500 € -> « À vérifier », écart de 20 €.
	@Test
	void ca2Ecart() {
		Facture f107 = facture(2, Facture.Sens.VENTE, "Traiteur Rousseau", "1500.00", JOUR.minusDays(3));

		Proposition p = seule(List.of(virement), List.of(f107));

		assertEquals(Statut.A_VERIFIER, p.statut());
		assertEquals(Motif.ECART_MONTANT, p.motif());
		assertEquals(new BigDecimal("20.00"), p.ecart());
		assertSame(f107, p.facture());
	}

	// CA3 : paiement de 349 € sans facture -> « Justificatif manquant ».
	@Test
	void ca3JustificatifManquant() {
		Proposition p = seule(List.of(paiement), List.of(facture(1, Facture.Sens.ACHAT, "EDF", "186.40", JOUR)));

		assertEquals(Statut.JUSTIFICATIF_MANQUANT, p.statut());
		assertNull(p.facture());
		assertNull(p.ecart());
	}

	// RG1 : à 10 jours près, pas au-delà.
	@Test
	void dixJoursPresPasAuDela() {
		assertEquals(Statut.RAPPROCHEE,
				seule(List.of(edf), List.of(facture(1, Facture.Sens.ACHAT, "EDF", "186.40", JOUR.plusDays(10))))
						.statut());
		assertEquals(Statut.JUSTIFICATIF_MANQUANT,
				seule(List.of(edf), List.of(facture(1, Facture.Sens.ACHAT, "EDF", "186.40", JOUR.minusDays(11))))
						.statut());
	}

	// Une sortie ne se rapproche que d'un achat, une entrée que d'une vente.
	@Test
	void sensDeLaFacture() {
		assertEquals(Statut.JUSTIFICATIF_MANQUANT,
				seule(List.of(edf), List.of(facture(1, Facture.Sens.VENTE, "EDF", "186.40", JOUR))).statut());
	}

	// Sans montant TTC ou sans date (lecture en cours ou à compléter), la facture n'est pas proposée.
	@Test
	void factureIncomplete() {
		assertEquals(Statut.JUSTIFICATIF_MANQUANT,
				seule(List.of(edf), List.of(facture(1, Facture.Sens.ACHAT, "EDF", null, JOUR))).statut());
		assertEquals(Statut.JUSTIFICATIF_MANQUANT,
				seule(List.of(edf), List.of(facture(1, Facture.Sens.ACHAT, "EDF", "186.40", null))).statut());
	}

	// RG2 : même montant mais tiers absent du libellé -> « À vérifier ».
	@Test
	void tiersAbsent() {
		Proposition p = seule(List.of(edf), List.of(facture(1, Facture.Sens.ACHAT, "Engie", "186.40", JOUR)));

		assertEquals(Statut.A_VERIFIER, p.statut());
		assertEquals(Motif.TIERS_ABSENT, p.motif());
	}

	// Ni le montant ni le tiers : rien à proposer.
	@Test
	void niMontantNiTiers() {
		assertEquals(Statut.JUSTIFICATIF_MANQUANT,
				seule(List.of(edf), List.of(facture(1, Facture.Sens.ACHAT, "Engie", "99.00", JOUR))).statut());
	}

	// RG2 : informations de la facture à vérifier (confiance de lecture sous 80 %) -> « À vérifier ».
	@Test
	void factureAVerifier() {
		Facture douteuse = facture(1, Facture.Sens.ACHAT, "EDF", "186.40", JOUR);
		ReflectionTestUtils.setField(douteuse, "lectureAVerifier", Boolean.TRUE);

		Proposition p = seule(List.of(edf), List.of(douteuse));

		assertEquals(Statut.A_VERIFIER, p.statut());
		assertEquals(Motif.FACTURE_A_VERIFIER, p.motif());
	}

	// Une facture n'est proposée qu'une fois : la correspondance exacte passe avant l'écart.
	@Test
	void uneFactureUneOperation() {
		Transaction edfBis = operation("bouchon-23", "PRLV SEPA EDF", "EDF", "190.00", Transaction.Sens.SORTIE);
		Facture factureEdf = facture(1, Facture.Sens.ACHAT, "EDF", "186.40", JOUR);

		List<Proposition> propositions = CalculRapprochement.proposer(List.of(edfBis, edf), List.of(factureEdf),
				Map.of());

		assertEquals(Statut.JUSTIFICATIF_MANQUANT, propositions.get(0).statut());
		assertEquals(Statut.RAPPROCHEE, propositions.get(1).statut());
		assertSame(factureEdf, propositions.get(1).facture());
	}

	// RG3 : rapprochement validé -> « Rapprochée », sa facture n'est plus proposée ailleurs.
	@Test
	void rapprochementValide() {
		Transaction edfBis = operation("bouchon-23", "PRLV SEPA EDF", "EDF", "186.40", Transaction.Sens.SORTIE);
		Facture factureEdf = facture(1, Facture.Sens.ACHAT, "EDF", "190.00", JOUR);

		List<Proposition> propositions = CalculRapprochement.proposer(List.of(edf, edfBis), List.of(factureEdf),
				Map.of("bouchon-22", factureEdf));

		assertEquals(Statut.RAPPROCHEE, propositions.get(0).statut());
		assertTrue(propositions.get(0).validee());
		assertEquals(new BigDecimal("3.60"), propositions.get(0).ecart());
		assertEquals(Statut.JUSTIFICATIF_MANQUANT, propositions.get(1).statut());
	}

	// RG1 : nom du tiers dans le libellé, sans tenir compte des majuscules, accents ni ponctuation.
	@Test
	void tiersReconnu() {
		Transaction t = operation("r", "VIR Hôtel du Parc - Facture 0039", "", "1", Transaction.Sens.ENTREE);
		assertTrue(CalculRapprochement.tiersReconnu(t, "HOTEL DU PARC"));
		assertFalse(CalculRapprochement.tiersReconnu(t, "Parcs"));
		assertFalse(CalculRapprochement.tiersReconnu(t, null));
		assertFalse(CalculRapprochement.tiersReconnu(t, " - "));
		// Tiers de l'opération et de la facture qui se contiennent : « EDF » et « EDF SA ».
		assertTrue(CalculRapprochement.tiersReconnu(edf, "EDF SA"));
		assertTrue(CalculRapprochement.tiersReconnu(
				operation("r", "PRLV SEPA", "Orange Business", "1", Transaction.Sens.SORTIE), "Orange"));
		assertFalse(CalculRapprochement.tiersReconnu(
				operation("r", "PRLV SEPA", null, "1", Transaction.Sens.SORTIE), "Orange"));
	}

	// RG1 : noms comparés sans majuscules, accents (y compris signes combinés ou encadrants) ni ponctuation.
	@Test
	void normaliserRetireAccentsMajusculesEtPonctuation() {
		assertEquals("", CalculRapprochement.normaliser(null));
		assertEquals("", CalculRapprochement.normaliser(" -- . "));
		assertEquals("societe generale s a", CalculRapprochement.normaliser("  Société Générale, S.A. "));
		assertEquals("edf 2026", CalculRapprochement.normaliser("EDF/2026"));
		assertEquals("ab", CalculRapprochement.normaliser("aःb"));
		assertEquals("ab", CalculRapprochement.normaliser("a⃝b"));
		assertEquals("i", CalculRapprochement.normaliser("İ"));
	}

}
