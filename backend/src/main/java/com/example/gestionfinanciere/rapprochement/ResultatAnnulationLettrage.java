package com.example.gestionfinanciere.rapprochement;

// US-26 RG3 : issue de l'annulation d'un lettrage ; message = refus à afficher ; reconciliation = bloc à jour.
public record ResultatAnnulationLettrage(Issue issue, String message, ReconciliationFacture reconciliation) {

	public enum Issue {
		ANNULE,
		// Dossier ou facture introuvable (mêmes droits que le dossier).
		INTROUVABLE,
		// La facture n'a pas de lettrage en cours.
		SANS_LETTRAGE
	}

	static ResultatAnnulationLettrage refuse(Issue issue, String message) {
		return new ResultatAnnulationLettrage(issue, message, null);
	}

}
