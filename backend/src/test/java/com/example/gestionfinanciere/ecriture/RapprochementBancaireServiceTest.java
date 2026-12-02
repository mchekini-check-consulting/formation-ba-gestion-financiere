package com.example.gestionfinanciere.ecriture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;

// US-48 Établir l'état de rapprochement bancaire (PTO-89).
class RapprochementBancaireServiceTest {

	private static final Instant MAINTENANT = Instant.parse("2026-07-02T09:00:00Z");

	private final EcritureRepository ecritures = mock(EcritureRepository.class);
	private final DossierRepository dossiers = mock(DossierRepository.class);
	private final RapprochementBancaireRepository rapprochements = mock(RapprochementBancaireRepository.class);
	private final PointageBancaireRepository pointages = mock(PointageBancaireRepository.class);
	private final RapprochementBancaireService service = new RapprochementBancaireService(dossiers, ecritures,
			rapprochements, pointages, Clock.fixed(MAINTENANT, ZoneOffset.UTC));
	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, MAINTENANT, MAINTENANT);
	private final Compte lucie = Compte.administrateurDe(cabinet, "lucie@cabinet-test.fr", "x", "Lucie Moreau");
	private final List<Ecriture> journal = new ArrayList<>();
	private final Map<LocalDate, RapprochementBancaire> moisRapproches = new HashMap<>();
	private final Map<Long, PointageBancaire> pointes = new HashMap<>();
	private long prochaineLigne = 100;

	@BeforeEach
	void dossier() {
		when(dossiers.findByIdAndCabinetId(eq(42L), any())).thenReturn(Optional.of(mock(Dossier.class)));
		// Mai : apport de 15 000 € (opération bancaire). Juin : EDF prélevé (opération bancaire), chèque de
		// 300 € émis au fournisseur (saisi au journal, pas encore débité par la banque), achat sans banque.
		ecriture("2026-05-03", 1L, "Apport", ligne("512", "15000", "0"), ligne("101", "0", "15000"));
		ecriture("2026-06-05", 2L, "EDF juin", ligne("626", "186.40", "0"), ligne("512", "0", "186.40"));
		ecriture("2026-06-12", null, "Chèque 0012 Metro", ligne("401", "300", "0"), ligne("512", "0", "300"));
		ecriture("2026-06-20", null, "Metro juin", ligne("607", "50", "0"), ligne("401", "0", "50"));
		when(ecritures.datesDuDossier(42L))
				.thenAnswer(appel -> journal.stream().map(Ecriture::getDateEcriture).distinct().toList());
		when(ecritures.findByDossierIdAndDateEcritureLessThanEqualOrderByDateEcritureAscIdAsc(eq(42L), any()))
				.thenAnswer(appel -> journal.stream()
						.filter(e -> !e.getDateEcriture().isAfter(appel.getArgument(1, LocalDate.class))).toList());
		when(rapprochements.findByDossierIdAndMois(eq(42L), any()))
				.thenAnswer(appel -> Optional.ofNullable(moisRapproches.get(appel.getArgument(1, LocalDate.class))));
		when(rapprochements.save(any())).thenAnswer(appel -> {
			RapprochementBancaire r = appel.getArgument(0);
			moisRapproches.put(r.getMois(), r);
			return r;
		});
		when(pointages.findByLigneEcritureIdIn(anyCollection())).thenAnswer(appel -> appel
				.<Collection<Long>>getArgument(0).stream().map(pointes::get).filter(p -> p != null).toList());
		when(pointages.findByLigneEcritureId(any()))
				.thenAnswer(appel -> Optional.ofNullable(pointes.get(appel.getArgument(0, Long.class))));
		when(pointages.save(any())).thenAnswer(appel -> {
			PointageBancaire p = appel.getArgument(0);
			pointes.put(p.getLigneEcritureId(), p);
			return p;
		});
	}

	private static CalculEcriture.Ligne ligne(String compte, String debit, String credit) {
		return new CalculEcriture.Ligne(compte, "", new BigDecimal(debit), new BigDecimal(credit));
	}

	private Ecriture ecriture(String date, Long operationId, String libelle, CalculEcriture.Ligne... lignes) {
		Ecriture ecriture = operationId == null ? Ecriture.au(Ecriture.Journal.AC, 42L, (long) journal.size() + 1)
				: Ecriture.operation(42L, operationId);
		ecriture.remplir(new CalculEcriture.Resultat(LocalDate.parse(date), null, libelle, List.of(lignes)), lucie,
				MAINTENANT);
		ecriture.getLignes().forEach(l -> ReflectionTestUtils.setField(l, "id", prochaineLigne++));
		journal.add(ecriture);
		return ecriture;
	}

	private Long ligneDuCheque() {
		return service.consulter(lucie, 42L, "2026-06").orElseThrow().lignes().stream()
				.filter(l -> l.libelle().startsWith("Chèque")).findFirst().orElseThrow().id();
	}

	// RG1, RG2, RG3 : mois le plus récent par défaut, solde du 512 au 30/06, lignes du 512 de juin seulement.
	@Test
	void us48EtatDuMois() {
		VueRapprochementBancaire juin = service.consulter(lucie, 42L, null).orElseThrow();

		assertEquals("2026-06", juin.mois());
		assertEquals(List.of("2026-06", "2026-05"),
				juin.moisDisponibles().stream().map(JournalEcritures.Periode::code).toList());
		assertEquals(LocalDate.parse("2026-06-30"), juin.finDeMois());
		assertEquals(new BigDecimal("14513.60"), juin.solde512());
		assertNull(juin.soldeReleve());
		assertEquals(List.of("EDF juin", "Chèque 0012 Metro"),
				juin.lignes().stream().map(VueRapprochementBancaire.Ligne::libelle).toList());
		// RG3 : l'opération bancaire validée est pointée d'office, le chèque saisi au journal non.
		assertEquals(List.of(true, false),
				juin.lignes().stream().map(VueRapprochementBancaire.Ligne::pointee).toList());
		assertEquals(1, juin.pointees());
		assertEquals(1, juin.nonPointees());
		assertNull(juin.rapprocheLe());
		assertFalse(juin.exporte());

		VueRapprochementBancaire mai = service.consulter(lucie, 42L, "2026-05").orElseThrow();
		assertEquals(new BigDecimal("15000.00"), mai.solde512());
		assertEquals(1, mai.lignes().size());
		// Mois inconnu : le plus récent.
		assertEquals("2026-06", service.consulter(lucie, 42L, "2025-01").orElseThrow().mois());
	}

	// US-11 RG3 : dossier inaccessible ; dossier sans écriture : état vide.
	@Test
	void us48DossierInaccessibleOuVide() {
		when(dossiers.findByIdAndCabinetId(eq(99L), any())).thenReturn(Optional.empty());
		assertTrue(service.consulter(lucie, 99L, null).isEmpty());
		assertEquals(ResultatRapprochementBancaire.Statut.INTROUVABLE,
				service.marquer(lucie, 99L, "2026-06", "0").statut());

		when(dossiers.findByIdAndCabinetId(eq(7L), any())).thenReturn(Optional.of(mock(Dossier.class)));
		when(ecritures.datesDuDossier(7L)).thenReturn(List.of());
		VueRapprochementBancaire vide = service.consulter(lucie, 7L, null).orElseThrow();
		assertNull(vide.mois());
		assertTrue(vide.lignes().isEmpty());
		assertEquals(new BigDecimal("0.00"), vide.solde512());
	}

	// CA1, RG4 : écart nul, le mois est rapproché (le, par) puis verrouillé.
	@Test
	void us48Ca1EcartNul() {
		ResultatRapprochementBancaire resultat = service.marquer(lucie, 42L, "2026-06", "14 513,60 €");

		assertEquals(ResultatRapprochementBancaire.Statut.OK, resultat.statut());
		assertEquals(new BigDecimal("14513.60"), resultat.vue().soldeReleve());
		assertEquals(MAINTENANT, resultat.vue().rapprocheLe());
		assertEquals("Lucie Moreau", resultat.vue().rapprochePar());
		// RG4 : plus de pointage ni de nouveau marquage sans rouvrir.
		ResultatRapprochementBancaire pointage = service.pointer(lucie, 42L, "2026-06", ligneDuCheque(), true);
		assertEquals(ResultatRapprochementBancaire.Statut.VERROUILLE, pointage.statut());
		assertEquals(RapprochementBancaireService.MESSAGE_RAPPROCHE, pointage.message());
		assertEquals(ResultatRapprochementBancaire.Statut.VERROUILLE,
				service.marquer(lucie, 42L, "2026-06", "14513.60").statut());
	}

	// CA2, CA3 : chèque de 300 € pas encore passé à la banque, écart de 300 € ; marquage refusé.
	@Test
	void us48Ca2Ca3EcartRestant() {
		ResultatRapprochementBancaire resultat = service.marquer(lucie, 42L, "2026-06", "14813.60");

		assertEquals(ResultatRapprochementBancaire.Statut.ECART, resultat.statut());
		assertEquals("Impossible : écart restant de 300,00 €", resultat.message());
		assertTrue(moisRapproches.isEmpty());
		// Écart négatif : montant affiché sans signe.
		assertEquals("Impossible : écart restant de 1 000,00 €",
				service.marquer(lucie, 42L, "2026-06", "13513,60").message());
	}

	// RG1 : solde du relevé mal saisi.
	@Test
	void us48SoldeInvalide() {
		for (String saisie : new String[] { null, "", "abc", "12,345" }) {
			ResultatRapprochementBancaire resultat = service.marquer(lucie, 42L, "2026-06", saisie);
			assertEquals(ResultatRapprochementBancaire.Statut.INVALIDE, resultat.statut());
			assertEquals(RapprochementBancaireService.MESSAGE_SOLDE, resultat.message());
		}
		assertEquals(ResultatRapprochementBancaire.Statut.INTROUVABLE,
				service.marquer(lucie, 42L, "juin", "0").statut());
		assertEquals(ResultatRapprochementBancaire.Statut.INTROUVABLE,
				service.marquer(lucie, 42L, null, "0").statut());
	}

	// RG3 : pointer ou dépointer une ligne à la main.
	@Test
	void us48Pointer() {
		Long cheque = ligneDuCheque();

		VueRapprochementBancaire pointe = service.pointer(lucie, 42L, "2026-06", cheque, true).vue();
		assertEquals(2, pointe.pointees());
		assertEquals(0, pointe.nonPointees());
		VueRapprochementBancaire depointe = service.pointer(lucie, 42L, "2026-06", cheque, false).vue();
		assertEquals(1, depointe.pointees());
		assertEquals(1, pointes.size());
		assertEquals(lucie, pointes.get(cheque).getModifiePar());
		// Ligne qui n'est pas du 512 de juin.
		assertEquals(ResultatRapprochementBancaire.Statut.INTROUVABLE,
				service.pointer(lucie, 42L, "2026-06", 9999L, true).statut());
		assertEquals(ResultatRapprochementBancaire.Statut.INTROUVABLE,
				service.pointer(lucie, 42L, "2026-13", cheque, true).statut());
	}

	// RG4 : rouvrir un mois rapproché pour le modifier.
	@Test
	void us48Rouvrir() {
		service.marquer(lucie, 42L, "2026-06", "14513.60");

		VueRapprochementBancaire rouvert = service.rouvrir(lucie, 42L, "2026-06").vue();
		assertNull(rouvert.rapprocheLe());
		assertNull(rouvert.rapprochePar());
		assertEquals(new BigDecimal("14513.60"), rouvert.soldeReleve());
		assertEquals(ResultatRapprochementBancaire.Statut.OK,
				service.pointer(lucie, 42L, "2026-06", ligneDuCheque(), true).statut());
		// Rouvrir un mois jamais rapproché : sans effet.
		assertEquals(ResultatRapprochementBancaire.Statut.OK, service.rouvrir(lucie, 42L, "2026-05").statut());
		assertEquals(ResultatRapprochementBancaire.Statut.INTROUVABLE,
				service.rouvrir(lucie, 42L, "x").statut());
	}

	// RG4 : écritures du mois exportées, plus rien n'est modifiable.
	@Test
	void us48MoisExporte() {
		Long cheque = ligneDuCheque();
		journal.get(2).marquerExportee(MAINTENANT);

		assertTrue(service.consulter(lucie, 42L, "2026-06").orElseThrow().exporte());
		ResultatRapprochementBancaire pointage = service.pointer(lucie, 42L, "2026-06", cheque, true);
		assertEquals(ResultatRapprochementBancaire.Statut.VERROUILLE, pointage.statut());
		assertEquals(RapprochementBancaireService.MESSAGE_EXPORTE, pointage.message());
		assertEquals(ResultatRapprochementBancaire.Statut.VERROUILLE,
				service.marquer(lucie, 42L, "2026-06", "14513.60").statut());
		assertEquals(ResultatRapprochementBancaire.Statut.VERROUILLE,
				service.rouvrir(lucie, 42L, "2026-06").statut());
		verify(pointages, never()).save(any());
	}

	@Test
	void us48Montants() {
		assertEquals(Optional.of(new BigDecimal("15231.01")), RapprochementBancaireService.montant("15 231,01 €"));
		assertEquals(Optional.of(new BigDecimal("-120.00")), RapprochementBancaireService.montant("-120"));
		assertEquals(Optional.of(new BigDecimal("1234.50")),
				RapprochementBancaireService.montant("1 234.5"));
		assertEquals("1 234,50 €", RapprochementBancaireService.euros(new BigDecimal("1234.5")));
		assertEquals("0,00 €", RapprochementBancaireService.euros(BigDecimal.ZERO));
	}

}
