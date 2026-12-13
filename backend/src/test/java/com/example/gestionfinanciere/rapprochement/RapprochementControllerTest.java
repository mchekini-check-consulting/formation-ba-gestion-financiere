package com.example.gestionfinanciere.rapprochement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.ErreurResponse;
import com.example.gestionfinanciere.compte.ResultatSession;
import com.example.gestionfinanciere.compte.SessionService;

class RapprochementControllerTest {

	private static final String AUTORISATION = "Bearer jeton";

	private final RapprochementService service = mock(RapprochementService.class);
	private final SessionService sessions = mock(SessionService.class);
	private final RapprochementController controller = new RapprochementController(service, sessions);

	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, Instant.EPOCH, Instant.EPOCH);
	private final Compte jean = Compte.administrateurDe(cabinet, "jean@test.fr", "x", "Jean Dupont");
	private final VueRapprochement manquant = new VueRapprochement("bouchon-41",
			CalculRapprochement.Statut.JUSTIFICATIF_MANQUANT, null, null, null, null);

	private void connecte() {
		when(sessions.consulter("jeton")).thenReturn(ResultatSession.active(jean));
	}

	@Test
	void propositionsDuDossier() {
		connecte();
		when(service.lister(jean, 42L)).thenReturn(Optional.of(List.of(manquant)));

		ResponseEntity<Object> reponse = controller.lister(AUTORISATION, "42");
		assertEquals(HttpStatus.OK, reponse.getStatusCode());
		assertEquals(List.of(manquant), reponse.getBody());
	}

	// US-11 RG3 : dossier inexistant, d'un autre cabinet ou adresse tapée à la main -> 404.
	@Test
	void dossierIntrouvable() {
		connecte();
		when(service.lister(jean, 99L)).thenReturn(Optional.empty());
		when(service.validerRapprochees(jean, 99L)).thenReturn(Optional.empty());
		when(service.deLaFacture(jean, 42L, 5L)).thenReturn(Optional.empty());

		assertEquals(HttpStatus.NOT_FOUND, controller.lister(AUTORISATION, "99").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.lister(AUTORISATION, "abc").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.validerRapprochees(AUTORISATION, "99").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.deLaFacture(AUTORISATION, "42", "5").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.deLaFacture(AUTORISATION, "42", "abc").getStatusCode());
	}

	// US-07 : sans connexion -> 401.
	@Test
	void nonConnecte() {
		when(sessions.consulter(null)).thenReturn(ResultatSession.nonConnecte());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.lister(null, "42").getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.valider(null, "42", "bouchon-22").getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.validerRapprochees(null, "42").getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.deLaFacture(null, "42", "1").getStatusCode());
	}

	// RG3 : validé -> 200 et la ligne à jour ; refus -> 400, 404 ou 409 avec le message.
	@Test
	void validation() {
		connecte();
		VueRapprochement valide = new VueRapprochement("bouchon-22", CalculRapprochement.Statut.RAPPROCHEE, null,
				null, null, new VueRapprochement.Validation("Jean Dupont", Instant.EPOCH));
		when(service.valider(jean, 42L, "bouchon-22"))
				.thenReturn(new ResultatRapprochement(ResultatRapprochement.Issue.VALIDE, null, valide));
		ResponseEntity<Object> ok = controller.valider(AUTORISATION, "42", "bouchon-22");
		assertEquals(HttpStatus.OK, ok.getStatusCode());
		assertEquals(valide, ok.getBody());

		when(service.valider(jean, 42L, "bouchon-41")).thenReturn(ResultatRapprochement
				.refuse(ResultatRapprochement.Issue.SANS_FACTURE, RapprochementService.MESSAGE_SANS_FACTURE));
		ResponseEntity<Object> sansFacture = controller.valider(AUTORISATION, "42", "bouchon-41");
		assertEquals(HttpStatus.BAD_REQUEST, sansFacture.getStatusCode());
		assertEquals(new ErreurResponse(RapprochementService.MESSAGE_SANS_FACTURE), sansFacture.getBody());

		when(service.valider(jean, 42L, "x")).thenReturn(ResultatRapprochement
				.refuse(ResultatRapprochement.Issue.INTROUVABLE, RapprochementService.MESSAGE_INTROUVABLE));
		assertEquals(HttpStatus.NOT_FOUND, controller.valider(AUTORISATION, "42", "x").getStatusCode());

		when(service.valider(jean, 42L, "bouchon-23")).thenReturn(ResultatRapprochement
				.refuse(ResultatRapprochement.Issue.DEJA_VALIDE, RapprochementService.MESSAGE_DEJA_VALIDE));
		assertEquals(HttpStatus.CONFLICT, controller.valider(AUTORISATION, "42", "bouchon-23").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.valider(AUTORISATION, "abc", "bouchon-22").getStatusCode());
	}

	@Test
	void validationGroupeeEtFicheFacture() {
		connecte();
		ValidationGroupee groupee = new ValidationGroupee(0, List.of(manquant));
		when(service.validerRapprochees(jean, 42L)).thenReturn(Optional.of(groupee));
		assertEquals(groupee, controller.validerRapprochees(AUTORISATION, "42").getBody());

		when(service.deLaFacture(jean, 42L, 1L)).thenReturn(Optional.of(ReconciliationFacture.AUCUNE));
		ResponseEntity<Object> fiche = controller.deLaFacture(AUTORISATION, "42", "1");
		assertEquals(HttpStatus.OK, fiche.getStatusCode());
		assertEquals(ReconciliationFacture.AUCUNE, fiche.getBody());
	}

	// US-26 RG3 : annulation du lettrage -> bloc à jour, 404 ou 409.
	@Test
	void lettrages() {
		connecte();
		List<EtatLettrageFacture> etats = List.of(new EtatLettrageFacture(5L, VueLettrage.EtatPaiement.PAYEE, null));
		when(service.lettragesDuDossier(jean, 42L)).thenReturn(Optional.of(etats));
		when(service.lettragesDuDossier(jean, 43L)).thenReturn(Optional.empty());

		ResponseEntity<Object> reponse = controller.lettrages(AUTORISATION, "42");
		assertEquals(HttpStatus.OK, reponse.getStatusCode());
		assertEquals(etats, reponse.getBody());
		assertEquals(HttpStatus.NOT_FOUND, controller.lettrages(AUTORISATION, "43").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.lettrages(AUTORISATION, "abc").getStatusCode());
	}

	@Test
	void annulerLeLettrage() {
		connecte();
		ReconciliationFacture bloc = ReconciliationFacture.AUCUNE;
		when(service.annulerLettrage(jean, 42L, 5L))
				.thenReturn(new ResultatAnnulationLettrage(ResultatAnnulationLettrage.Issue.ANNULE, null, bloc));
		when(service.annulerLettrage(jean, 42L, 6L)).thenReturn(ResultatAnnulationLettrage
				.refuse(ResultatAnnulationLettrage.Issue.SANS_LETTRAGE, RapprochementService.MESSAGE_SANS_LETTRAGE));
		when(service.annulerLettrage(jean, 42L, 7L)).thenReturn(ResultatAnnulationLettrage
				.refuse(ResultatAnnulationLettrage.Issue.INTROUVABLE, RapprochementService.MESSAGE_FACTURE_INTROUVABLE));

		ResponseEntity<Object> annule = controller.annulerLettrage(AUTORISATION, "42", "5");
		assertEquals(HttpStatus.OK, annule.getStatusCode());
		assertEquals(bloc, annule.getBody());
		ResponseEntity<Object> conflit = controller.annulerLettrage(AUTORISATION, "42", "6");
		assertEquals(HttpStatus.CONFLICT, conflit.getStatusCode());
		assertEquals(new ErreurResponse(RapprochementService.MESSAGE_SANS_LETTRAGE), conflit.getBody());
		assertEquals(HttpStatus.NOT_FOUND, controller.annulerLettrage(AUTORISATION, "42", "7").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.annulerLettrage(AUTORISATION, "42", "abc").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.annulerLettrage(AUTORISATION, "abc", "5").getStatusCode());
	}

}
