package com.example.gestionfinanciere.rapprochement;

import java.util.Optional;
import java.util.function.Function;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.ErreurResponse;
import com.example.gestionfinanciere.compte.ResultatSession;
import com.example.gestionfinanciere.compte.SessionController;
import com.example.gestionfinanciere.compte.SessionService;
import com.example.gestionfinanciere.dossier.DossierController;

// US-25 Rapprochement des opérations bancaires avec les factures, exposé par le gateway sous
// /backend/dossiers/{id}/... ; lu par l'onglet Banque et la fiche facture.
// Mêmes droits que le dossier (US-11 RG3, US-20), session obligatoire (US-07) :
//   GET  /dossiers/{id}/rapprochements                         proposition de chaque opération (RG1, RG2)
//   POST /dossiers/{id}/rapprochements/validation              valider toutes les « Rapprochée » (RG3)
//   POST /dossiers/{id}/rapprochements/{reference}/validation  valider une opération (RG3)
//   GET  /dossiers/{id}/factures/{factureId}/rapprochement     bloc « Réconciliation » de la fiche facture
//   POST /dossiers/{id}/factures/{factureId}/lettrage/annulation  US-26 RG3 annuler le lettrage (bloc à jour)
// Refus : {"message"} (400 sans facture proposée, 404, 409 déjà validé ou sans lettrage en cours).
@RestController
@RequestMapping("/dossiers/{dossierId}")
public class RapprochementController {

	private final RapprochementService service;
	private final SessionService sessions;

	public RapprochementController(RapprochementService service, SessionService sessions) {
		this.service = service;
		this.sessions = sessions;
	}

	@GetMapping("/rapprochements")
	public ResponseEntity<Object> lister(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId) {
		return dansLeDossier(autorisation, dossierId, (compte, numero) -> reponse(service.lister(compte, numero)));
	}

	@PostMapping("/rapprochements/validation")
	public ResponseEntity<Object> validerRapprochees(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId) {
		return dansLeDossier(autorisation, dossierId,
				(compte, numero) -> reponse(service.validerRapprochees(compte, numero)));
	}

	@PostMapping("/rapprochements/{reference}/validation")
	public ResponseEntity<Object> valider(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @PathVariable String reference) {
		return dansLeDossier(autorisation, dossierId, (compte, numero) -> {
			ResultatRapprochement resultat = service.valider(compte, numero, reference);
			return switch (resultat.issue()) {
				case VALIDE -> ResponseEntity.ok(resultat.rapprochement());
				case INTROUVABLE -> ResponseEntity.status(HttpStatus.NOT_FOUND)
						.body(new ErreurResponse(resultat.message()));
				case SANS_FACTURE -> ResponseEntity.badRequest().body(new ErreurResponse(resultat.message()));
				case DEJA_VALIDE -> ResponseEntity.status(HttpStatus.CONFLICT)
						.body(new ErreurResponse(resultat.message()));
			};
		});
	}

	// US-26 : état de lettrage des factures du dossier, pour les listes de factures.
	@GetMapping("/lettrages")
	public ResponseEntity<Object> lettrages(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId) {
		return dansLeDossier(autorisation, dossierId,
				(compte, numero) -> reponse(service.lettragesDuDossier(compte, numero)));
	}

	@GetMapping("/factures/{factureId}/rapprochement")
	public ResponseEntity<Object> deLaFacture(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @PathVariable String factureId) {
		return dansLeDossier(autorisation, dossierId, (compte, numero) -> DossierController.numero(factureId)
				.flatMap(facture -> service.deLaFacture(compte, numero, facture))
				.<ResponseEntity<Object>>map(ResponseEntity::ok).orElseGet(DossierController::introuvable));
	}

	@PostMapping("/factures/{factureId}/lettrage/annulation")
	public ResponseEntity<Object> annulerLettrage(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @PathVariable String factureId) {
		return dansLeDossier(autorisation, dossierId, (compte, numero) -> {
			Optional<Long> facture = DossierController.numero(factureId);
			if (facture.isEmpty()) {
				return DossierController.introuvable();
			}
			ResultatAnnulationLettrage resultat = service.annulerLettrage(compte, numero, facture.get());
			return switch (resultat.issue()) {
				case ANNULE -> ResponseEntity.ok(resultat.reconciliation());
				case INTROUVABLE -> ResponseEntity.status(HttpStatus.NOT_FOUND)
						.body(new ErreurResponse(resultat.message()));
				case SANS_LETTRAGE -> ResponseEntity.status(HttpStatus.CONFLICT)
						.body(new ErreurResponse(resultat.message()));
			};
		});
	}

	@FunctionalInterface
	private interface Action {
		ResponseEntity<Object> executer(Compte compte, Long dossierId);
	}

	// Session active d'un collaborateur, puis numéro de dossier valide ; sinon 401, 403 ou 404.
	private ResponseEntity<Object> dansLeDossier(String autorisation, String dossierId, Action action) {
		ResultatSession session = sessions.consulter(SessionController.jeton(autorisation));
		ResponseEntity<Object> refus = DossierController.refus(session);
		if (refus != null) {
			return refus;
		}
		Optional<Long> numero = DossierController.numero(dossierId);
		if (numero.isEmpty()) {
			return DossierController.introuvable();
		}
		return action.executer(session.compte(), numero.get());
	}

	private static <T> ResponseEntity<Object> reponse(Optional<T> resultat) {
		return resultat.map(Function.<Object>identity()).map(ResponseEntity::ok)
				.orElseGet(DossierController::introuvable);
	}

}
