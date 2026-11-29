package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * US-49 Grand livre d'un dossier sur une période (« 2026-06 » : un mois ; « 2026 » : l'exercice).
 * RG1 : lignes regroupées par compte, triées par n° de compte puis par date. RG3 : du / au = plage de
 * comptes demandée (vide : tous). dossier : nom du dossier pour le fichier exporté (RG4).
 * Soldes : positifs = débiteurs, négatifs = créditeurs.
 */
public record GrandLivre(String periode, List<JournalEcritures.Periode> periodes, String dossier, String du,
		String au, List<CompteGrandLivre> comptes, BigDecimal totalDebit, BigDecimal totalCredit) {

	// RG2 : solde d'ouverture, mouvements, total débit, total crédit et solde de clôture du compte.
	public record CompteGrandLivre(String numero, String libelle, BigDecimal soldeOuverture,
			List<Mouvement> mouvements, BigDecimal totalDebit, BigDecimal totalCredit, BigDecimal soldeCloture) {
	}

	// RG2 : une ligne d'écriture du compte, avec le solde progressif après elle.
	public record Mouvement(LocalDate date, String piece, String libelle, BigDecimal debit, BigDecimal credit,
			BigDecimal solde) {
	}

}
