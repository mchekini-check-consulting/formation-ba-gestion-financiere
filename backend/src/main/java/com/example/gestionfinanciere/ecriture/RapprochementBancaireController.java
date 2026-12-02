package com.example.gestionfinanciere.ecriture;

import java.util.Optional;
import java.util.function.BiFunction;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

// US-48 État de rapprochement bancaire d'un dossier, exposé par le gateway sous /backend/dossiers/{id}/... ;
// lu par l'onglet « Rapprochement ». Mêmes droits que le dossier (US-11 RG3, US-20), session obligatoire (US-07) :
//   GET    /dossiers/{id}/rapprochement-bancaire?mois=2026-06                 état du mois (le plus récent par défaut)
//   PUT    /dossiers/{id}/rapprochement-bancaire/2026-06/lignes/{ligneId}     {"pointee": true}   pointer une ligne (RG3)
//   POST   /dossiers/{id}/rapprochement-bancaire/2026-06                      {"soldeReleve": "12 450,00"}   marquer (RG4)
//   DELETE /dossiers/{id}/rapprochement-bancaire/2026-06                      rouvrir pour modifier (RG4)
@RestController
@RequestMapping("/dossiers/{dossierId}/rapprochement-bancaire")
public class RapprochementBancaireController {

	// Corps des demandes.
	public record DemandePointage(Boolean pointee) {
	}

	public record DemandeRapprochement(String soldeReleve) {
	}

	private final RapprochementBancaireService rapprochements;
	private final SessionService sessions;

	public RapprochementBancaireController(RapprochementBancaireService rapprochements, SessionService sessions) {
		this.rapprochements = rapprochements;
		this.sessions = sessions;
	}

	@GetMapping
	public ResponseEntity<Object> consulter(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @RequestParam(required = false) String mois) {
		return avecDossier(autorisation, dossierId, (compte, numero) -> rapprochements.consulter(compte, numero, mois)
				.<ResponseEntity<Object>>map(ResponseEntity::ok).orElseGet(DossierController::introuvable));
	}

	@PutMapping("/{mois}/lignes/{ligneId}")
	public ResponseEntity<Object> pointer(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @PathVariable String mois, @PathVariable String ligneId,
			@RequestBody(required = false) DemandePointage demande) {
		return avecDossier(autorisation, dossierId, (compte, numero) -> {
			Optional<Long> ligne = DossierController.numero(ligneId);
			if (ligne.isEmpty() || demande == null || demande.pointee() == null) {
				return DossierController.introuvable();
			}
			return reponse(rapprochements.pointer(compte, numero, mois, ligne.get(), demande.pointee()));
		});
	}

	@PostMapping("/{mois}")
	public ResponseEntity<Object> marquer(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @PathVariable String mois,
			@RequestBody(required = false) DemandeRapprochement demande) {
		return avecDossier(autorisation, dossierId, (compte, numero) -> reponse(
				rapprochements.marquer(compte, numero, mois, demande == null ? null : demande.soldeReleve())));
	}

	@DeleteMapping("/{mois}")
	public ResponseEntity<Object> rouvrir(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@PathVariable String dossierId, @PathVariable String mois) {
		return avecDossier(autorisation, dossierId,
				(compte, numero) -> reponse(rapprochements.rouvrir(compte, numero, mois)));
	}

	private static ResponseEntity<Object> reponse(ResultatRapprochementBancaire resultat) {
		return switch (resultat.statut()) {
			case OK -> ResponseEntity.ok(resultat.vue());
			case INTROUVABLE -> DossierController.introuvable();
			case INVALIDE -> ResponseEntity.badRequest().body(new ErreurResponse(resultat.message()));
			case ECART, VERROUILLE -> ResponseEntity.status(HttpStatus.CONFLICT)
					.body(new ErreurResponse(resultat.message()));
		};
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
