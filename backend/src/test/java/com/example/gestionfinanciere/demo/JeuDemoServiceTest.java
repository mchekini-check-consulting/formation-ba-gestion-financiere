package com.example.gestionfinanciere.demo;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;

import com.example.gestionfinanciere.banque.BouchonPaiementsFactures;
import com.example.gestionfinanciere.banque.DemandeValidation;
import com.example.gestionfinanciere.banque.ResultatValidation;
import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.banque.TransactionService;
import com.example.gestionfinanciere.banque.ValidationOperationService;
import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.CompteRepository;
import com.example.gestionfinanciere.compte.RoleCabinet;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.ecriture.JournalEcritures;
import com.example.gestionfinanciere.ecriture.RapprochementBancaireService;
import com.example.gestionfinanciere.ecriture.ResultatRapprochementBancaire;
import com.example.gestionfinanciere.ecriture.VueRapprochementBancaire;
import com.example.gestionfinanciere.facture.CorrectionFactureService;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureRepository;
import com.example.gestionfinanciere.facture.FactureService;
import com.example.gestionfinanciere.facture.InformationsFacture;
import com.example.gestionfinanciere.facture.LectureFactureService;
import com.example.gestionfinanciere.facture.ResultatCorrection;
import com.example.gestionfinanciere.facture.ResultatStatut;

class JeuDemoServiceTest {

