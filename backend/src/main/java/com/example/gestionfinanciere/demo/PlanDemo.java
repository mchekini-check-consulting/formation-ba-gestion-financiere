package com.example.gestionfinanciere.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.example.gestionfinanciere.banque.DemandeValidation;
import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.facture.ChampFacture;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.InformationsFacture;
import com.example.gestionfinanciere.facture.lecture.ResultatLecture;

/**
 * Jeu de démonstration (dev) : ce qu'on ajoute à un dossier, calculé sans base à partir des transactions du
 * bouchon bancaire (US-58), pour que factures et paiements correspondent. Chaque prélèvement d'un fournisseur
 * connu a sa facture d'achat, chaque virement d'un client connu sa facture de vente ; les opérations sont
 * validées sur 401 / 411 (paiement) ou sur leur compte (URSSAF, frais, encaissements). La plus récente
 * opération d'EDF, de Traiteur Rousseau et des encaissements carte reste à valider par le testeur
 * (US-59 CA2, US-60 CA2, US-30). Quelques factures en plus couvrent les autres statuts (US-51, US-53, US-55).
 */
final class PlanDemo {

	/** Les fichiers du jeu commencent par ce préfixe : c'est ainsi qu'on sait qu'un dossier l'a déjà reçu. */
	static final String PREFIXE_FICHIER = "demo-";

	private static final String FOURNISSEUR = "FOURNISSEUR";
	private static final String CLIENT = "CLIENT";
	private static final String ACHAT = "ACHAT";
	private static final String VENTE = "VENTE";
	private static final BigDecimal CENT = BigDecimal.valueOf(100);
	private static final double CONFIANCE = 0.97;
	private static final double DOUTE = 0.55;
	// US-25 RG1 : facture proposée à une opération à 10 jours près ; datée 5 jours avant, recalée au-delà de 7.
	static final int JOURS_AVANT_OPERATION = 5;
	static final int ECART_MAX = 7;
	private static final DateTimeFormatter AAMMJJ = DateTimeFormatter.ofPattern("yyMMdd");
	private static final Pattern NUMERO_DANS_LIBELLE = Pattern.compile("Facture\\s+(\\S+)$");

	// Tiers du bouchon : compte de charge ou de produit, taux de TVA, préfixe des numéros (fournisseurs).
	record Profil(String compte, BigDecimal taux, String prefixe) {
	}

	private static final Map<String, Profil> FOURNISSEURS = Map.of(
			"EDF", new Profil("606", taux("20"), "EDF-"),
			"Grands Moulins de Paris", new Profil("601", taux("5.5"), "GMP-"),
			"Metro", new Profil("607", taux("20"), "MET-"),
			"Orange", new Profil("626", taux("20"), "ORA-"),
			"SCI Les Halles", new Profil("613", taux("20"), "LOY-"),
			"AXA", new Profil("616", BigDecimal.ZERO, "AXA-"));

	private static final Map<String, Profil> CLIENTS = Map.of(
			"Restaurant Le Fournil", new Profil("701", taux("5.5"), "V-"),
			"Hotel du Parc", new Profil("701", taux("5.5"), "V-"),
			"Mairie de Saint-Martin", new Profil("706", taux("10"), "V-"),
			"Traiteur Rousseau", new Profil("706", taux("10"), "V-"));

	// Opérations sans facture, validées directement sur leur compte.
	private static final Map<String, DemandeValidation> SANS_FACTURE = Map.of(
			"URSSAF", new DemandeValidation(ACHAT, "431", BigDecimal.ZERO),
			"Banque", new DemandeValidation("FRAIS_BANCAIRES", "627", BigDecimal.ZERO),
			"Encaissements carte bancaire", new DemandeValidation(VENTE, "707", taux("5.5")),
			"Remise de chèques", new DemandeValidation(VENTE, "707", taux("5.5")));

	// Tiers dont l'opération la plus récente reste « à valider » pour le testeur.
	private static final Set<String> A_VALIDER = Set.of("EDF", "Traiteur Rousseau", "Encaissements carte bancaire");

	/**
	 * Une facture du jeu. informations vide : fichier illisible (« Lecture échouée »). statut : statut
	 * final (RECUE, EN_COURS, A_COMPLETER avec son motif, ou TRAITEE : validée avec son écriture).
	 */
	record FactureDemo(Facture.Sens sens, String fichier, LocalDate date, InformationsFacture informations,
			Facture.Statut statut, String motif, Set<ChampFacture> aVerifier) {
	}

	// Une opération bancaire à valider, et comment.
	record ValidationDemo(String reference, DemandeValidation demande) {
	}

	record Plan(List<FactureDemo> factures, List<ValidationDemo> validations) {
	}

	private PlanDemo() {
	}

