package com.example.gestionfinanciere.rapprochement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.example.gestionfinanciere.facture.Facture;

/**
 * US-25 Rapprochement d'une opération de l'onglet Banque (par sa référence) : statut (RG2), motif et
 * écart si « À vérifier », facture proposée (vide si « Justificatif manquant »), validation si la
 * comptable l'a validé (RG3).
 */
public record VueRapprochement(String reference, CalculRapprochement.Statut statut, CalculRapprochement.Motif motif,
		BigDecimal ecart, FactureProposee facture, Validation validation) {

	// La facture proposée, assez pour la reconnaître et l'ouvrir.
	public record FactureProposee(Long id, Facture.Sens sens, String nomFichier, String numeroFacture,
			String nomTiers, LocalDate dateEmission, BigDecimal montantTtc) {

		static FactureProposee de(Facture f) {
			return new FactureProposee(f.getId(), f.getSens(), f.getNomFichier(), f.getNumeroFacture(),
					f.getNomTiers(), f.getDateEmission(), f.getMontantTtc());
		}

	}

	// RG3 : qui a validé le rapprochement, et quand.
	public record Validation(String validePar, Instant valideLe) {

		static Validation de(Rapprochement r) {
			return new Validation(r.getValidePar().getNomAffiche(), r.getValideLe());
		}

	}

	static VueRapprochement de(CalculRapprochement.Proposition p, Rapprochement valide) {
		return new VueRapprochement(p.transaction().reference(), p.statut(), p.motif(), p.ecart(),
				p.facture() == null ? null : FactureProposee.de(p.facture()),
				valide == null ? null : Validation.de(valide));
	}

}
