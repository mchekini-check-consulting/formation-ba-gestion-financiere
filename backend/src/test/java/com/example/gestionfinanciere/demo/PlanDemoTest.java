package com.example.gestionfinanciere.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.example.gestionfinanciere.banque.BouchonTransactions;
import com.example.gestionfinanciere.banque.DemandeValidation;
import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.facture.ChampFacture;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.InformationsFacture;
import com.example.gestionfinanciere.facture.lecture.ResultatLecture;

class PlanDemoTest {

	private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 12, 9);

	private static Transaction transaction(String reference, int ilYaJours, String libelle, String tiers,
			String montant, Transaction.Sens sens) {
		return new Transaction(reference, AUJOURDHUI.minusDays(ilYaJours), libelle, tiers, new BigDecimal(montant), sens,
				Transaction.Source.BOUCHON);
	}

	// Avec le bouchon bancaire : une facture par prélèvement fournisseur ou virement client connu, plus
	// 7 factures hors banque ; toutes les opérations connues validées, sauf les 3 laissées au testeur.
	@Test
	void planDuBouchon() {
		List<Transaction> bouchon = new BouchonTransactions(
				Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC)).transactions(null);

		PlanDemo.Plan plan = PlanDemo.plan(AUJOURDHUI, bouchon);

		assertEquals(29, plan.factures().size());
		assertEquals(24, plan.factures().stream().filter(f -> f.statut() == Facture.Statut.TRAITEE).count());
		assertEquals(32, plan.validations().size());
		assertEquals(3, PlanDemo.laissees(bouchon).size());
		assertEquals(plan.factures().size(), plan.factures().stream().map(PlanDemo.FactureDemo::fichier).distinct()
				.count());
		assertTrue(plan.factures().stream().allMatch(f -> f.fichier().startsWith(PlanDemo.PREFIXE_FICHIER)));
	}

	// US-59 CA2, US-60 CA2 : le prélèvement EDF le plus récent reste à valider ; les plus anciens payent sur 401.
	@Test
	void paiementsEtOperationsLaissees() {
		Transaction ancien = transaction("bouchon-1", 33, "PRLV SEPA EDF", "EDF", "174.25", Transaction.Sens.SORTIE);
		Transaction recent = transaction("bouchon-2", 2, "PRLV SEPA EDF", "EDF", "186.40", Transaction.Sens.SORTIE);
		Transaction client = transaction("bouchon-3", 5, "VIR Durand Immobilier - Facture 0042",
				"Durand Immobilier", "640.00", Transaction.Sens.ENTREE);
		Transaction urssaf = transaction("bouchon-4", 19, "PRLV SEPA URSSAF", "URSSAF", "892.00",
				Transaction.Sens.SORTIE);
		Transaction inconnu = transaction("bouchon-5", 7, "VIR divers", "Inconnu", "10.00", Transaction.Sens.ENTREE);
		Transaction remboursementEdf = transaction("bouchon-6", 9, "VIR EDF", "EDF", "20.00", Transaction.Sens.ENTREE);

		PlanDemo.Plan plan = PlanDemo.plan(AUJOURDHUI,
				List.of(ancien, recent, client, urssaf, inconnu, remboursementEdf));

		assertEquals(List.of("bouchon-1", "bouchon-3", "bouchon-4"),
				plan.validations().stream().map(PlanDemo.ValidationDemo::reference).toList());
		assertEquals(new DemandeValidation("ACHAT", "401", BigDecimal.ZERO), plan.validations().get(0).demande());
		assertEquals(new DemandeValidation("VENTE", "411", BigDecimal.ZERO), plan.validations().get(1).demande());
		assertEquals("431", plan.validations().get(2).demande().numeroCompte());
		assertEquals(3 + PlanDemo.autres(AUJOURDHUI).size(), plan.factures().size());
		assertTrue(PlanDemo.facture(inconnu).isEmpty());
		assertTrue(PlanDemo.demande(inconnu).isEmpty());
		assertTrue(PlanDemo.facture(remboursementEdf).isEmpty());
		assertTrue(PlanDemo.demande(remboursementEdf).isEmpty());
	}

	// Facture d'achat : 5 jours avant le prélèvement, numéro EDF-aammjj ; de vente : numéro du libellé.
	@Test
	void facturesDesTransactions() {
		Transaction edf = transaction("bouchon-1", 2, "PRLV SEPA EDF", "EDF", "186.40", Transaction.Sens.SORTIE);
		PlanDemo.FactureDemo achat = PlanDemo.facture(edf).orElseThrow();
		assertEquals(Facture.Sens.ACHAT, achat.sens());
		assertEquals("demo-edf-261207.pdf", achat.fichier());
		assertEquals(LocalDate.of(2026, 12, 2), achat.date());
		assertEquals(new InformationsFacture("FOURNISSEUR", "EDF", "EDF-261207", LocalDate.of(2026, 12, 2),
				new BigDecimal("155.33"), new BigDecimal("31.07"), new BigDecimal("20"), new BigDecimal("186.40"), "606"),
				achat.informations());

		Transaction traiteur = transaction("bouchon-2", 4, "VIR Rousseau Industrie - Facture F-107",
				"Rousseau Industrie", "1480.00", Transaction.Sens.ENTREE);
		PlanDemo.FactureDemo vente = PlanDemo.facture(traiteur).orElseThrow();
		assertEquals(Facture.Sens.VENTE, vente.sens());
		assertEquals("F-107", vente.informations().numeroFacture());
		assertEquals("706", vente.informations().compteContrepartie());

		Transaction sansNumero = transaction("bouchon-3", 4, "VIR Cabinet Martin Conseil", "Cabinet Martin Conseil", "100.00",
				Transaction.Sens.ENTREE);
		assertEquals("V-261205", PlanDemo.facture(sansNumero).orElseThrow().informations().numeroFacture());
	}

	@Test
	void montantsEtFichiers() {
		InformationsFacture axa = PlanDemo.informations("FOURNISSEUR", "AXA", "AXA-1", AUJOURDHUI,
				new BigDecimal("118.30"), new PlanDemo.Profil("616", BigDecimal.ZERO, "AXA-"));
		assertEquals(new BigDecimal("118.30"), axa.montantHt());
		assertEquals(0, axa.montantTva().signum());
		InformationsFacture fournitures = PlanDemo.informations("FOURNISSEUR", "Papeterie Bertrand", "0142", AUJOURDHUI,
				new BigDecimal("2450.00"), new PlanDemo.Profil("606", new BigDecimal("20"), null));
		assertEquals(0, fournitures.montantHt().add(fournitures.montantTva()).compareTo(fournitures.montantTtc()));
		assertEquals("demo-f-2026-014.pdf", PlanDemo.fichier("F-2026-014"));
	}

	// Autres statuts : à vérifier, en cours, à compléter (avec motif), lecture échouée.
	@Test
	void autresFactures() {
		List<PlanDemo.FactureDemo> autres = PlanDemo.autres(AUJOURDHUI);
		assertEquals(Set.of(Facture.Statut.TRAITEE, Facture.Statut.RECUE, Facture.Statut.EN_COURS,
				Facture.Statut.A_COMPLETER), Set.copyOf(autres.stream().map(PlanDemo.FactureDemo::statut).toList()));
		PlanDemo.FactureDemo aCompleter = autres.stream().filter(f -> f.statut() == Facture.Statut.A_COMPLETER)
				.findFirst().orElseThrow();
		assertFalse(aCompleter.motif().isBlank());
		assertTrue(autres.stream().anyMatch(f -> f.informations() == null));
		assertTrue(autres.stream().anyMatch(f -> "Mairie de Lyon".equals(nom(f))));
		assertTrue(autres.stream().anyMatch(f -> "Papeterie Bertrand".equals(nom(f))));
	}

	@Test
	void lectures() {
		PlanDemo.FactureDemo illisible = PlanDemo.autres(AUJOURDHUI).stream().filter(f -> f.informations() == null)
				.findFirst().orElseThrow();
		assertFalse(PlanDemo.lecture(illisible).lisible());

		PlanDemo.FactureDemo aVerifier = PlanDemo.autres(AUJOURDHUI).stream().filter(f -> !f.aVerifier().isEmpty())
				.findFirst().orElseThrow();
		ResultatLecture lue = PlanDemo.lecture(aVerifier);
		assertTrue(lue.lisible());
		assertEquals(aVerifier.aVerifier(), lue.aVerifier());
		assertEquals(0.55, lue.confiances().get(ChampFacture.MONTANT_TVA));
		assertEquals(0.97, lue.confiances().get(ChampFacture.NOM_TIERS));
		assertEquals(aVerifier.informations().montantTtc(), lue.montantTtc());
	}

	// Le bouchon a glissé : factures redatées 5 jours avant leur opération, appariées dans l'ordre des dates
	// pour un même tiers et un même montant ; écart encore faible, facture sans opération ou incomplète : rien.
	@Test
	void recalages() {
		Transaction loyerOctobre = transaction("bouchon-1", 47, "VIR Loyer", "SCI Les Halles", "1450.00",
				Transaction.Sens.SORTIE);
		Transaction loyerNovembre = transaction("bouchon-2", 17, "VIR Loyer", "SCI Les Halles", "1450.00",
				Transaction.Sens.SORTIE);
		Transaction fournil = transaction("bouchon-3", 5, "VIR Durand Immobilier - Facture 0042",
				"Durand Immobilier", "640.00", Transaction.Sens.ENTREE);
		Transaction urssaf = transaction("bouchon-4", 19, "PRLV SEPA URSSAF", "URSSAF", "892.00",
				Transaction.Sens.SORTIE);
		List<PlanDemo.FactureExistante> factures = List.of(
				new PlanDemo.FactureExistante(1L, Facture.Sens.ACHAT, "SCI Les Halles", new BigDecimal("1450"),
						AUJOURDHUI.minusDays(70)),
				new PlanDemo.FactureExistante(2L, Facture.Sens.ACHAT, "SCI Les Halles", new BigDecimal("1450.00"),
						AUJOURDHUI.minusDays(20)),
				new PlanDemo.FactureExistante(3L, Facture.Sens.VENTE, "Durand Immobilier",
						new BigDecimal("640.00"), AUJOURDHUI.minusDays(30)),
				new PlanDemo.FactureExistante(4L, Facture.Sens.ACHAT, "Papeterie Bertrand", new BigDecimal("2450.00"),
						AUJOURDHUI.minusDays(60)),
				new PlanDemo.FactureExistante(5L, Facture.Sens.ACHAT, null, null, null));

		java.util.Map<Long, LocalDate> dates = PlanDemo.recalages(factures,
				List.of(loyerNovembre, fournil, urssaf, loyerOctobre));

		assertEquals(java.util.Map.of(1L, AUJOURDHUI.minusDays(52), 3L, AUJOURDHUI.minusDays(10)), dates);
	}

	private static String nom(PlanDemo.FactureDemo facture) {
		return facture.informations() == null ? null : facture.informations().nomTiers();
	}

}
