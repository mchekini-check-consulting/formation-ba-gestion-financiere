package com.example.gestionfinanciere.rapprochement;

import static com.example.gestionfinanciere.rapprochement.CalculRapprochementTest.JOUR;
import static com.example.gestionfinanciere.rapprochement.CalculRapprochementTest.facture;
import static com.example.gestionfinanciere.rapprochement.CalculRapprochementTest.operation;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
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
// US-26 Lettrer une facture et son paiement : lettrage à la validation (RG1, RG2), annulation (RG3).
class RapprochementServiceTest {

	private static final Instant MAINTENANT = Instant.parse("2026-11-30T09:00:00Z");

	private final DossierRepository dossiers = mock(DossierRepository.class);
	private final TransactionService transactions = mock(TransactionService.class);
	private final FactureRepository factures = mock(FactureRepository.class);
	private final RapprochementRepository rapprochements = mock(RapprochementRepository.class);
	private final LettrageRepository lettrages = mock(LettrageRepository.class);
	private final RapprochementService service = new RapprochementService(dossiers, transactions, factures,
			rapprochements, lettrages, Clock.fixed(MAINTENANT, ZoneOffset.UTC));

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
	private final List<Lettrage> lettragesEnBase = new ArrayList<>();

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
		doAnswer(appel -> enBase.remove(appel.<Rapprochement>getArgument(0))).when(rapprochements)
				.delete(any(Rapprochement.class));
		when(lettrages.save(any(Lettrage.class))).thenAnswer(appel -> {
			Lettrage l = appel.getArgument(0);
			if (!lettragesEnBase.contains(l)) {
				lettragesEnBase.add(l);
			}
			return l;
		});
		when(lettrages.findByDossierIdAndFactureIdAndAnnuleLeIsNull(any(), any())).thenAnswer(appel -> lettragesEnBase
				.stream().filter(l -> !l.estAnnule() && l.getFacture().getId().equals(appel.getArgument(1)))
				.findFirst());
		when(lettrages.findByDossierIdAndAnnuleLeIsNull(any())).thenAnswer(
				appel -> lettragesEnBase.stream().filter(l -> !l.estAnnule()).toList());
		when(lettrages.findByDossierIdAndFactureIdOrderByLettreLeAscIdAsc(any(), any())).thenAnswer(appel ->
				lettragesEnBase.stream().filter(l -> l.getFacture().getId().equals(appel.getArgument(1))).toList());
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

	// US-26 CA1 : l'opération EDF validée avec sa facture du même montant -> facture « Payée ».
	@Test
	void lettrageDUneFacturePayee() {
		service.valider(lucie, 42L, "bouchon-22");

		Lettrage lettrage = lettragesEnBase.get(0);
		assertEquals(factureEdf, lettrage.getFacture());
		assertEquals(new BigDecimal("186.40"), lettrage.getMontantPaye());
		assertEquals(lucie, lettrage.getLettrePar());
		assertEquals(MAINTENANT, lettrage.getLettreLe());

		VueLettrage vue = service.deLaFacture(lucie, 42L, 1L).orElseThrow().lettrage();
		assertEquals(VueLettrage.EtatPaiement.PAYEE, vue.etat());
		assertEquals(0, BigDecimal.ZERO.compareTo(vue.resteDu()));
		assertEquals(0, BigDecimal.ZERO.compareTo(vue.tropVerse()));
		assertEquals("Lucie Bernard", vue.lettrePar());
		assertNull(vue.annuleLe());
	}

	// US-26 : colonne « Lettrage » des listes : seules les factures lettrées, avec leur état ; une facture
	// dont le lettrage est annulé n'y est plus ; dossier inaccessible -> vide.
	@Test
	void lettragesDuDossier() {
		assertEquals(List.of(), service.lettragesDuDossier(lucie, 42L).orElseThrow());

		service.valider(lucie, 42L, "bouchon-22");
		service.valider(lucie, 42L, "bouchon-40");
		List<EtatLettrageFacture> etats = service.lettragesDuDossier(lucie, 42L).orElseThrow();
		assertEquals(2, etats.size());
		assertEquals(new EtatLettrageFacture(1L, VueLettrage.EtatPaiement.PAYEE, new BigDecimal("0.00")), etats.get(0));
		assertEquals(new EtatLettrageFacture(2L, VueLettrage.EtatPaiement.PARTIELLEMENT_PAYEE, new BigDecimal("20.00")),
				etats.get(1));

		service.annulerLettrage(lucie, 42L, 1L);
		assertEquals(List.of(2L),
				service.lettragesDuDossier(lucie, 42L).orElseThrow().stream().map(EtatLettrageFacture::factureId).toList());
		assertTrue(service.lettragesDuDossier(lucie, 99L).isEmpty());
	}

