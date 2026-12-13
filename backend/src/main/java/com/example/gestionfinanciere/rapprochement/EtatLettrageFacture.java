package com.example.gestionfinanciere.rapprochement;

import java.math.BigDecimal;

/**
 * US-26 : état de lettrage d'une facture lettrée, pour la colonne « Lettrage » des listes de factures :
 * « Lettrée » (RG1) ou « Lettrée partiellement » avec le reste dû (RG2, vide si le TTC n'est pas connu).
 * Une facture absente de la liste n'est pas lettrée.
 */
public record EtatLettrageFacture(Long factureId, VueLettrage.EtatPaiement etat, BigDecimal resteDu) {

	static EtatLettrageFacture de(Lettrage lettrage) {
		VueLettrage vue = VueLettrage.de(lettrage);
		return new EtatLettrageFacture(lettrage.getFacture().getId(), vue.etat(), vue.resteDu());
	}

}
