package com.example.gestionfinanciere.rapprochement;

// US-25 RG3 : issue de la validation d'un rapprochement ; message = refus à afficher ; rapprochement = ligne à jour.
public record ResultatRapprochement(Issue issue, String message, VueRapprochement rapprochement) {

	public enum Issue {
		VALIDE,
		// Dossier ou opération introuvable (mêmes droits que le dossier).
		INTROUVABLE,
		// Aucune facture proposée (« Justificatif manquant »).
		SANS_FACTURE,
		DEJA_VALIDE
	}

	static ResultatRapprochement refuse(Issue issue, String message) {
		return new ResultatRapprochement(issue, message, null);
	}

}
