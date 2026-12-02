package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * US-48 État de rapprochement d'un mois (onglet « Rapprochement », section « Contrôle du relevé
 * bancaire · compte 512 »). RG2 : solde du compte 512 au dernier jour du mois ; l'écart est calculé
 * par l'écran avec le solde saisi. RG3 : lignes du 512 du mois, « Pointées » ou non. RG4 : mois
 * rapproché (le, par) ; exporte : écritures du mois exportées, plus rien n'est modifiable.
 * mois vide : le dossier n'a encore aucune écriture.
 */
public record VueRapprochementBancaire(String mois, List<JournalEcritures.Periode> moisDisponibles,
		LocalDate finDeMois, BigDecimal solde512, BigDecimal soldeReleve, List<Ligne> lignes, int pointees,
		int nonPointees, Instant rapprocheLe, String rapprochePar, boolean exporte) {

	// Une ligne du compte 512 du mois.
	public record Ligne(Long id, LocalDate date, String libelle, BigDecimal debit, BigDecimal credit,
			boolean pointee) {
	}

}
