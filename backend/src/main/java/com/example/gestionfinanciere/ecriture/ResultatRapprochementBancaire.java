package com.example.gestionfinanciere.ecriture;

// US-48 Issue d'un pointage, d'un « Marquer comme rapproché » ou d'une réouverture.
public record ResultatRapprochementBancaire(Statut statut, VueRapprochementBancaire vue, String message) {

	public enum Statut {
		OK,
		// Dossier inaccessible, mois mal écrit ou ligne qui n'est pas du 512 de ce mois.
		INTROUVABLE,
		// Solde du relevé mal saisi.
		INVALIDE,
		// RG4 / CA3 : écart restant non nul.
		ECART,
		// RG4 : mois rapproché (à rouvrir) ou écritures exportées.
		VERROUILLE
	}

	static ResultatRapprochementBancaire ok(VueRapprochementBancaire vue) {
		return new ResultatRapprochementBancaire(Statut.OK, vue, null);
	}

	static ResultatRapprochementBancaire refus(Statut statut, String message) {
		return new ResultatRapprochementBancaire(statut, null, message);
	}

}