	static Plan plan(LocalDate aujourdhui, List<Transaction> transactions) {
		Set<String> laissees = laissees(transactions);
		List<FactureDemo> factures = new ArrayList<>();
		List<ValidationDemo> validations = new ArrayList<>();
		for (Transaction t : transactions) {
			facture(t).ifPresent(factures::add);
			Optional<DemandeValidation> demande = demande(t);
			if (demande.isPresent() && !laissees.contains(t.reference())) {
				validations.add(new ValidationDemo(t.reference(), demande.get()));
			}
		}
		factures.addAll(autres(aujourdhui));
		return new Plan(List.copyOf(factures), List.copyOf(validations));
	}

	// Références des opérations laissées à valider : la plus récente de chaque tiers de A_VALIDER.
	static Set<String> laissees(List<Transaction> transactions) {
		return transactions.stream().filter(t -> A_VALIDER.contains(t.tiers()))
				.collect(Collectors.groupingBy(Transaction::tiers,
						Collectors.maxBy(Comparator.comparing(Transaction::date))))
				.values().stream().flatMap(Optional::stream).map(Transaction::reference).collect(Collectors.toSet());
	}

	// Facture d'achat d'un prélèvement fournisseur, ou de vente d'un virement client ; vide sinon.
	static Optional<FactureDemo> facture(Transaction t) {
		Profil fournisseur = FOURNISSEURS.get(t.tiers());
		if (fournisseur != null && t.sens() == Transaction.Sens.SORTIE) {
			String numero = fournisseur.prefixe() + t.date().format(AAMMJJ);
			return Optional.of(traitee(Facture.Sens.ACHAT, informations(FOURNISSEUR, t.tiers(), numero,
					t.date().minusDays(JOURS_AVANT_OPERATION), t.montant(), fournisseur)));
		}
		Profil client = CLIENTS.get(t.tiers());
		if (client != null && t.sens() == Transaction.Sens.ENTREE) {
			return Optional.of(traitee(Facture.Sens.VENTE, informations(CLIENT, t.tiers(), numeroClient(t, client),
					t.date().minusDays(JOURS_AVANT_OPERATION), t.montant(), client)));
		}
		return Optional.empty();
	}

	// Paiement sur 401 / 411 (taux 0 : la TVA est sur la facture), ou opération sans facture ; vide sinon.
	static Optional<DemandeValidation> demande(Transaction t) {
		if (FOURNISSEURS.containsKey(t.tiers()) && t.sens() == Transaction.Sens.SORTIE) {
			return Optional.of(new DemandeValidation(ACHAT, "401", BigDecimal.ZERO));
		}
		if (CLIENTS.containsKey(t.tiers()) && t.sens() == Transaction.Sens.ENTREE) {
			return Optional.of(new DemandeValidation(VENTE, "411", BigDecimal.ZERO));
		}
		return Optional.ofNullable(SANS_FACTURE.get(t.tiers()));
	}

	// « VIR Restaurant Le Fournil - Facture 0042 » -> 0042.
	static String numeroClient(Transaction t, Profil client) {
		Matcher numero = NUMERO_DANS_LIBELLE.matcher(t.libelle());
		return numero.find() ? numero.group(1) : client.prefixe() + t.date().format(AAMMJJ);
	}

	// Factures hors banque : non payées (US-59 CA1, US-60 CA1) et autres statuts.
	static List<FactureDemo> autres(LocalDate aujourdhui) {
		Profil farine = new Profil("601", taux("5.5"), null);
		Profil marchandises = new Profil("607", taux("20"), null);
		return List.of(
				traitee(Facture.Sens.ACHAT, informations(FOURNISSEUR, "Moulins Bertrand", "0142",
						aujourdhui.minusDays(15), new BigDecimal("2450.00"), farine)),
				traitee(Facture.Sens.VENTE, informations(CLIENT, "Mairie de Lyon", "F-2026-014",
						aujourdhui.minusDays(20), new BigDecimal("1440.00"), new Profil("706", taux("20"), null))),
				new FactureDemo(Facture.Sens.ACHAT, fichier("BN-2211"), aujourdhui.minusDays(6),
						informations(FOURNISSEUR, "Brasserie du Nord", "BN-2211", aujourdhui.minusDays(6),
								new BigDecimal("286.80"), marchandises),
						Facture.Statut.RECUE, null, Set.of(ChampFacture.MONTANT_TVA, ChampFacture.COMPTE_CONTREPARTIE)),
				new FactureDemo(Facture.Sens.ACHAT, fichier("IM-5531"), aujourdhui.minusDays(9),
						informations(FOURNISSEUR, "Imprimerie Martin", "IM-5531", aujourdhui.minusDays(9),
								new BigDecimal("144.00"), new Profil("623", taux("20"), null)),
						Facture.Statut.EN_COURS, null, Set.of()),
				new FactureDemo(Facture.Sens.ACHAT, fichier("GD-778"), aujourdhui.minusDays(11),
						informations(FOURNISSEUR, "Garage Dupuis", "GD-778", aujourdhui.minusDays(11),
								new BigDecimal("361.20"), new Profil("615", taux("20"), null)),
						Facture.Statut.A_COMPLETER, "Le bas de la facture est coupé : merci de la redéposer en entier.",
						Set.of()),
				new FactureDemo(Facture.Sens.ACHAT, fichier("ticket-illisible"), aujourdhui.minusDays(2), null,
						Facture.Statut.RECUE, null, Set.of()),
				new FactureDemo(Facture.Sens.VENTE, fichier("0045"), aujourdhui.minusDays(3),
						informations(CLIENT, "Café des Arts", "0045", aujourdhui.minusDays(3), new BigDecimal("312.00"),
								new Profil("701", taux("5.5"), null)),
						Facture.Statut.RECUE, null, Set.of()));
	}

