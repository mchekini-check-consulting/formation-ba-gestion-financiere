package com.example.gestionfinanciere.rapprochement;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.facture.Facture;

/**
 * US-25 Propositions de rapprochement entre les opérations bancaires et les factures d'un dossier.
 * RG1 : une facture du même montant, à 10 jours près, avec le nom du tiers dans le libellé (ou le tiers
 * de l'opération). Une sortie se rapproche d'une facture d'achat, une entrée d'une facture de vente ;
 * seules les factures dont le montant TTC et la date sont connus sont proposées.
 * RG2 : « Rapprochée » ; « À vérifier » (écart de montant, tiers absent du libellé, ou facture aux
 * informations à vérifier : confiance de lecture sous 80 %, US-53) ; « Justificatif manquant ».
 * Une facture n'est proposée qu'à une opération : les meilleures correspondances d'abord.
 */
public final class CalculRapprochement {

	static final int JOURS_MAX = 10;

	public enum Statut {
		RAPPROCHEE,
		A_VERIFIER,
		JUSTIFICATIF_MANQUANT
	}

	// RG2 : raison du statut « À vérifier ».
	public enum Motif {
		ECART_MONTANT,
		TIERS_ABSENT,
		FACTURE_A_VERIFIER
	}

	/**
	 * Proposition pour une opération : facture vide si « Justificatif manquant » ; ecart = montant de
	 * la facture moins celui de l'opération (CA2 : 1 500 − 1 480 = 20). validee : rapprochement déjà
	 * validé par la comptable (RG3), alors toujours « Rapprochée ».
	 */
	public record Proposition(Transaction transaction, Statut statut, Motif motif, BigDecimal ecart, Facture facture,
			boolean validee) {
	}

	// Rang d'une correspondance : plus il est petit, meilleure elle est.
	private record Candidat(Transaction transaction, Facture facture, int rang, BigDecimal ecart, long jours) {
	}

	private static final int RANG_EXACT = 0;
	private static final int RANG_TIERS_ABSENT = 1;
	private static final int RANG_ECART = 2;

	private static final Comparator<Candidat> MEILLEURS_D_ABORD = Comparator.comparingInt(Candidat::rang)
			.thenComparing(c -> c.ecart().abs()).thenComparingLong(Candidat::jours)
			.thenComparing(c -> c.transaction().date()).thenComparing(c -> c.transaction().reference())
			.thenComparing(c -> c.facture().getId(), Comparator.nullsLast(Comparator.naturalOrder()));

	private CalculRapprochement() {
	}

	/**
	 * Une proposition par opération, dans l'ordre des opérations. validees : facture rapprochée et
	 * validée de chaque opération (par référence) ; ces factures ne sont plus proposées ailleurs.
	 */
	public static List<Proposition> proposer(List<Transaction> transactions, List<Facture> factures,
			Map<String, Facture> validees) {
		Map<String, Proposition> propositions = new LinkedHashMap<>();
		Set<Long> facturesPrises = new HashSet<>();
		validees.values().forEach(f -> facturesPrises.add(f.getId()));
		for (Transaction t : transactions) {
			Facture facture = validees.get(t.reference());
			if (facture != null) {
				propositions.put(t.reference(), new Proposition(t, Statut.RAPPROCHEE, null, ecart(t, facture),
						facture, true));
			}
		}
		List<Candidat> candidats = new ArrayList<>();
		for (Transaction t : transactions) {
			if (propositions.containsKey(t.reference())) {
				continue;
			}
			for (Facture f : factures) {
				if (!facturesPrises.contains(f.getId())) {
					candidat(t, f).ifPresent(candidats::add);
				}
			}
		}
		candidats.sort(MEILLEURS_D_ABORD);
		for (Candidat c : candidats) {
			if (!propositions.containsKey(c.transaction().reference()) && facturesPrises.add(c.facture().getId())) {
				propositions.put(c.transaction().reference(), proposition(c));
			}
		}
		return transactions.stream().map(t -> propositions.getOrDefault(t.reference(),
				new Proposition(t, Statut.JUSTIFICATIF_MANQUANT, null, null, null, false))).toList();
	}

