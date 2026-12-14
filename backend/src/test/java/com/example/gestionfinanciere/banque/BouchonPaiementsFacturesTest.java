package com.example.gestionfinanciere.banque;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.gestionfinanciere.compte.HorlogeReglable;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureRepository;

class BouchonPaiementsFacturesTest {

	// 18/11/2026 à 23h30 UTC : déjà le 19/11 à Paris.
	private static final Instant MAINTENANT = Instant.parse("2026-11-18T23:30:00Z");
	private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 11, 19);

	private final FactureRepository factures = mock(FactureRepository.class);
	private final Dossier dossier = mock(Dossier.class);
	private final BouchonPaiementsFactures bouchon = new BouchonPaiementsFactures(factures,
			new HorlogeReglable(MAINTENANT));

	private static Facture facture(long id, Facture.Sens sens, String fichier, String tiers, String numero,
			String ttc, LocalDate date) {
		Facture facture = new Facture(null, sens, fichier, "application/pdf", Instant.EPOCH, null);
		ReflectionTestUtils.setField(facture, "id", id);
		ReflectionTestUtils.setField(facture, "nomTiers", tiers);
		ReflectionTestUtils.setField(facture, "numeroFacture", numero);
		ReflectionTestUtils.setField(facture, "montantTtc", ttc == null ? null : new BigDecimal(ttc));
		ReflectionTestUtils.setField(facture, "dateEmission", date);
		return facture;
	}

	// Achat : prélèvement du montant TTC exact, 3 jours après la facture, même tiers ; vente : virement reçu.
	@Test
	void unPaiementParFacture() {
		when(dossier.getId()).thenReturn(42L);
		when(factures.findByDossierId(42L)).thenReturn(List.of(
				facture(1, Facture.Sens.ACHAT, "edf.pdf", "EDF", "F-12", "186.40", AUJOURDHUI.minusDays(20)),
				facture(2, Facture.Sens.VENTE, "hotel.pdf", " Hotel du Parc ", "0042", "520.50",
						AUJOURDHUI.minusDays(10))));

		assertEquals(List.of(
				new Transaction("bouchon-facture-1", AUJOURDHUI.minusDays(17), "PRLV SEPA EDF - Facture F-12", "EDF",
						new BigDecimal("186.40"), Transaction.Sens.SORTIE, Transaction.Source.BOUCHON),
				new Transaction("bouchon-facture-2", AUJOURDHUI.minusDays(7), "VIR Hotel du Parc - Facture 0042",
						"Hotel du Parc", new BigDecimal("520.50"), Transaction.Sens.ENTREE,
						Transaction.Source.BOUCHON)),
				bouchon.transactions(dossier));
	}

	// Facture d'hier ou datée dans le futur : payée aujourd'hui, jamais plus tard.
	@Test
	void jamaisDansLeFutur() {
		Facture hier = facture(3, Facture.Sens.ACHAT, "a.pdf", "Metro", null, "10.00", AUJOURDHUI.minusDays(1));
		Facture future = facture(4, Facture.Sens.ACHAT, "b.pdf", "Metro", null, "10.00", AUJOURDHUI.plusDays(30));

		assertEquals(AUJOURDHUI, BouchonPaiementsFactures.paiement(hier, AUJOURDHUI).orElseThrow().date());
		assertEquals(AUJOURDHUI, BouchonPaiementsFactures.paiement(future, AUJOURDHUI).orElseThrow().date());
	}

	// Pas de paiement sans montant TTC, sans date, montant nul, ou pour une facture du jeu de démonstration.
	@Test
	void sansPaiement() {
		LocalDate date = AUJOURDHUI.minusDays(5);
		for (Facture f : List.of(facture(5, Facture.Sens.ACHAT, "a.pdf", "EDF", null, null, date),
				facture(6, Facture.Sens.ACHAT, "a.pdf", "EDF", null, "12.00", null),
				facture(7, Facture.Sens.ACHAT, "a.pdf", "EDF", null, "0.00", date),
				facture(8, Facture.Sens.ACHAT, "demo-edf.pdf", "EDF", null, "12.00", date))) {
			assertTrue(BouchonPaiementsFactures.paiement(f, AUJOURDHUI).isEmpty());
		}
	}

	// Tiers ou numéro inconnus : libellé raccourci.
	@Test
	void libelles() {
		assertEquals("PRLV SEPA", BouchonPaiementsFactures.libelle(true, "", null));
		assertEquals("VIR - Facture 7", BouchonPaiementsFactures.libelle(false, "", " 7 "));
		assertEquals("VIR Traiteur Rousseau", BouchonPaiementsFactures.libelle(false, "Traiteur Rousseau", " "));
		Facture sansTiers = facture(9, Facture.Sens.VENTE, "a.pdf", null, null, "12.00", AUJOURDHUI);
		assertEquals("", BouchonPaiementsFactures.paiement(sansTiers, AUJOURDHUI).orElseThrow().tiers());
	}

}