	// HT = TTC / (1 + taux), arrondi au centime ; TVA = TTC - HT (HT + TVA = TTC, US-55 RG4).
	static InformationsFacture informations(String typeTiers, String tiers, String numero, LocalDate date,
			BigDecimal ttc, Profil profil) {
		BigDecimal ht = ttc.multiply(CENT).divide(CENT.add(profil.taux()), 2, RoundingMode.HALF_UP);
		return new InformationsFacture(typeTiers, tiers, numero, date, ht, ttc.subtract(ht), profil.taux(), ttc,
				profil.compte());
	}

	// « demo-edf-261027.pdf ».
	static String fichier(String numero) {
		return PREFIXE_FICHIER + numero.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-") + ".pdf";
	}

	// Ce que la lecture automatique (US-53) aurait trouvé ; les champs douteux ont une confiance basse.
	static ResultatLecture lecture(FactureDemo facture) {
		InformationsFacture i = facture.informations();
		if (i == null) {
			return ResultatLecture.illisible();
		}
		Map<ChampFacture, Double> confiances = new EnumMap<>(ChampFacture.class);
		for (ChampFacture champ : ChampFacture.values()) {
			confiances.put(champ, facture.aVerifier().contains(champ) ? DOUTE : CONFIANCE);
		}
		return new ResultatLecture(true, i.typeTiers(), i.nomTiers(), i.numeroFacture(), i.dateEmission(),
				i.montantHt(), i.montantTva(), i.tauxTva(), i.montantTtc(), i.compteContrepartie(), confiances,
				facture.aVerifier(), List.of());
	}

	// Facture du jeu déjà en base : ce qu'il faut pour la relier à son opération.
	record FactureExistante(Long id, Facture.Sens sens, String tiers, BigDecimal ttc, LocalDate date) {
	}

	/**
	 * Le bouchon bancaire glisse d'un jour chaque jour (« il y a N jours »), pas les factures : chaque facture
	 * du jeu liée à une opération (même tiers, même montant, même sens) est redatée JOURS_AVANT_OPERATION
	 * jours avant elle dès que l'écart dépasse ECART_MAX. Factures et opérations d'un même tiers et d'un
	 * même montant (loyer, abonnement) sont appariées dans l'ordre des dates. Renvoie id -> nouvelle date.
	 */
	static Map<Long, LocalDate> recalages(List<FactureExistante> factures, List<Transaction> transactions) {
		Map<String, List<Transaction>> operations = new HashMap<>();
		transactions.stream().filter(t -> facture(t).isPresent()).sorted(Comparator.comparing(Transaction::date))
				.forEach(t -> operations.computeIfAbsent(cle(sensFacture(t), t.tiers(), t.montant()),
						k -> new ArrayList<>()).add(t));
		Map<String, List<FactureExistante>> parCle = factures.stream()
				.filter(f -> f.tiers() != null && f.ttc() != null && f.date() != null)
				.sorted(Comparator.comparing(FactureExistante::date))
				.collect(Collectors.groupingBy(f -> cle(f.sens(), f.tiers(), f.ttc())));
		Map<Long, LocalDate> recalages = new HashMap<>();
		parCle.forEach((cle, liste) -> {
			List<Transaction> ops = operations.getOrDefault(cle, List.of());
			for (int i = 0; i < Math.min(liste.size(), ops.size()); i++) {
				LocalDate cible = ops.get(i).date().minusDays(JOURS_AVANT_OPERATION);
				if (Math.abs(ChronoUnit.DAYS.between(liste.get(i).date(), ops.get(i).date())) > ECART_MAX) {
					recalages.put(liste.get(i).id(), cible);
				}
			}
		});
		return recalages;
	}

	private static Facture.Sens sensFacture(Transaction t) {
		return t.sens() == Transaction.Sens.SORTIE ? Facture.Sens.ACHAT : Facture.Sens.VENTE;
	}

	private static String cle(Facture.Sens sens, String tiers, BigDecimal montant) {
		return sens + "|" + tiers.toLowerCase(Locale.ROOT) + "|" + montant.stripTrailingZeros().toPlainString();
	}

	private static FactureDemo traitee(Facture.Sens sens, InformationsFacture informations) {
		return new FactureDemo(sens, fichier(Objects.requireNonNull(informations.numeroFacture())),
				informations.dateEmission(), informations, Facture.Statut.TRAITEE, null, Set.of());
	}

	private static BigDecimal taux(String valeur) {
		return new BigDecimal(valeur);
	}

}
