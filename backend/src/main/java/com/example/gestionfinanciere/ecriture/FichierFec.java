package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * US-40 RG1 Fichier des écritures comptables (FEC, article A47 A-1 du livre des procédures fiscales) :
 * une ligne d'en-tête puis une ligne par ligne d'écriture, 18 colonnes séparées par une tabulation,
 * dates AAAAMMJJ, montants avec une virgule. Nom : SIREN + « FEC » + date de fin de période.
 */
final class FichierFec {

	static final List<String> COLONNES = List.of("JournalCode", "JournalLib", "EcritureNum", "EcritureDate",
			"CompteNum", "CompteLib", "CompAuxNum", "CompAuxLib", "PieceRef", "PieceDate", "EcritureLib", "Debit",
			"Credit", "EcritureLet", "DateLet", "ValidDate", "Montantdevise", "Idevise");

	private static final String SEPARATEUR = "\t";
	private static final String FIN_DE_LIGNE = "\r\n";
	private static final DateTimeFormatter AAAAMMJJ = DateTimeFormatter.BASIC_ISO_DATE;
	private static final Map<Ecriture.Journal, String> JOURNAUX = Map.of(Ecriture.Journal.AC, "Achats",
			Ecriture.Journal.VT, "Ventes", Ecriture.Journal.BQ, "Banque");

	private FichierFec() {
	}

	// « 812345679FEC20260630.txt ».
	static String nom(String siren, LocalDate finDePeriode) {
		return siren + "FEC" + AAAAMMJJ.format(finDePeriode) + ".txt";
	}

	/**
	 * Contenu du fichier ; libelles : libellés des comptes du plan du dossier ; validation : date à
	 * laquelle les écritures deviennent définitives (celle de l'export, RG2).
	 */
	static String contenu(List<Ecriture> ecritures, Map<String, String> libelles, LocalDate validation) {
		StringBuilder fichier = new StringBuilder(String.join(SEPARATEUR, COLONNES)).append(FIN_DE_LIGNE);
		for (Ecriture ecriture : ecritures) {
			for (LigneEcriture ligne : ecriture.getLignes()) {
				fichier.append(String.join(SEPARATEUR, colonnes(ecriture, ligne, libelles, validation)))
						.append(FIN_DE_LIGNE);
			}
		}
		return fichier.toString();
	}

	private static List<String> colonnes(Ecriture ecriture, LigneEcriture ligne, Map<String, String> libelles,
			LocalDate validation) {
		String date = AAAAMMJJ.format(ecriture.getDateEcriture());
		String piece = ecriture.getNumeroPiece() == null ? String.valueOf(ecriture.getId())
				: ecriture.getNumeroPiece();
		return List.of(ecriture.getJournal().name(), JOURNAUX.get(ecriture.getJournal()),
				String.valueOf(ecriture.getId()), date, texte(ligne.getNumeroCompte()),
				texte(libelles.getOrDefault(ligne.getNumeroCompte(), "")), "", "", texte(piece), date,
				texte(ligne.getLibelle()), montant(ligne.getDebit()), montant(ligne.getCredit()), "", "",
				AAAAMMJJ.format(validation), "", "");
	}

	// « 1234,50 » : 2 décimales, virgule, sans séparateur de milliers.
	static String montant(BigDecimal montant) {
		return montant.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
	}

	// Une tabulation ou un retour à la ligne dans un libellé décalerait les colonnes.
	static String texte(String valeur) {
		return valeur == null ? "" : valeur.replaceAll("[\\t\\r\\n]+", " ").trim();
	}

}
