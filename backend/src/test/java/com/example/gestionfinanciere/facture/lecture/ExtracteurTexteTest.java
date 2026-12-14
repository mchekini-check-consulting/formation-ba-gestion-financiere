package com.example.gestionfinanciere.facture.lecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Optional;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;

class ExtracteurTexteTest {

	private final MoteurOcr ocr = mock(MoteurOcr.class);
	private final ExtracteurTexte extracteur = new ExtracteurTexte(ocr);

	private static byte[] exemple(String nom) throws IOException {
		try (InputStream flux = ExtracteurTexteTest.class.getResourceAsStream("/exemples/" + nom)) {
			return flux.readAllBytes();
		}
	}

	private static byte[] pdfSansTexte(int pages) throws IOException {
		try (PDDocument document = new PDDocument()) {
			for (int i = 0; i < pages; i++) {
				document.addPage(new PDPage());
			}
			ByteArrayOutputStream sortie = new ByteArrayOutputStream();
			document.save(sortie);
			return sortie.toByteArray();
		}
	}

	// CA1 : la facture EDF d'exemple est un PDF texte : lue sans OCR, champs retrouvés.
	@Test
	void pdfTexteSansOcr() throws IOException {
		String texte = extracteur.texte(exemple("facture-electricite-octobre.pdf"), "application/pdf").texte();

		assertTrue(texte.contains("F-2026-0611"));
		ResultatLecture lu = AnalyseurFacture.analyser(texte);
		assertEquals("EDF", lu.nomTiers());
		assertEquals(LocalDate.of(2026, 6, 12), lu.dateEmission());
		assertEquals(0, lu.montantTtc().compareTo(new java.math.BigDecimal("186.40")));
		verify(ocr, never()).lire(any(), any());
	}

	// PDF scanné (pages sans texte) : chaque page, 3 au plus, passe par l'OCR.
	@Test
	void pdfScanne() throws IOException {
		when(ocr.lire(any(), eq("image/png"))).thenReturn(Optional.of("Total TTC 12,00"));

		String texte = extracteur.texte(pdfSansTexte(4), "application/pdf").texte();

		verify(ocr, times(ExtracteurTexte.PAGES_MAX)).lire(any(), eq("image/png"));
		assertTrue(texte.contains("Total TTC 12,00"));
	}

	// Lu par une IA : seulement si le moteur en est une et qu'il a trouvé du texte ; jamais un PDF avec texte.
	@Test
	void texteLuParIa() throws IOException {
		byte[] png = { 1 };
		when(ocr.lire(any(), eq("image/png"))).thenReturn(Optional.of("TOTAL 4,50"));
		when(ocr.lire(any(), eq("image/gif"))).thenReturn(Optional.empty());
		assertFalse(extracteur.texte(png, "image/png").parIa());

		when(ocr.parIa()).thenReturn(true);
		assertTrue(extracteur.texte(png, "image/png").parIa());
		assertTrue(extracteur.texte(pdfSansTexte(1), "application/pdf").parIa());
		assertFalse(extracteur.texte(png, "image/gif").parIa());
		assertFalse(extracteur.texte(exemple("facture-electricite-octobre.pdf"), "application/pdf").parIa());
	}

	// Images pour Azure : photo telle quelle, pages du PDF (3 au plus) ; fichier illisible : aucune.
	@Test
	void pagesPourAzure() throws IOException {
		byte[] png = { 1, 2 };
		ExtracteurTexte.PageImage photo = new ExtracteurTexte.PageImage("image/png", png);
		assertEquals(java.util.List.of(photo), extracteur.pages(png, "image/png"));
		assertEquals(photo.hashCode(), extracteur.pages(png, "image/png").get(0).hashCode());
		assertEquals("PageImage[image/png, 2 octets]", photo.toString());
		assertEquals(1, extracteur.pages(exemple("facture-electricite-octobre.pdf"), "application/pdf").size());
		assertEquals(ExtracteurTexte.PAGES_MAX, extracteur.pages(pdfSansTexte(5), "application/pdf").size());
		assertTrue(extracteur.pages(png, "application/pdf").isEmpty());
		assertTrue(extracteur.pages(png, "text/plain").isEmpty());
		assertTrue(extracteur.pages(null, "image/png").isEmpty());
		assertTrue(extracteur.pages(png, null).isEmpty());
	}

	// Photo : OCR ; OCR sans résultat, PDF abîmé, type inconnu ou fichier absent : aucun texte.
	@Test
	void imageEtCasSansTexte() {
		byte[] png = "PNG".getBytes(StandardCharsets.US_ASCII);
		when(ocr.lire(png, "image/png")).thenReturn(Optional.of("TOTAL 4,50"));
		assertEquals("TOTAL 4,50", extracteur.texte(png, "image/png").texte());

		when(ocr.lire(png, "image/jpeg")).thenReturn(Optional.empty());
		assertEquals("", extracteur.texte(png, "image/jpeg").texte());
		assertEquals("", extracteur.texte("pas un pdf".getBytes(StandardCharsets.US_ASCII), "application/pdf").texte());
		assertEquals("", extracteur.texte(png, "text/plain").texte());
		assertEquals("", extracteur.texte(null, "image/png").texte());
		assertEquals("", extracteur.texte(png, null).texte());
	}

}
