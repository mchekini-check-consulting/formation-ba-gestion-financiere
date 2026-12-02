package com.example.gestionfinanciere.rapprochement;

import static com.example.gestionfinanciere.rapprochement.CalculRapprochementTest.JOUR;
import static com.example.gestionfinanciere.rapprochement.CalculRapprochementTest.facture;
import static com.example.gestionfinanciere.rapprochement.CalculRapprochementTest.operation;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.banque.TransactionService;
import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureRepository;
import com.example.gestionfinanciere.rapprochement.CalculRapprochement.Motif;
import com.example.gestionfinanciere.rapprochement.CalculRapprochement.Statut;

// US-25 Rapprocher les opérations avec les factures : propositions, validation (RG3), fiche facture.
class RapprochementServiceTest {

	private static final Instant MAINTENANT = Instant.parse("2026-11-30T09:00:00Z");

	private final DossierRepository dossiers = mock(DossierRepository.class);
	private final TransactionService transactions = mock(TransactionService.class);
	private final FactureRepository factures = mock(FactureRepository.class);
	private final RapprochementRepository rapprochements = mock(RapprochementRepository.class);
	private final RapprochementService service = new RapprochementService(dossiers, transactions, factures,
			rapprochements, Clock.fixed(MAINTENANT, ZoneOffset.UTC));

	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, MAINTENANT, MAINTENANT);
	private final Compte lucie = Compte.administrateurDe(cabinet, "lucie@cabinet-test.fr", "x", "Lucie Bernard");
	private final Dossier dossier = new Dossier(cabinet, "Boulangerie Martin", "812345679", lucie, MAINTENANT);

	private final Transaction edf = operation("bouchon-22", "PRLV SEPA EDF - Facture electricite octobre", "EDF",
			"186.40", Transaction.Sens.SORTIE);
	private final Transaction virement = operation("bouchon-40", "VIR Traiteur Rousseau - Facture F-107",
			"Traiteur Rousseau", "1480.00", Transaction.Sens.ENTREE);
	private final Transaction paiement = operation("bouchon-41", "CB Materiel cuisine", "Cuisine Pro", "349.00",
			Transaction.Sens.SORTIE);
	private final Facture factureEdf = facture(1, Facture.Sens.ACHAT, "EDF", "186.40", JOUR);
	private final Facture f107 = facture(2, Facture.Sens.VENTE, "Traiteur Rousseau", "1500.00", JOUR);
	private final Facture sansOperation = facture(3, Facture.Sens.ACHAT, "Metro", "50.00", JOUR);

	private final List<Rapprochement> enBase = new ArrayList<>();

	@BeforeEach
	void base() {
		ReflectionTestUtils.setField(cabinet, "id", 7L);
		ReflectionTestUtils.setField(lucie, "id", 3L);
		ReflectionTestUtils.setField(dossier, "id", 42L);
		when(dossiers.findByIdAndCabinetId(42L, 7L)).thenReturn(Optional.of(dossier));
		when(transactions.transactions(dossier)).thenReturn(List.of(edf, virement, paiement));
		when(factures.findByDossierId(42L)).thenReturn(List.of(factureEdf, f107, sansOperation));
		when(factures.findByIdAndDossierId(1L, 42L)).thenReturn(Optional.of(factureEdf));
		when(factures.findByIdAndDossierId(2L, 42L)).thenReturn(Optional.of(f107));
		when(factures.findByIdAndDossierId(3L, 42L)).thenReturn(Optional.of(sansOperation));
		when(rapprochements.findByDossierId(42L)).thenAnswer(appel -> List.copyOf(enBase));
		when(rapprochements.findByDossierIdAndFactureId(any(), any())).thenAnswer(appel -> enBase.stream()
				.filter(r -> r.getFacture().getId().equals(appel.getArgument(1))).findFirst());
		when(rapprochements.save(any(Rapprochement.class))).thenAnswer(appel -> {
			Rapprochement r = appel.getArgument(0);
			enBase.add(r);
			return r;
		});
	}

	@Test
	void propositionsDuDossier() {
		List<VueRapprochement> lignes = service.lister(lucie, 42L).orElseThrow();

		assertEquals(List.of("bouchon-22", "bouchon-40", "bouchon-41"),
				lignes.stream().map(VueRapprochement::reference).toList());
		assertEquals(Statut.RAPPROCHEE, lignes.get(0).statut());
		assertEquals(1L, lignes.get(0).facture().id());
		assertNull(lignes.get(0).validation());
		assertEquals(Statut.A_VERIFIER, lignes.get(1).statut());
		assertEquals(Motif.ECART_MONTANT, lignes.get(1).motif());
		assertEquals(new BigDecimal("20.00"), lignes.get(1).ecart());
		assertEquals(Statut.JUSTIFICATIF_MANQUANT, lignes.get(2).statut());
		assertNull(lignes.get(2).facture());
	}

	// US-20 : dossier d'un autre cabinet ou non attribué -> introuvable.
	@Test
	void dossierInaccessible() {
		assertTrue(service.lister(lucie, 99L).isEmpty());
		assertTrue(service.validerRapprochees(lucie, 99L).isEmpty());
		assertTrue(service.deLaFacture(lucie, 99L, 1L).isEmpty());
		assertEquals(ResultatRapprochement.Issue.INTROUVABLE, service.valider(lucie, 99L, "bouchon-22").issue());
	}

	// RG3 : la comptable valide une proposition « À vérifier » après contrôle : elle devient « Rapprochée ».
	@Test
	void validerUneOperation() {
		ResultatRapprochement resultat = service.valider(lucie, 42L, "bouchon-40");

		assertEquals(ResultatRapprochement.Issue.VALIDE, resultat.issue());
		assertEquals(Statut.RAPPROCHEE, resultat.rapprochement().statut());
		assertEquals("Lucie Bernard", resultat.rapprochement().validation().validePar());
		assertEquals(MAINTENANT, resultat.rapprochement().validation().valideLe());
		Rapprochement enregistre = enBase.get(0);
		assertEquals(f107, enregistre.getFacture());
		assertEquals("bouchon-40", enregistre.getReference());
		assertEquals(new BigDecimal("1480.00"), enregistre.getMontant());
		assertEquals(42L, enregistre.getDossierId());

		// Une fois validé : refus d'une deuxième validation.
		assertEquals(ResultatRapprochement.Issue.DEJA_VALIDE, service.valider(lucie, 42L, "bouchon-40").issue());
	}

	@Test
	void validationRefusee() {
		assertEquals(ResultatRapprochement.Issue.INTROUVABLE, service.valider(lucie, 42L, "inconnue").issue());
		ResultatRapprochement sansFacture = service.valider(lucie, 42L, "bouchon-41");
		assertEquals(ResultatRapprochement.Issue.SANS_FACTURE, sansFacture.issue());
		assertEquals(RapprochementService.MESSAGE_SANS_FACTURE, sansFacture.message());
		verify(rapprochements, never()).save(any());
	}

	// RG3 : « Valider les rapprochées » ne valide que les lignes « Rapprochée ».
	@Test
	void validerLesRapprochees() {
		ValidationGroupee resultat = service.validerRapprochees(lucie, 42L).orElseThrow();

		assertEquals(1, resultat.nombre());
		verify(rapprochements, times(1)).save(any());
		assertEquals(factureEdf, enBase.get(0).getFacture());
		assertEquals("Lucie Bernard", resultat.rapprochements().get(0).validation().validePar());
		assertEquals(Statut.A_VERIFIER, resultat.rapprochements().get(1).statut());
		assertNull(resultat.rapprochements().get(1).validation());

		// Plus rien à valider ensuite.
		assertEquals(0, service.validerRapprochees(lucie, 42L).orElseThrow().nombre());
	}

	// Fiche facture : opération proposée, puis validée ; aucune pour une facture sans opération.
	@Test
	void reconciliationDeLaFacture() {
		ReconciliationFacture proposee = service.deLaFacture(lucie, 42L, 2L).orElseThrow();
		assertEquals("bouchon-40", proposee.operation().reference());
		assertEquals(Statut.A_VERIFIER, proposee.statut());
		assertEquals(Motif.ECART_MONTANT, proposee.motif());
		assertNull(proposee.validation());

		service.valider(lucie, 42L, "bouchon-40");
		ReconciliationFacture validee = service.deLaFacture(lucie, 42L, 2L).orElseThrow();
		assertEquals(Statut.RAPPROCHEE, validee.statut());
		assertEquals(new BigDecimal("1480.00"), validee.operation().montant());
		assertEquals(new BigDecimal("20.00"), validee.ecart());
		assertEquals("Lucie Bernard", validee.validation().validePar());

		assertEquals(ReconciliationFacture.AUCUNE, service.deLaFacture(lucie, 42L, 3L).orElseThrow());
		assertTrue(service.deLaFacture(lucie, 42L, 99L).isEmpty());
	}

}
