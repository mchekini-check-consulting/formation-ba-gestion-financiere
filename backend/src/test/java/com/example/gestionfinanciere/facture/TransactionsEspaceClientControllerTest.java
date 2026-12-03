package com.example.gestionfinanciere.facture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.banque.TransactionService;
import com.example.gestionfinanciere.banque.VueTransaction;
import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.ErreurResponse;
import com.example.gestionfinanciere.compte.ResultatSession;
import com.example.gestionfinanciere.compte.SessionService;

// US-61 Consulter ses transactions depuis l'espace client.
class TransactionsEspaceClientControllerTest {

	private static final String AUTORISATION = "Bearer jeton";

	private final TransactionService transactions = mock(TransactionService.class);
	private final EntreprisesDirigeant entreprises = mock(EntreprisesDirigeant.class);
	private final SessionService sessions = mock(SessionService.class);
	private final TransactionsEspaceClientController controller = new TransactionsEspaceClientController(
			transactions, entreprises, sessions);

	private final Compte sophie = Compte.dirigeantInvite(42L, "sophie@test.fr", "x", "Sophie Martin");
	private final VueTransaction edf = new VueTransaction("T1", LocalDate.of(2026, 6, 5), "Prélèvement EDF", "EDF",
			new BigDecimal("186.40"), Transaction.Sens.SORTIE, Transaction.Source.BOUCHON, null);

	private void connecte(Compte compte) {
		when(sessions.consulter("jeton")).thenReturn(ResultatSession.active(compte));
	}

	@BeforeEach
	void base() {
		sophie.activer("y");
		when(entreprises.choisir(sophie, null)).thenReturn(Optional.of(42L));
	}

	// RG1, RG4 : transactions de son entreprise (la première sans entreprise demandée).
	@Test
	void sesTransactions() {
		connecte(sophie);
		when(transactions.duDirigeant(sophie, 42L)).thenReturn(Optional.of(List.of(edf)));

		ResponseEntity<Object> reponse = controller.lister(AUTORISATION, null);
		assertEquals(HttpStatus.OK, reponse.getStatusCode());
		assertEquals(List.of(edf), reponse.getBody());
	}

	// RG5 (US-17) : l'entreprise sélectionnée dans le menu.
	@Test
	void entrepriseSelectionnee() {
		connecte(sophie);
		when(entreprises.choisir(sophie, "43")).thenReturn(Optional.of(43L));
		when(transactions.duDirigeant(sophie, 43L)).thenReturn(Optional.of(List.of()));

		assertEquals(List.of(), controller.lister(AUTORISATION, "43").getBody());
	}

	// RG4 : entreprise d'un autre -> 404 ; aucune entreprise -> 403 ; entreprise disparue -> 403.
	@Test
	void entrepriseRefusee() {
		connecte(sophie);
		when(entreprises.choisir(sophie, "99")).thenReturn(Optional.empty());
		ResponseEntity<Object> autre = controller.lister(AUTORISATION, "99");
		assertEquals(HttpStatus.NOT_FOUND, autre.getStatusCode());
		assertEquals(EspaceClientController.MESSAGE_ENTREPRISE, ((ErreurResponse) autre.getBody()).message());

		when(entreprises.choisir(sophie, null)).thenReturn(Optional.empty());
		assertEquals(HttpStatus.FORBIDDEN, controller.lister(AUTORISATION, null).getStatusCode());

		when(entreprises.choisir(sophie, null)).thenReturn(Optional.of(42L));
		when(transactions.duDirigeant(sophie, 42L)).thenReturn(Optional.empty());
		assertEquals(HttpStatus.FORBIDDEN, controller.lister(AUTORISATION, null).getStatusCode());
	}

	// US-07 : non connecté -> 401 ; un collaborateur du cabinet n'a pas d'espace client -> 403.
	@Test
	void reserveAuDirigeantConnecte() {
		when(sessions.consulter(null)).thenReturn(ResultatSession.nonConnecte());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.lister(null, null).getStatusCode());

		Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, Instant.EPOCH, Instant.EPOCH);
		connecte(Compte.administrateurDe(cabinet, "jean@cabinet-test.fr", "x", "Jean Dupont"));
		assertEquals(HttpStatus.FORBIDDEN, controller.lister(AUTORISATION, null).getStatusCode());
		verifyNoInteractions(transactions);
	}

}
