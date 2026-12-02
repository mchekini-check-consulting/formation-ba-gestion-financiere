package com.example.gestionfinanciere.ecriture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.ErreurResponse;
import com.example.gestionfinanciere.compte.ResultatSession;
import com.example.gestionfinanciere.compte.SessionService;

// US-48 Routes de l'onglet « Rapprochement » : codes HTTP et messages affichés.
class RapprochementBancaireControllerTest {

	private static final String AUTORISATION = "Bearer jeton";

	private final RapprochementBancaireService service = mock(RapprochementBancaireService.class);
	private final SessionService sessions = mock(SessionService.class);
	private final RapprochementBancaireController controller = new RapprochementBancaireController(service,
			sessions);
	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, Instant.EPOCH, Instant.EPOCH);
	private final Compte lucie = Compte.administrateurDe(cabinet, "lucie@test.fr", "x", "Lucie Moreau");
	private final VueRapprochementBancaire juin = new VueRapprochementBancaire("2026-06", List.of(), null,
			BigDecimal.ZERO, null, List.of(), 0, 0, null, null, false);

	@BeforeEach
	void session() {
		when(sessions.consulter("jeton")).thenReturn(ResultatSession.active(lucie));
		when(sessions.consulter(null)).thenReturn(ResultatSession.nonConnecte());
	}

	@Test
	void consulter() {
		when(service.consulter(lucie, 42L, "2026-06")).thenReturn(Optional.of(juin));
		when(service.consulter(eq(lucie), eq(99L), any())).thenReturn(Optional.empty());

		ResponseEntity<Object> reponse = controller.consulter(AUTORISATION, "42", "2026-06");
		assertEquals(HttpStatus.OK, reponse.getStatusCode());
		assertEquals(juin, reponse.getBody());
		assertEquals(HttpStatus.NOT_FOUND, controller.consulter(AUTORISATION, "99", null).getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.consulter(AUTORISATION, "abc", null).getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.consulter(null, "42", null).getStatusCode());
	}

	@Test
	void pointer() {
		when(service.pointer(lucie, 42L, "2026-06", 7L, true)).thenReturn(ResultatRapprochementBancaire.ok(juin));

		assertEquals(juin, controller
				.pointer(AUTORISATION, "42", "2026-06", "7", new RapprochementBancaireController.DemandePointage(true))
				.getBody());
		assertEquals(HttpStatus.NOT_FOUND, controller.pointer(AUTORISATION, "42", "2026-06", "x",
				new RapprochementBancaireController.DemandePointage(true)).getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND,
				controller.pointer(AUTORISATION, "42", "2026-06", "7", null).getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.pointer(AUTORISATION, "42", "2026-06", "7",
				new RapprochementBancaireController.DemandePointage(null)).getStatusCode());
	}

	// CA1, CA3 et erreur de saisie.
	@Test
	void marquer() {
		when(service.marquer(lucie, 42L, "2026-06", "0")).thenReturn(ResultatRapprochementBancaire.ok(juin));
		when(service.marquer(lucie, 42L, "2026-06", "300")).thenReturn(ResultatRapprochementBancaire
				.refus(ResultatRapprochementBancaire.Statut.ECART, "Impossible : écart restant de 300,00 €"));
		when(service.marquer(lucie, 42L, "2026-06", null)).thenReturn(ResultatRapprochementBancaire
				.refus(ResultatRapprochementBancaire.Statut.INVALIDE, RapprochementBancaireService.MESSAGE_SOLDE));

		assertEquals(HttpStatus.OK, controller.marquer(AUTORISATION, "42", "2026-06",
				new RapprochementBancaireController.DemandeRapprochement("0")).getStatusCode());
		ResponseEntity<Object> ecart = controller.marquer(AUTORISATION, "42", "2026-06",
				new RapprochementBancaireController.DemandeRapprochement("300"));
		assertEquals(HttpStatus.CONFLICT, ecart.getStatusCode());
		assertEquals(new ErreurResponse("Impossible : écart restant de 300,00 €"), ecart.getBody());
		assertEquals(HttpStatus.BAD_REQUEST, controller.marquer(AUTORISATION, "42", "2026-06", null).getStatusCode());
	}

	@Test
	void rouvrir() {
		when(service.rouvrir(lucie, 42L, "2026-06")).thenReturn(ResultatRapprochementBancaire
				.refus(ResultatRapprochementBancaire.Statut.VERROUILLE, RapprochementBancaireService.MESSAGE_EXPORTE));
		when(service.rouvrir(lucie, 42L, "x"))
				.thenReturn(ResultatRapprochementBancaire.refus(ResultatRapprochementBancaire.Statut.INTROUVABLE, null));

		assertEquals(HttpStatus.CONFLICT, controller.rouvrir(AUTORISATION, "42", "2026-06").getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.rouvrir(AUTORISATION, "42", "x").getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.rouvrir(null, "42", "x").getStatusCode());
	}

}
