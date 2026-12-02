package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * US-59 Balance fournisseur (comptes 401) d'un dossier sur une période, prête pour la balance client
 * (US-60, comptes 411). RG1 : une ligne par tiers mouvementé sur la période ; RG2 : solde débiteur ou
 * créditeur et total général ; RG3 : le total égale le solde du compte de la balance générale ;
 * RG4 : chaque tiers porte ses écritures. periode null : aucune écriture dans le dossier.
 */
public record BalanceTiers(String periode, List<JournalEcritures.Periode> periodes, String dossier, String racine,
		List<CompteTiers> comptes, BigDecimal debit, BigDecimal credit, BigDecimal soldeDebiteur,
		BigDecimal soldeCrediteur) {

	// RG1, RG2 : un tiers, ses totaux de la période et son solde (l'autre à zéro).
	public record CompteTiers(String compte, String tiers, BigDecimal debit, BigDecimal credit,
			BigDecimal soldeDebiteur, BigDecimal soldeCrediteur, List<Mouvement> ecritures) {
	}

	// RG4 : une ligne d'écriture du tiers.
	public record Mouvement(LocalDate date, String piece, String libelle, BigDecimal debit, BigDecimal credit) {
	}

}
