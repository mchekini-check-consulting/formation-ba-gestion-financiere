package com.example.gestionfinanciere.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.InformationsFacture;

class FacturePdfTest {

	private static final InformationsFacture MAIRIE = new InformationsFacture("CLIENT", "Mairie de Lyon", "F-2026-014",
			LocalDate.of(2026, 11, 19), new BigDecimal("1200.00"), new BigDecimal("240.00"), new BigDecimal("20"),
			new BigDecimal("1440.00"), "706");

	private static String texte(byte[] pdf) throws IOException {
		try (PDDocument document = Loader.loadPDF(pdf)) {
			return new PDFTextStripper().getText(document);
		}
	}

	@Test
	void factureDeVente() throws IOException {
		PlanDemo.FactureDemo vente = new PlanDemo.FactureDemo(Facture.Sens.VENTE, "demo-f-2026-014.pdf",
				MAIRIE.dateEmission(), MAIRIE, Facture.Statut.TRAITEE, null, Set.of());

		byte[] pdf = FacturePdf.contenu(vente);

		assertEquals("%PDF-", new String(pdf, 0, 5, java.nio.charset.StandardCharsets.US_ASCII));
		String texte = texte(pdf);
		assertTrue(texte.contains("Facture n° F-2026-014"));
		assertTrue(texte.contains("Client : Mairie de Lyon"));
		assertTrue(texte.contains("TVA 20 % : 240,00 €"));
		assertTrue(texte.contains("Total TTC : 1440,00 €"));
	}

	@Test
	void factureDAchatEtIllisible() throws IOException {
		InformationsFacture edf = new InformationsFacture("FOURNISSEUR", "EDF", "EDF-261207",
				LocalDate.of(2026, 11, 25), new BigDecimal("155.33"), new BigDecimal("31.07"), new BigDecimal("5.5"),
				new BigDecimal("186.40"), "606");
		PlanDemo.FactureDemo achat = new PlanDemo.FactureDemo(Facture.Sens.ACHAT, "demo-edf.pdf", edf.dateEmission(),
				edf, Facture.Statut.TRAITEE, null, Set.of());
		assertEquals("EDF", FacturePdf.lignes(achat).get(0));
		assertTrue(FacturePdf.lignes(achat).contains("TVA 5,5 % : 31,07 €"));

		PlanDemo.FactureDemo illisible = new PlanDemo.FactureDemo(Facture.Sens.ACHAT, "demo-ticket.pdf",
				edf.dateEmission(), null, Facture.Statut.RECUE, null, Set.of());
		assertTrue(texte(FacturePdf.contenu(illisible)).contains("Ticket de caisse"));
		assertEquals("12,50 €", FacturePdf.euros(new BigDecimal("12.5")));
	}

}
