package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.util.List;

/**
 * US-50 Balance générale d'un dossier sur une période. RG1 : une ligne par compte mouvementé sur la
 * période. RG2 : sous-totaux par classe de compte, puis total général. RG3 : equilibree si le total des
 * débits égale celui des crédits, sinon ecart. dossier : nom du dossier pour le fichier exporté (RG4).
 */
public record Balance(String periode, List<JournalEcritures.Periode> periodes, String dossier, List<Classe> classes,
		BigDecimal debit, BigDecimal credit, BigDecimal soldeDebiteur, BigDecimal soldeCrediteur, boolean equilibree,
		BigDecimal ecart) {

	// RG2 : comptes d'une classe (premier chiffre du n° de compte) et leur sous-total.
	public record Classe(String classe, String libelle, List<LigneBalance> comptes, BigDecimal debit,
			BigDecimal credit, BigDecimal soldeDebiteur, BigDecimal soldeCrediteur) {
	}

	// RG1 : totaux du compte sur la période et son solde, débiteur ou créditeur (l'autre à zéro).
	public record LigneBalance(String numero, String libelle, BigDecimal debit, BigDecimal credit,
			BigDecimal soldeDebiteur, BigDecimal soldeCrediteur) {
	}

}
