package com.example.gestionfinanciere.ecriture;

import java.util.Optional;
import java.util.function.BiFunction;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.ErreurResponse;
import com.example.gestionfinanciere.compte.ResultatSession;
import com.example.gestionfinanciere.compte.SessionController;
import com.example.gestionfinanciere.compte.SessionService;
import com.example.gestionfinanciere.dossier.DossierController;

// US-49 Grand livre, US-50 Balance générale et US-59 Balance fournisseur d'un dossier, exposés par le gateway sous /backend/dossiers/{id}/... ;
// lus par les onglets « Grand livre » et « Balance ». Mêmes droits que le dossier (US-11 RG3, US-20), session
// obligatoire (US-07) :
//   GET /dossiers/{id}/grand-livre?periode=2026-06&du=6&au=6999   grand livre de la période (tous les comptes par défaut)
//   GET /dossiers/{id}/balance?periode=2026-06                    balance de la période
//   GET /dossiers/{id}/balance-fournisseur?periode=2026-06        balance fournisseur (US-59)
//   GET /dossiers/{id}/balance-client?periode=2026-06             balance client (US-60)
@RestController
@RequestMapping("/dossiers/{dossierId}")
public class EtatsComptablesController {

	private final EtatsComptablesService etats;
	private final BalanceTiersService tiers;
	private final SessionService sessions;

	public EtatsComptablesController(EtatsComptablesService etats, BalanceTiersService tiers,
			SessionService sessions) {
		this.etats = etats;
		this.tiers = tiers;
		this.sessions = sessions;
	}

	@GetMapping("/grand-livre")
	public ResponseEntity<Object> grandLivre(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @RequestParam(required = false) String periode,
			@RequestParam(required = false) String du, @RequestParam(required = false) String au) {
		return avecDossier(autorisation, dossierId, (compte, numero) -> {
			if (EtatsComptablesService.plageInvalide(du, au)) {
				return ResponseEntity.badRequest().body(new ErreurResponse(EtatsComptablesService.MESSAGE_PLAGE));
			}
			return reponse(etats.grandLivre(compte, numero, periode, du, au));
		});
	}

	@GetMapping("/balance")
	public ResponseEntity<Object> balance(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @RequestParam(required = false) String periode) {
		return avecDossier(autorisation, dossierId, (compte, numero) -> reponse(etats.balance(compte, numero, periode)));
	}

	@GetMapping("/balance-fournisseur")
	public ResponseEntity<Object> balanceFournisseur(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @RequestParam(required = false) String periode) {
		return avecDossier(autorisation, dossierId,
				(compte, numero) -> reponse(tiers.fournisseurs(compte, numero, periode)));
	}

	@GetMapping("/balance-client")
	public ResponseEntity<Object> balanceClient(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @RequestParam(required = false) String periode) {
		return avecDossier(autorisation, dossierId, (compte, numero) -> reponse(tiers.clients(compte, numero, periode)));
	}

	private static ResponseEntity<Object> reponse(Optional<?> etat) {
		return etat.<ResponseEntity<Object>>map(ResponseEntity::ok).orElseGet(DossierController::introuvable);
	}

	// US-07 : session ; US-11 RG3 : numéro de dossier lu dans l'adresse.
	private ResponseEntity<Object> avecDossier(String autorisation, String dossierId,
			BiFunction<Compte, Long, ResponseEntity<Object>> action) {
		ResultatSession session = sessions.consulter(SessionController.jeton(autorisation));
		ResponseEntity<Object> refus = DossierController.refus(session);
		if (refus != null) {
			return refus;
		}
		Optional<Long> numero = DossierController.numero(dossierId);
		if (numero.isEmpty()) {
			return DossierController.introuvable();
		}
		return action.apply(session.compte(), numero.get());
	}

}
