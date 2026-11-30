package com.example.gestionfinanciere.rapprochement;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * US-25 Bloc « Réconciliation » de la fiche facture : l'opération bancaire rapprochée (validée par la
 * comptable, ou seulement proposée par Pointéo), son statut, motif et écart. operation vide :
 * « Aucune opération rapprochée ».
 */
public record ReconciliationFacture(OperationRapprochee operation, CalculRapprochement.Statut statut,
		CalculRapprochement.Motif motif, BigDecimal ecart, VueRapprochement.Validation validation) {

	public record OperationRapprochee(String reference, LocalDate date, String libelle, BigDecimal montant) {
	}

	static final ReconciliationFacture AUCUNE = new ReconciliationFacture(null, null, null, null, null);

}
