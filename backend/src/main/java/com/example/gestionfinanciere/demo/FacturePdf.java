package com.example.gestionfinanciere.demo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.InformationsFacture;

/**
 * Jeu de démonstration : fichier PDF d'une facture, pour l'aperçu et le téléchargement (US-13). Marqué
 * « Document de démonstration » ; un fichier illisible n'a qu'un texte sans information de facture.
 */
final class FacturePdf {

	private static final DateTimeFormatter JJMMAAAA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
	private static final float MARGE = 60;
	private static final float HAUT = 780;
	private static final float INTERLIGNE = 18;
	private static final float TAILLE = 12;
	// Entreprise du dossier sur les factures de démonstration (émettrice des ventes, cliente des achats).
	static final String ENTREPRISE = "Votre entreprise";
	private static final String MENTION = "Document de démonstration Pointéo, sans valeur comptable";

	private FacturePdf() {
	}

	static byte[] contenu(PlanDemo.FactureDemo facture) {
		return pdf(lignes(facture));
	}

	static List<String> lignes(PlanDemo.FactureDemo facture) {
		InformationsFacture i = facture.informations();
		if (i == null) {
			return List.of("Ticket de caisse froissé", MENTION);
		}
		String emetteur = facture.sens() == Facture.Sens.ACHAT ? i.nomTiers() : ENTREPRISE;
		String destinataire = facture.sens() == Facture.Sens.ACHAT ? ENTREPRISE : i.nomTiers();
		return List.of(emetteur, "Facture n° " + i.numeroFacture(), "Date : " + i.dateEmission().format(JJMMAAAA),
				"Client : " + destinataire, "", "Montant HT : " + euros(i.montantHt()),
				"TVA " + i.tauxTva().stripTrailingZeros().toPlainString().replace('.', ',') + " % : "
						+ euros(i.montantTva()),
				"Total TTC : " + euros(i.montantTtc()), "", MENTION);
	}

	// 1440.00 -> « 1440,00 € » (sans espace fine : la police standard du PDF ne l'a pas).
	static String euros(BigDecimal montant) {
		return montant.setScale(2).toPlainString().replace('.', ',') + " €";
	}

	private static byte[] pdf(List<String> lignes) {
		try (PDDocument document = new PDDocument(); ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
			PDPage page = new PDPage(PDRectangle.A4);
			document.addPage(page);
			try (PDPageContentStream texte = new PDPageContentStream(document, page)) {
				texte.beginText();
				texte.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), TAILLE);
				texte.setLeading(INTERLIGNE);
				texte.newLineAtOffset(MARGE, HAUT);
				for (String ligne : lignes) {
					texte.showText(ligne);
					texte.newLine();
				}
				texte.endText();
			}
			document.save(sortie);
			return sortie.toByteArray();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
