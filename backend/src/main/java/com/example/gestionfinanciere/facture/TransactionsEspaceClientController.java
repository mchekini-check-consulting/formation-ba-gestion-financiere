package com.example.gestionfinanciere.facture;

import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.gestionfinanciere.banque.TransactionService;
import com.example.gestionfinanciere.compte.ResultatSession;
import com.example.gestionfinanciere.compte.SessionController;
import com.example.gestionfinanciere.compte.SessionService;

// US-61 Transactions de l'entreprise du dirigeant (page « Banque » de l'espace client), exposées par le
// gateway sous /backend/espace-client/transactions ; mêmes droits que l'espace client (US-07), en
// lecture seule (RG4) :
//   GET /espace-client/transactions?entreprise=<id>   [{reference, date, libelle, tiers, montant, sens, source}],
//                                                     les plus récentes d'abord ; l'entreprise sélectionnée
//                                                     (US-17, RG5), la première sans
@RestController
@RequestMapping("/espace-client/transactions")
public class TransactionsEspaceClientController {

	private final TransactionService transactions;
	private final EntreprisesDirigeant entreprises;
	private final SessionService sessions;

	public TransactionsEspaceClientController(TransactionService transactions, EntreprisesDirigeant entreprises,
			SessionService sessions) {
		this.transactions = transactions;
		this.entreprises = entreprises;
		this.sessions = sessions;
	}

	@GetMapping
	public ResponseEntity<Object> lister(
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
			@RequestParam(value = EspaceClientController.PARAMETRE_ENTREPRISE, required = false) String entreprise) {
		ResultatSession session = sessions.consulter(SessionController.jeton(autorisation));
		ResponseEntity<Object> refus = EspaceClientController.refus(session);
		if (refus != null) {
			return refus;
		}
		Optional<Long> dossier = entreprises.choisir(session.compte(), entreprise);
		if (dossier.isEmpty()) {
			return EspaceClientController.sansEntreprise(entreprise);
		}
		return transactions.duDirigeant(session.compte(), dossier.get())
				.<ResponseEntity<Object>>map(ResponseEntity::ok)
				.orElseGet(() -> EspaceClientController.sansEntreprise(entreprise));
	}

}
