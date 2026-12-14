package com.example.gestionfinanciere.banque;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureRepository;

/**
 * Bouchon bancaire, paiements des factures (démonstration du lettrage, US-25 / US-26) : en plus des
 * opérations fixes de BouchonTransactions, un paiement simulé en face de chaque facture du dossier dont
 * le montant TTC et la date sont connus (lue ou corrigée, même pas encore validée). Montant exact, même
 * tiers, 3 jours après la facture (jamais dans le futur) : sortie pour un achat, entrée pour une vente.
 * Recalculé à chaque appel (rien en base) : suit les corrections de la facture.
 *
 * Les factures du jeu de démonstration (fichier « demo-… ») n'en reçoivent pas : elles ont déjà leur
 * paiement parmi les opérations fixes. Même réglage que BouchonTransactions (pointeo.bouchon-bancaire :
 * local, dev et qualif ; jamais en preprod ni en prod).
 */
@Component
@ConditionalOnProperty(name = "pointeo.bouchon-bancaire", havingValue = "true")
public class BouchonPaiementsFactures implements FournisseurTransactions {

	/** Début de la référence de ces paiements (US-30 : stable, liée à la facture). */
	public static final String PREFIXE_REFERENCE = "bouchon-facture-";
	/** Fichiers du jeu de démonstration (demo/PlanDemo), déjà payés par les opérations fixes. */
	public static final String PREFIXE_DEMO = "demo-";
	static final int JOURS_APRES_FACTURE = 3;
	private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

	private final FactureRepository factures;
	private final Clock horloge;

	public BouchonPaiementsFactures(FactureRepository factures, Clock horloge) {
		this.factures = factures;
		this.horloge = horloge;
	}

	@Override
	public List<Transaction> transactions(Dossier dossier) {
		LocalDate aujourdhui = LocalDate.ofInstant(horloge.instant(), PARIS);
		return factures.findByDossierId(dossier.getId()).stream()
				.map(facture -> paiement(facture, aujourdhui)).flatMap(Optional::stream).toList();
	}

	// Paiement simulé d'une facture ; vide si son montant TTC ou sa date manque, ou si elle est du jeu de démo.
	static Optional<Transaction> paiement(Facture facture, LocalDate aujourdhui) {
		if (facture.getMontantTtc() == null || facture.getMontantTtc().signum() <= 0
				|| facture.getDateEmission() == null || facture.getSens() == null
				|| (facture.getNomFichier() != null && facture.getNomFichier().startsWith(PREFIXE_DEMO))) {
			return Optional.empty();
		}
		LocalDate date = facture.getDateEmission().plusDays(JOURS_APRES_FACTURE);
		if (date.isAfter(aujourdhui)) {
			date = aujourdhui;
		}
		boolean achat = facture.getSens() == Facture.Sens.ACHAT;
		String tiers = facture.getNomTiers() == null ? "" : facture.getNomTiers().strip();
		return Optional.of(new Transaction(PREFIXE_REFERENCE + facture.getId(), date,
				libelle(achat, tiers, facture.getNumeroFacture()), tiers, facture.getMontantTtc(),
				achat ? Transaction.Sens.SORTIE : Transaction.Sens.ENTREE, Transaction.Source.BOUCHON));
	}

	// « PRLV SEPA EDF - Facture F-12 » (achat) ou « VIR Cabinet Martin Conseil - Facture 0042 » (vente).
	static String libelle(boolean achat, String tiers, String numero) {
		StringBuilder libelle = new StringBuilder(achat ? "PRLV SEPA" : "VIR");
		if (!tiers.isEmpty()) {
			libelle.append(' ').append(tiers);
		}
		if (numero != null && !numero.isBlank()) {
			libelle.append(" - Facture ").append(numero.strip());
		}
		return libelle.toString();
	}

}
