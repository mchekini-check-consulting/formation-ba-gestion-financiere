package com.example.gestionfinanciere.rapprochement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * US-25 Bloc « Réconciliation » de la fiche facture : l'opération bancaire rapprochée (validée par la
 * comptable, ou seulement proposée par Pointéo), son statut, motif et écart. operation vide :
 * « Aucune opération rapprochée ». US-26 : lettrage en cours (vide : « À payer ») et lettrages annulés
 * (RG3, du plus ancien au plus récent).
 */
public record ReconciliationFacture(OperationRapprochee operation, CalculRapprochement.Statut statut,
		CalculRapprochement.Motif motif, BigDecimal ecart, VueRapprochement.Validation validation,
		VueLettrage lettrage, List<VueLettrage> historique) {

	public record OperationRapprochee(String reference, LocalDate date, String libelle, BigDecimal montant) {
	}

	static final ReconciliationFacture AUCUNE = new ReconciliationFacture(null, null, null, null, null, null,
			List.of());

	// Même bloc, avec les lettrages annulés de la facture (RG3).
	ReconciliationFacture avecHistorique(List<VueLettrage> annules) {
		return new ReconciliationFacture(operation, statut, motif, ecart, validation, lettrage, annules);
	}

}
