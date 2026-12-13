package com.example.gestionfinanciere.rapprochement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * US-26 Un lettrage de la fiche facture : état de paiement (RG1 « Payée », RG2 « Partiellement payée »),
 * reste dû et trop-versé (0 si aucun ; vides si le montant TTC de la facture n'est pas connu), le
 * paiement lettré, qui l'a lettré et, s'il est annulé (RG3), qui l'a annulé.
 */
public record VueLettrage(EtatPaiement etat, BigDecimal montantPaye, BigDecimal resteDu, BigDecimal tropVerse,
		String reference, LocalDate dateOperation, String libelle, String lettrePar, Instant lettreLe,
		String annulePar, Instant annuleLe) {

	public enum EtatPaiement {
		PAYEE,
		PARTIELLEMENT_PAYEE
	}

	/** RG1, RG2 : état de paiement d'une facture de montant TTC donné, après un paiement. */
	static VueLettrage de(Lettrage l) {
		BigDecimal ttc = l.getFacture().getMontantTtc();
		BigDecimal ecart = ttc == null ? null : ttc.subtract(l.getMontantPaye());
		boolean partiel = ecart != null && ecart.signum() > 0;
		return new VueLettrage(partiel ? EtatPaiement.PARTIELLEMENT_PAYEE : EtatPaiement.PAYEE, l.getMontantPaye(),
				ecart == null ? null : ecart.max(BigDecimal.ZERO),
				ecart == null ? null : ecart.negate().max(BigDecimal.ZERO), l.getReference(), l.getDateOperation(),
				l.getLibelle(), l.getLettrePar().getNomAffiche(), l.getLettreLe(),
				l.getAnnulePar() == null ? null : l.getAnnulePar().getNomAffiche(), l.getAnnuleLe());
	}

}
