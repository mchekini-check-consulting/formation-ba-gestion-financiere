package com.example.gestionfinanciere.facture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.ResultatSession;
import com.example.gestionfinanciere.compte.SessionService;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.facture.EntreprisesDirigeant.Entreprise;
import com.example.gestionfinanciere.logging.EvenementMetier;
import com.example.gestionfinanciere.logging.JournalCapture;

import ch.qos.logback.classic.Level;

// US-17 : les entreprises de Sophie, dirigeante de la Boulangerie Martin et de la Pâtisserie Martin.
class EntreprisesDirigeantTest {

	private final DossierRepository dossiers = mock(DossierRepository.class);
	private final EntreprisesDirigeant entreprises = new EntreprisesDirigeant(dossiers);

	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, Instant.EPOCH, Instant.EPOCH);
	private final Compte jean = Compte.administrateurDe(cabinet, "jean@test.fr", "x", "Jean Dupont");
	private final Dossier boulangerie = new Dossier(cabinet, "Boulangerie Martin", "812345679", jean, Instant.EPOCH);
	private final Dossier patisserie = new Dossier(cabinet, "Pâtisserie Martin", "812345680", jean, Instant.EPOCH);
	private final Compte sophie = Compte.dirigeantInvite(42L, "sophie@test.fr", "x", "Sophie Martin");

	@BeforeEach
	void base() {
		ReflectionTestUtils.setField(boulangerie, "id", 42L);
		ReflectionTestUtils.setField(patisserie, "id", 43L);
		ReflectionTestUtils.setField(sophie, "id", 9L);
		when(dossiers.entreprisesDuDirigeant(9L)).thenReturn(List.of(boulangerie, patisserie));
	}

	// RG2 : le sélecteur liste ses entreprises.
	@Test
	void rg2Lister() {
		assertEquals(List.of(new Entreprise(42L, "Boulangerie Martin", "812345679"), new Entreprise(43L, "Pâtisserie Martin", "812345680")),
				entreprises.lister(sophie));
	}

	// RG3, RG4 : l'entreprise sélectionnée, si c'est la sienne ; la première sans sélection.
	@Test
	void rg3Choisir() {
		assertEquals(Optional.of(43L), entreprises.choisir(sophie, " 43 "));
		assertEquals(Optional.of(42L), entreprises.choisir(sophie, null));
		assertEquals(Optional.of(42L), entreprises.choisir(sophie, ""));
		try (JournalCapture journal = JournalCapture.de(EvenementMetier.class)) {
			assertEquals(Optional.empty(), entreprises.choisir(sophie, "99"));
			assertEquals(Optional.empty(), entreprises.choisir(sophie, "abc"));
			assertEquals("refusee", journal.lignes().get(0).getMDCPropertyMap().get("outcome"));
			assertEquals(Level.WARN, journal.lignes().get(0).getLevel());
		}
		when(dossiers.entreprisesDuDirigeant(9L)).thenReturn(List.of());
		assertEquals(Optional.empty(), entreprises.choisir(sophie, null));
	}

	// Route du sélecteur : mêmes droits que l'espace client.
	@Test
	void route() {
		SessionService sessions = mock(SessionService.class);
		EntreprisesDirigeant service = mock(EntreprisesDirigeant.class);
		EntreprisesEspaceClientController controller = new EntreprisesEspaceClientController(service, sessions);
		sophie.activer("y");
		when(sessions.consulter("jeton")).thenReturn(ResultatSession.active(sophie));
		when(service.lister(sophie)).thenReturn(List.of(new Entreprise(42L, "Boulangerie Martin", "812345679")));

		ResponseEntity<Object> reponse = controller.lister("Bearer jeton");
		assertEquals(HttpStatus.OK, reponse.getStatusCode());
		assertEquals(List.of(new Entreprise(42L, "Boulangerie Martin", "812345679")), reponse.getBody());

		when(sessions.consulter(null)).thenReturn(ResultatSession.nonConnecte());
		assertEquals(HttpStatus.UNAUTHORIZED, controller.lister(null).getStatusCode());
		when(sessions.consulter("jeton")).thenReturn(ResultatSession.active(jean));
		assertEquals(HttpStatus.FORBIDDEN, controller.lister("Bearer jeton").getStatusCode());
		verify(service, never()).lister(jean);
		verify(service, never()).choisir(any(), any());
	}

}
