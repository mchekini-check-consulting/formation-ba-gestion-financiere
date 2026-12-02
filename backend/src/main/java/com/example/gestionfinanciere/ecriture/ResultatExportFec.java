package com.example.gestionfinanciere.ecriture;

// US-40 Issue d'un export FEC ; message = refus à afficher ; export = fichier et compteurs.
public record ResultatExportFec(Statut statut, String message, ExportFec export) {

	public enum Statut {
		EXPORTE, INVALIDE, DOSSIER_INTROUVABLE
	}

	static ResultatExportFec exporte(ExportFec export) {
		return new ResultatExportFec(Statut.EXPORTE, null, export);
	}

	static ResultatExportFec refus(Statut statut, String message) {
		return new ResultatExportFec(statut, message, null);
	}

}
