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

// US-49, US-50 Routes du grand livre et de la balance : codes HTTP et messages affichés par les onglets.
class EtatsComptablesControllerTest {

	private static final String AUTORISATION = "Bearer jeton";

	private final EtatsComptablesService etats = mock(EtatsComptablesService.class);
	private final SessionService sessions = mock(SessionService.class);
	private final BalanceTiersService tiers = mock(BalanceTiersService.class);
	private final EtatsComptablesController controller = new EtatsComptablesController(etats, tiers, sessions);

	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, Instant.EPOCH, Instant.EPOCH);
	private final Compte lucie = Compte.administrateurDe(cabinet, "lucie@test.fr", "x", "Lucie Moreau");

	@BeforeEach
	void session() {
		when(sessions.consulter("jeton")).thenReturn(ResultatSession.active(lucie));
		when(sessions.consulter(null)).thenReturn(ResultatSession.nonConnecte());
	}

	@Test
	void grandLivre() {
		GrandLivre juin = new GrandLivre("2026-06", List.of(), "boulangerie-dupont", "6", "6999", List.of(),
				BigDecimal.ZERO, BigDecimal.ZERO);
		when(etats.grandLivre(lucie, 42L, "2026-06", "6", "6999")).thenReturn(Optional.of(juin));
		when(etats.grandLivre(eq(lucie), eq(99L), any(), any(), any())).thenReturn(Optional.empty());

		ResponseEntity<Object> reponse = controller.grandLivre(AUTORISATION, "42", "2026-06", "6", "6999");
		assertEquals(HttpStatus.OK, reponse.getStatusCode());
		assertEquals(juin, reponse.getBody());
		// RG3 : plage de comptes refusée.
		ResponseEntity<Object> plage = controller.grandLivre(AUTORISATION, "42", "2026-06", "six", null);
		assertEquals(HttpStatus.BAD_REQUEST, plage.getStatusCode());
		assertEquals(new ErreurResponse(EtatsComptablesService.MESSAGE_PLAGE), plage.getBody());
		// US-11 RG3 : dossier inaccessible ou adresse tapée à la main ; US-07 : sans connexion.
		assertEquals(HttpStatus.NOT_FOUND, controller.grandLivre(AUTORISATION, "99", null, null, null).getStatusCode());
		assertEquals(HttpStatus.NOT_FOUND, controller.grandLivre(AUTORISATION, "abc", null, null, null).getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.grandLivre(null, "42", null, null, null).getStatusCode());
	}

	@Test
	void balance() {
		Balance juin = new Balance("2026-06", List.of(), "boulangerie-dupont", List.of(), BigDecimal.ZERO,
				BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, true, BigDecimal.ZERO);
		when(etats.balance(lucie, 42L, "2026-06")).thenReturn(Optional.of(juin));
		when(etats.balance(eq(lucie), eq(99L), any())).thenReturn(Optional.empty());

		ResponseEntity<Object> reponse = controller.balance(AUTORISATION, "42", "2026-06");
		assertEquals(HttpStatus.OK, reponse.getStatusCode());
		assertEquals(juin, reponse.getBody());
		assertEquals(HttpStatus.NOT_FOUND, controller.balance(AUTORISATION, "99", null).getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.balance(null, "42", null).getStatusCode());
	}

	// US-59 : balance fournisseur, mêmes droits que le dossier.
	@Test
	void balanceFournisseur() {
		BalanceTiers juin = new BalanceTiers("2026-06", List.of(), "boulangerie-dupont", "401", List.of(),
				BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
		when(tiers.fournisseurs(lucie, 42L, "2026-06")).thenReturn(Optional.of(juin));
		when(tiers.fournisseurs(eq(lucie), eq(99L), any())).thenReturn(Optional.empty());

		ResponseEntity<Object> reponse = controller.balanceFournisseur(AUTORISATION, "42", "2026-06");
		assertEquals(HttpStatus.OK, reponse.getStatusCode());
		assertEquals(juin, reponse.getBody());
		assertEquals(HttpStatus.NOT_FOUND, controller.balanceFournisseur(AUTORISATION, "99", null).getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.balanceFournisseur(null, "42", null).getStatusCode());
	}

	// US-60 : balance client, mêmes droits que le dossier.
	@Test
	void balanceClient() {
		BalanceTiers juin = new BalanceTiers("2026-06", List.of(), "boulangerie-dupont", "411", List.of(),
				BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
		when(tiers.clients(lucie, 42L, "2026-06")).thenReturn(Optional.of(juin));
		when(tiers.clients(eq(lucie), eq(99L), any())).thenReturn(Optional.empty());

		assertEquals(juin, controller.balanceClient(AUTORISATION, "42", "2026-06").getBody());
		assertEquals(HttpStatus.NOT_FOUND, controller.balanceClient(AUTORISATION, "99", null).getStatusCode());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.balanceClient(null, "42", null).getStatusCode());
	}

}
