package com.example.gestionfinanciere.facture;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.gestionfinanciere.compte.ResultatSession;
import com.example.gestionfinanciere.compte.SessionController;
import com.example.gestionfinanciere.compte.SessionService;

// US-17 RG2 Entreprises du dirigeant connecté, pour le sélecteur de l'espace client, exposées par le
// gateway sous /backend/espace-client/entreprises ; mêmes droits que l'espace client (US-07) :
//   GET /espace-client/entreprises   [{id, raisonSociale, siren}], dans l'ordre où elles lui ont été ajoutées
@RestController
@RequestMapping("/espace-client/entreprises")
public class EntreprisesEspaceClientController {

	private final EntreprisesDirigeant entreprises;
	private final SessionService sessions;

	public EntreprisesEspaceClientController(EntreprisesDirigeant entreprises, SessionService sessions) {
		this.entreprises = entreprises;
		this.sessions = sessions;
	}

	@GetMapping
	public ResponseEntity<Object> lister(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation) {
		ResultatSession session = sessions.consulter(SessionController.jeton(autorisation));
		ResponseEntity<Object> refus = EspaceClientController.refus(session);
		if (refus != null) {
			return refus;
		}
		return ResponseEntity.ok(entreprises.lister(session.compte()));
	}

}
