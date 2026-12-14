package com.example.gestionfinanciere.facture.lecture;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * US-53 : texte d'une facture. PDF avec texte : lu directement (PDFBox), sans OCR. PDF scanné
 * (sans texte) : pages rendues en image puis OCR. Photo (JPG, PNG) : OCR. Fichier illisible : vide.
 */
@Component
public class ExtracteurTexte {

	static final String PDF = "application/pdf";
	static final String PNG = "image/png";
	// Une facture tient sur peu de pages : on n'envoie pas un long document entier à l'OCR.
	static final int PAGES_MAX = 3;
	// Résolution conseillée pour Tesseract (A4 : 2480 x 3508 points).
	private static final float RESOLUTION = 300;
	// Suffisante pour Azure, avec des images plus légères à envoyer.
	private static final float RESOLUTION_AZURE = 200;

	private final MoteurOcr ocr;

	public ExtracteurTexte(MoteurOcr ocr) {
		this.ocr = ocr;
	}

	// Texte de la facture ; parIa : recopié d'une image par une intelligence artificielle.
	public record TexteLu(String texte, boolean parIa) {

		static final TexteLu AUCUN = new TexteLu("", false);
	}

	public TexteLu texte(byte[] contenu, String typeFichier) {
		if (contenu == null || typeFichier == null) {
			return TexteLu.AUCUN;
		}
		if (PDF.equals(typeFichier)) {
			return textePdf(contenu);
		}
		return typeFichier.startsWith("image/") ? parOcr(ocr.lire(contenu, typeFichier).orElse("")) : TexteLu.AUCUN;
	}

	private TexteLu parOcr(String texte) {
		return new TexteLu(texte, !texte.isEmpty() && ocr.parIa());
	}

	// Page de facture prête à envoyer à Azure. Jamais son contenu dans les logs (toString).
	record PageImage(String type, byte[] contenu) {

		@Override
		public boolean equals(Object autre) {
			return autre instanceof PageImage page && type.equals(page.type) && Arrays.equals(contenu, page.contenu);
		}

		@Override
		public int hashCode() {
			return 31 * type.hashCode() + Arrays.hashCode(contenu);
		}

		@Override
		public String toString() {
			return "PageImage[" + type + ", " + contenu.length + " octets]";
		}
	}

	// Images de la facture : la photo telle quelle, ou les pages du PDF. Fichier illisible : aucune.
	List<PageImage> pages(byte[] contenu, String typeFichier) {
		if (contenu == null || typeFichier == null) {
			return List.of();
		}
		if (!PDF.equals(typeFichier)) {
			return typeFichier.startsWith("image/") ? List.of(new PageImage(typeFichier, contenu)) : List.of();
		}
		List<PageImage> pages = new ArrayList<>();
		try (PDDocument document = Loader.loadPDF(contenu)) {
			PDFRenderer rendu = new PDFRenderer(document);
			int total = document.getNumberOfPages();
			for (int i = 0; i < Math.min(total, PAGES_MAX); i++) {
				// Long document : les premières pages et la dernière, qui porte souvent les totaux.
				int page = i == PAGES_MAX - 1 ? total - 1 : i;
				ByteArrayOutputStream png = new ByteArrayOutputStream();
				ImageIO.write(rendu.renderImageWithDPI(page, RESOLUTION_AZURE, ImageType.RGB), "png", png);
				pages.add(new PageImage(PNG, png.toByteArray()));
			}
			return pages;
		} catch (IOException e) {
			return List.of();
		}
	}

	private TexteLu textePdf(byte[] contenu) {
		try (PDDocument document = Loader.loadPDF(contenu)) {
			String texte = new PDFTextStripper().getText(document);
			if (!texte.isBlank()) {
				return new TexteLu(texte, false);
			}
			StringBuilder lu = new StringBuilder();
			PDFRenderer rendu = new PDFRenderer(document);
			for (int page = 0; page < Math.min(document.getNumberOfPages(), PAGES_MAX); page++) {
				BufferedImage image = rendu.renderImageWithDPI(page, RESOLUTION, ImageType.GRAY);
				ByteArrayOutputStream png = new ByteArrayOutputStream();
				ImageIO.write(image, "png", png);
				ocr.lire(png.toByteArray(), PNG).ifPresent(texteOcr -> lu.append(texteOcr).append('\n'));
			}
			return parOcr(lu.toString());
		} catch (IOException e) {
			// PDF abîmé ou protégé : rien à lire.
			return TexteLu.AUCUN;
		}
	}

}