	// US-26 CA2 : un virement de 1 480 € pour F-107 de 1 500 € -> « Partiellement payée, reste 20 € ».
	@Test
	void lettragePartiel() {
		service.validerRapprochees(lucie, 42L);
		assertTrue(lettragesEnBase.stream().noneMatch(l -> l.getFacture().equals(f107)));

		service.valider(lucie, 42L, "bouchon-40");
		VueLettrage vue = service.deLaFacture(lucie, 42L, 2L).orElseThrow().lettrage();
		assertEquals(VueLettrage.EtatPaiement.PARTIELLEMENT_PAYEE, vue.etat());
		assertEquals(new BigDecimal("20.00"), vue.resteDu());
		assertEquals(new BigDecimal("1480.00"), vue.montantPaye());
		assertEquals("bouchon-40", vue.reference());
	}

	// Paiement plus grand que la facture : « Payée », avec le trop-versé.
	@Test
	void tropVerse() {
		Facture petite = facture(4, Facture.Sens.ACHAT, "EDF", "180.00", JOUR);
		Lettrage lettrage = new Lettrage(new Rapprochement(42L, edf, petite, lucie, MAINTENANT));

		VueLettrage vue = VueLettrage.de(lettrage);
		assertEquals(VueLettrage.EtatPaiement.PAYEE, vue.etat());
		assertEquals(0, BigDecimal.ZERO.compareTo(vue.resteDu()));
		assertEquals(new BigDecimal("6.40"), vue.tropVerse());

		Facture sansMontant = facture(5, Facture.Sens.ACHAT, "EDF", null, JOUR);
		VueLettrage inconnu = VueLettrage.de(new Lettrage(new Rapprochement(42L, edf, sansMontant, lucie, MAINTENANT)));
		assertEquals(VueLettrage.EtatPaiement.PAYEE, inconnu.etat());
		assertNull(inconnu.resteDu());
		assertNull(inconnu.tropVerse());
	}

	// US-26 RG3 : annuler le lettrage annule le rapprochement ; l'annulation reste dans l'historique.
	@Test
	void annulerLeLettrage() {
		service.valider(lucie, 42L, "bouchon-22");

		ResultatAnnulationLettrage resultat = service.annulerLettrage(lucie, 42L, 1L);

		assertEquals(ResultatAnnulationLettrage.Issue.ANNULE, resultat.issue());
		assertTrue(enBase.isEmpty());
		ReconciliationFacture bloc = resultat.reconciliation();
		assertNull(bloc.lettrage());
		assertNull(bloc.validation());
		// L'opération redevient une proposition de Pointéo.
		assertEquals(Statut.RAPPROCHEE, bloc.statut());
		assertEquals("bouchon-22", bloc.operation().reference());
		assertEquals(1, bloc.historique().size());
		VueLettrage annule = bloc.historique().get(0);
		assertEquals("Lucie Bernard", annule.annulePar());
		assertEquals(MAINTENANT, annule.annuleLe());
		assertNull(lettragesEnBase.get(0).getRapprochementId());

		// Plus rien à annuler ; revalider lettre à nouveau, l'historique reste.
		assertEquals(ResultatAnnulationLettrage.Issue.SANS_LETTRAGE,
				service.annulerLettrage(lucie, 42L, 1L).issue());
		service.valider(lucie, 42L, "bouchon-22");
		ReconciliationFacture relettree = service.deLaFacture(lucie, 42L, 1L).orElseThrow();
		assertEquals(VueLettrage.EtatPaiement.PAYEE, relettree.lettrage().etat());
		assertEquals(1, relettree.historique().size());
	}

	@Test
	void annulationRefusee() {
		ResultatAnnulationLettrage sansLettrage = service.annulerLettrage(lucie, 42L, 3L);
		assertEquals(ResultatAnnulationLettrage.Issue.SANS_LETTRAGE, sansLettrage.issue());
		assertEquals(RapprochementService.MESSAGE_SANS_LETTRAGE, sansLettrage.message());
		assertEquals(ResultatAnnulationLettrage.Issue.INTROUVABLE, service.annulerLettrage(lucie, 42L, 99L).issue());
		assertEquals(ResultatAnnulationLettrage.Issue.INTROUVABLE, service.annulerLettrage(lucie, 99L, 1L).issue());
	}

}