	private static final String NOM = "Demo Pointeo";
	private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 12, 9);

	private final DossierRepository dossiers = mock(DossierRepository.class);
	private final FactureRepository factures = mock(FactureRepository.class);
	private final LectureFactureService lectures = mock(LectureFactureService.class);
	private final CorrectionFactureService corrections = mock(CorrectionFactureService.class);
	private final FactureService statuts = mock(FactureService.class);
	private final TransactionService transactions = mock(TransactionService.class);
	private final ValidationOperationService validations = mock(ValidationOperationService.class);
	private final RapprochementBancaireService rapprochements = mock(RapprochementBancaireService.class);
	private final CompteRepository comptes = mock(CompteRepository.class);
	private final Cabinet cabinet = mock(Cabinet.class);
	private final Compte lucie = mock(Compte.class);
	private final Dossier dossier = mock(Dossier.class);

	private JeuDemoService service(String nom) {
		return new JeuDemoService(nom, dossiers, comptes, factures, lectures, corrections, statuts, transactions, validations,
				rapprochements, Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC));
	}

	private static VueRapprochementBancaire vue(String mois, List<VueRapprochementBancaire.Ligne> lignes) {
		List<JournalEcritures.Periode> disponibles = List.of(new JournalEcritures.Periode("2026-12", "Décembre 2026"),
				new JournalEcritures.Periode("2026-10", "Octobre 2026"),
				new JournalEcritures.Periode("2026-11", "Novembre 2026"));
		return new VueRapprochementBancaire(mois, disponibles, null, new BigDecimal("1234.50"), null, lignes, 0, 0, null,
				null, false);
	}

	private static VueRapprochementBancaire.Ligne ligne(long id, String debit) {
		return new VueRapprochementBancaire.Ligne(id, AUJOURDHUI, "REMISE CHEQUES", new BigDecimal(debit),
				BigDecimal.ZERO, true);
	}

	@BeforeEach
	void dossierFleursJulie() {
		when(dossier.getId()).thenReturn(42L);
		when(dossier.getCreePar()).thenReturn(lucie);
		when(dossier.getCabinet()).thenReturn(cabinet);
		when(cabinet.getId()).thenReturn(3L);
		when(lucie.getCabinet()).thenReturn(cabinet);
		when(lucie.getRoleCabinet()).thenReturn(RoleCabinet.ADMINISTRATEUR);
		when(dossiers.findByIdAndCabinetId(42L, 3L)).thenReturn(Optional.of(dossier));
		when(dossiers.findByRaisonSocialeIgnoreCase(NOM)).thenReturn(List.of(dossier));
		Facture enregistree = mock(Facture.class);
		when(enregistree.getId()).thenReturn(7L);
		when(factures.save(any(Facture.class))).thenReturn(enregistree);
		when(corrections.valider(eq(lucie), eq(42L), eq(7L), any(InformationsFacture.class)))
				.thenReturn(new ResultatCorrection(ResultatCorrection.Issue.VALIDEE, null, null));
		when(statuts.changerStatut(eq(lucie), eq(42L), eq(7L), any(), any()))
				.thenReturn(new ResultatStatut(ResultatStatut.Issue.CHANGE, null));
		when(validations.valider(eq(lucie), eq(42L), anyString(), any(DemandeValidation.class)))
				.thenReturn(new ResultatValidation(ResultatValidation.Issue.VALIDEE, null, null));
	}

	// Rien de configuré (preprod, prod, tests) : rien n'est fait.
	@Test
	void sansDossierConfigure() {
		assertEquals(0, service("  ").remplir());
		assertEquals(0, service(null).remplir());
		verifyNoInteractions(dossiers, factures, validations);
	}

	// Une seule fois : un dossier qui a déjà des fichiers « demo-… » n'est pas rempli à nouveau.
	@Test
	void dejaRempli() {
		when(factures.existsByDossierIdAndNomFichierStartingWith(42L, PlanDemo.PREFIXE_FICHIER)).thenReturn(true);

		assertEquals(0, service(" " + NOM + " ").remplir());

		verify(factures, never()).save(any());
		verifyNoInteractions(validations, rapprochements);
	}

	// Factures importées, lues puis menées à leur statut ; paiements validés ; mois anciens rapprochés et une
	// entrée d'argent du dernier mois laissée non pointée.
	@Test
	void remplit() {
		Transaction ancien = new Transaction("bouchon-1", AUJOURDHUI.minusDays(33), "PRLV SEPA EDF", "EDF",
				new BigDecimal("174.25"), Transaction.Sens.SORTIE, Transaction.Source.BOUCHON);
		Transaction recent = new Transaction("bouchon-2", AUJOURDHUI.minusDays(2), "PRLV SEPA EDF", "EDF",
				new BigDecimal("186.40"), Transaction.Sens.SORTIE, Transaction.Source.BOUCHON);
		when(transactions.transactions(dossier)).thenReturn(List.of(ancien, recent));
		VueRapprochementBancaire novembre = vue("2026-11", List.of());
		when(rapprochements.consulter(lucie, 42L, null)).thenReturn(Optional.of(novembre));
		when(rapprochements.consulter(lucie, 42L, "2026-10")).thenReturn(Optional.of(vue("2026-10", List.of())));
		when(rapprochements.consulter(lucie, 42L, "2026-12"))
				.thenReturn(Optional.of(vue("2026-12", List.of(ligne(5, "0"), ligne(6, "385.00")))));
		when(rapprochements.marquer(lucie, 42L, "2026-10", "1234.50"))
				.thenReturn(new ResultatRapprochementBancaire(ResultatRapprochementBancaire.Statut.OK, novembre, null));

		assertEquals(1, service(NOM).remplir());

		int hors = PlanDemo.autres(AUJOURDHUI).size();
		verify(factures, times(2 + hors)).save(any(Facture.class));
		verify(lectures, times(2 + hors)).enregistrer(eq(7L), any(), any());
		verify(corrections, times(4)).valider(eq(lucie), eq(42L), eq(7L), any());
		verify(statuts).changerStatut(lucie, 42L, 7L, Facture.Statut.EN_COURS, null);
		verify(statuts).changerStatut(eq(lucie), eq(42L), eq(7L), eq(Facture.Statut.A_COMPLETER), anyString());
		verify(validations).valider(lucie, 42L, "bouchon-1", new DemandeValidation("ACHAT", "401", BigDecimal.ZERO));
		verify(validations, never()).valider(any(), anyLong(), eq("bouchon-2"), any());
		verify(rapprochements).marquer(lucie, 42L, "2026-10", "1234.50");
		verify(rapprochements, never()).marquer(eq(lucie), eq(42L), eq("2026-11"), anyString());
		verify(rapprochements).pointer(lucie, 42L, "2026-12", 6L, false);
	}

	// Étapes refusées (dossier sans écriture, mois déjà rapproché) : simplement passées.
	@Test
	void etapesRefusees() {
		when(transactions.transactions(dossier)).thenReturn(List.of());
		when(rapprochements.consulter(lucie, 42L, null)).thenReturn(Optional.empty());
		when(corrections.valider(any(), anyLong(), anyLong(), any()))
				.thenReturn(new ResultatCorrection(ResultatCorrection.Issue.INVALIDE, "refus", null));

		assertEquals(1, service(NOM).remplir());
		verify(rapprochements, never()).marquer(any(), anyLong(), anyString(), anyString());

		when(rapprochements.consulter(lucie, 42L, null)).thenReturn(Optional.of(vue("2026-11", List.of())));
		when(rapprochements.consulter(lucie, 42L, "2026-10")).thenReturn(Optional.empty());
		when(rapprochements.consulter(lucie, 42L, "2026-12")).thenReturn(Optional.empty());
		assertEquals(0, service(NOM).rapprocher(42L, lucie));
		verify(rapprochements, never()).pointer(any(), anyLong(), anyString(), anyLong(), eq(false));
	}

	// Les paiements simulés de vos factures ne reçoivent jamais de facture de démonstration.
	@Test
	void operationsFixesSeulement() {
		Transaction fixe = prelevement("bouchon-1", 2, "EDF", "186.40");
		Transaction simule = prelevement(BouchonPaiementsFactures.PREFIXE_REFERENCE + 9, 1, "EDF", "50.00");
		when(transactions.transactions(dossier)).thenReturn(List.of(fixe, simule));

		assertEquals(List.of(fixe), service(NOM).operationsFixes(dossier));
	}

	// Même préfixe de fichier des deux côtés : les factures du jeu n'ont pas de paiement simulé en double.
	@Test
	void memePrefixeQueLeBouchon() {
		assertEquals(PlanDemo.PREFIXE_FICHIER, BouchonPaiementsFactures.PREFIXE_DEMO);
	}

	private Facture factureEnBase(long id, String fichier, String tiers, String ttc, int ilYaJours,
			Facture.Statut statut) {
		Facture f = mock(Facture.class);
		when(f.getId()).thenReturn(id);
		when(f.getNomFichier()).thenReturn(fichier);
		when(f.getSens()).thenReturn(Facture.Sens.ACHAT);
		when(f.getNomTiers()).thenReturn(tiers);
		when(f.getMontantTtc()).thenReturn(new BigDecimal(ttc));
		when(f.getDateEmission()).thenReturn(AUJOURDHUI.minusDays(ilYaJours));
		when(f.getStatut()).thenReturn(statut);
		return f;
	}

	private static Transaction prelevement(String reference, int ilYaJours, String tiers, String montant) {
		return new Transaction(reference, AUJOURDHUI.minusDays(ilYaJours), "PRLV " + tiers, tiers,
				new BigDecimal(montant), Transaction.Sens.SORTIE, Transaction.Source.BOUCHON);
	}

	// Dossier déjà rempli : les factures du jeu trop loin de leur opération sont redatées, puis leur écriture
	// recalculée si elles sont traitées ; les autres factures du dossier ne sont pas touchées.
	@Test
	void recaleLesFacturesDuJeu() {
		when(factures.existsByDossierIdAndNomFichierStartingWith(42L, PlanDemo.PREFIXE_FICHIER)).thenReturn(true);
		Facture edf = factureEnBase(1, "demo-edf-1.pdf", "EDF", "186.40", 40, Facture.Statut.TRAITEE);
		Facture carburant = factureEnBase(2, "demo-sse-1.pdf", "Station Services Express", "412.18", 40, Facture.Statut.RECUE);
		Facture scan = factureEnBase(3, "facture-scan.png", "EDF", "174.25", 90, Facture.Statut.RECUE);
		when(factures.findByDossierId(42L)).thenReturn(List.of(edf, carburant, scan));
		when(transactions.transactions(dossier)).thenReturn(List.of(prelevement("bouchon-1", 2, "EDF", "186.40"),
				prelevement("bouchon-2", 10, "Station Services Express", "412.18"), prelevement("bouchon-3", 33, "EDF", "174.25")));
		when(corrections.enregistrer(eq(lucie), eq(42L), anyLong(), any()))
				.thenReturn(new ResultatCorrection(ResultatCorrection.Issue.ENREGISTREE, null, null));
		when(corrections.regenerer(lucie, 42L, 1L))
				.thenReturn(new ResultatCorrection(ResultatCorrection.Issue.REGENEREE, null, null));

		assertEquals(0, service(NOM).remplir());

		ArgumentCaptor<InformationsFacture> redatee = ArgumentCaptor.forClass(InformationsFacture.class);
		verify(corrections).enregistrer(eq(lucie), eq(42L), eq(1L), redatee.capture());
		assertEquals(AUJOURDHUI.minusDays(7), redatee.getValue().dateEmission());
		verify(corrections).enregistrer(eq(lucie), eq(42L), eq(2L), any());
		verify(corrections, never()).enregistrer(eq(lucie), eq(42L), eq(3L), any());
		verify(corrections).regenerer(lucie, 42L, 1L);
		verify(corrections, never()).regenerer(lucie, 42L, 2L);
		verify(factures, never()).save(any());
	}

	// Créateur sans accès au dossier : un collaborateur du cabinet qui y a accès ; personne : rien n'est ajouté.
	@Test
	void auteur() {
		Compte createur = mock(Compte.class);
		when(createur.getCabinet()).thenReturn(cabinet);
		when(createur.getRoleCabinet()).thenReturn(RoleCabinet.COMPTABLE);
		Compte dirigeant = mock(Compte.class);
		when(dossier.getCreePar()).thenReturn(createur);
		when(comptes.findByCabinetIdOrderByNomAfficheAsc(3L)).thenReturn(List.of(dirigeant, createur, lucie));

		assertEquals(Optional.of(lucie), service(NOM).auteur(dossier));

		when(comptes.findByCabinetIdOrderByNomAfficheAsc(3L)).thenReturn(List.of(createur));
		assertEquals(0, service(NOM).remplir());
		verify(factures, never()).save(any());
	}

	// Une erreur au démarrage ne bloque jamais l'application.
	@Test
	void erreurAuDemarrage() {
		when(dossiers.findByRaisonSocialeIgnoreCase(NOM)).thenThrow(new IllegalStateException("base indisponible"));
		assertDoesNotThrow(() -> service(NOM).auDemarrage());

		org.mockito.Mockito.doReturn(List.of()).when(dossiers).findByRaisonSocialeIgnoreCase(NOM);
		assertDoesNotThrow(() -> service(NOM).auDemarrage());
		verify(rapprochements, never()).consulter(any(), anyLong(), isNull());
	}

}
