package com.example.gestionfinanciere.ecriture;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.compte.Compte;

// US-40 RG1 : fichier FEC, 18 colonnes séparées par une tabulation, une ligne par ligne d'écriture.
class FichierFecTest {

	private final Cabinet cabinet = new Cabinet("Cabinet Test", "123456789", 120, null, Instant.EPOCH, Instant.EPOCH);
	private final Compte lucie = Compte.administrateurDe(cabinet, "lucie@cabinet-test.fr", "x", "Lucie Moreau");

	@Test
	void nom() {
		assertEquals("812345679FEC20260630.txt", FichierFec.nom("812345679", LocalDate.of(2026, 6, 30)));
	}

	@Test
	void contenu() {
		Ecriture edf = Ecriture.achat(42L, 5L);
		edf.remplir(CalculEcriture.achat(new PieceAchat("EDF", "F-2026-0611", LocalDate.of(2026, 6, 12),
				new BigDecimal("1155.33"), List.of(new PieceAchat.TvaDuTaux(new BigDecimal("20"), new BigDecimal("231.07"))),
				new BigDecimal("1386.40"), "6061")), lucie, Instant.EPOCH);
		ReflectionTestUtils.setField(edf, "id", 7L);
		Ecriture banque = Ecriture.operation(42L, 9L);
		banque.remplir(new CalculEcriture.Resultat(LocalDate.of(2026, 6, 3), null, "Frais\ttenue de compte",
				List.of(new CalculEcriture.Ligne("627", "Frais\ttenue de compte", new BigDecimal("8"), BigDecimal.ZERO),
						new CalculEcriture.Ligne("512", "Frais\ttenue de compte", BigDecimal.ZERO, new BigDecimal("8")))),
				lucie, Instant.EPOCH);
		ReflectionTestUtils.setField(banque, "id", 8L);

		String[] lignes = FichierFec.contenu(List.of(edf, banque),
				Map.of("6061", "Fournitures non stockables", "401", "Fournisseurs"), LocalDate.of(2026, 7, 1))
				.split("\r\n");

		assertEquals(1 + 3 + 2, lignes.length);
		assertEquals(String.join("\t", FichierFec.COLONNES), lignes[0]);
		assertEquals(18, lignes[1].split("\t", -1).length);
		assertEquals(List.of("AC", "Achats", "7", "20260612", "6061", "Fournitures non stockables", "", "", "F-2026-0611",
				"20260612", "EDF F-2026-0611", "1155,33", "0,00", "", "", "20260701", "", ""),
				List.of(lignes[1].split("\t", -1)));
		// Compte absent du plan : libellé vide ; pièce sans numéro : n° de l'écriture ; tabulation retirée.
		assertEquals(List.of("BQ", "Banque", "8", "20260603", "627", "", "", "", "8", "20260603",
				"Frais tenue de compte", "8,00", "0,00", "", "", "20260701", "", ""), List.of(lignes[4].split("\t", -1)));
	}

	@Test
	void texteEtMontant() {
		assertEquals("", FichierFec.texte(null));
		assertEquals("a b", FichierFec.texte(" a\r\n\tb "));
		assertEquals("1234,50", FichierFec.montant(new BigDecimal("1234.5")));
	}

}