	private static Optional<Candidat> candidat(Transaction t, Facture f) {
		if (!sensCompatible(t, f) || f.getMontantTtc() == null || f.getDateEmission() == null) {
			return Optional.empty();
		}
		long jours = Math.abs(ChronoUnit.DAYS.between(f.getDateEmission(), t.date()));
		if (jours > JOURS_MAX) {
			return Optional.empty();
		}
		boolean memeMontant = f.getMontantTtc().compareTo(t.montant()) == 0;
		boolean tiers = tiersReconnu(t, f.getNomTiers());
		int rang;
		if (memeMontant && tiers) {
			rang = RANG_EXACT;
		} else if (memeMontant) {
			rang = RANG_TIERS_ABSENT;
		} else if (tiers) {
			rang = RANG_ECART;
		} else {
			return Optional.empty();
		}
		return Optional.of(new Candidat(t, f, rang, ecart(t, f), jours));
	}

	private static Proposition proposition(Candidat c) {
		Motif motif = switch (c.rang()) {
			case RANG_EXACT -> c.facture().isLectureAVerifier() ? Motif.FACTURE_A_VERIFIER : null;
			case RANG_TIERS_ABSENT -> Motif.TIERS_ABSENT;
			default -> Motif.ECART_MONTANT;
		};
		Statut statut = motif == null ? Statut.RAPPROCHEE : Statut.A_VERIFIER;
		return new Proposition(c.transaction(), statut, motif, c.ecart(), c.facture(), false);
	}

	private static BigDecimal ecart(Transaction t, Facture f) {
		return f.getMontantTtc() == null ? null : f.getMontantTtc().subtract(t.montant());
	}

	// Sortie d'argent : facture fournisseur (achat) ; entrée : facture client (vente).
	static boolean sensCompatible(Transaction t, Facture f) {
		return t.sens() == Transaction.Sens.SORTIE ? f.getSens() == Facture.Sens.ACHAT
				: f.getSens() == Facture.Sens.VENTE;
	}

	/**
	 * RG1 : le nom du tiers de la facture figure dans le libellé de l'opération, mot pour mot (sans
	 * tenir compte des majuscules, des accents ni de la ponctuation). Accepté aussi : le tiers de
	 * l'opération et celui de la facture se contiennent l'un l'autre (« EDF » et « EDF SA »).
	 */
	static boolean tiersReconnu(Transaction t, String nomTiers) {
		String tiers = normaliser(nomTiers);
		if (tiers.isEmpty()) {
			return false;
		}
		if (contientMots(normaliser(t.libelle()), tiers)) {
			return true;
		}
		String tiersOperation = normaliser(t.tiers());
		return !tiersOperation.isEmpty()
				&& (contientMots(tiersOperation, tiers) || contientMots(tiers, tiersOperation));
	}

	static String normaliser(String texte) {
		if (texte == null) {
			return "";
		}
		// Sans expression régulière (contrôle SonarQube) : accents retirés, minuscules, puis lettres et
		// chiffres gardés, chaque suite d'autres caractères remplacée par un seul espace.
		StringBuilder sansAccents = new StringBuilder();
		Normalizer.normalize(texte, Normalizer.Form.NFD).codePoints().filter(c -> !estAccent(c))
				.forEach(sansAccents::appendCodePoint);
		StringBuilder resultat = new StringBuilder();
		boolean separateur = false;
		for (char c : sansAccents.toString().toLowerCase(Locale.ROOT).toCharArray()) {
			if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
				if (separateur && !resultat.isEmpty()) {
					resultat.append(' ');
				}
				resultat.append(c);
				separateur = false;
			} else {
				separateur = true;
			}
		}
		return resultat.toString();
	}

	// Accent ou autre signe diacritique séparé de sa lettre par la décomposition NFD.
	private static boolean estAccent(int codePoint) {
		int type = Character.getType(codePoint);
		return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
				|| type == Character.ENCLOSING_MARK;
	}

	private static boolean contientMots(String texte, String mots) {
		return (" " + texte + " ").contains(" " + mots + " ");
	}

}
