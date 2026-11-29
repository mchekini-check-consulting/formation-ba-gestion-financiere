package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.AccesDossier;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.logging.Loggable;

/**
 * US-49 Grand livre et US-50 Balance générale d'un dossier, calculés sur ses écritures (US-30, US-47,
 * US-56, US-57). Mêmes droits que le dossier (US-11 RG3, US-20) : vide si le dossier n'est pas
 * accessible. Mêmes périodes que le journal (US-47 RG1) ; sans période valide, le mois le plus récent
 * qui a des écritures.
 */
@Service
@Loggable
public class EtatsComptablesService {

	static final String MESSAGE_PLAGE = "Compte : indiquez un n° de compte en chiffres (ex. 6 à 6999)";

	private static final BigDecimal ZERO = new BigDecimal("0.00");
	private static final Pattern NUMERO = Pattern.compile("\\d{1,20}");
	private static final Map<Character, String> CLASSES = Map.of('1', "Comptes de capitaux", '2',
			"Comptes d'immobilisations", '3', "Comptes de stocks et en-cours", '4', "Comptes de tiers", '5',
			"Comptes financiers", '6', "Comptes de charges", '7', "Comptes de produits");

	private final EcritureRepository ecritures;
	private final EcritureService service;
	private final DossierRepository dossiers;

	public EtatsComptablesService(EcritureRepository ecritures, EcritureService service, DossierRepository dossiers) {
		this.ecritures = ecritures;
		this.service = service;
		this.dossiers = dossiers;
	}

	// Écritures du dossier jusqu'à la fin de la période choisie ; periode null : aucune écriture.
	private record Contexte(String dossier, String periode, List<JournalEcritures.Periode> periodes, LocalDate debut,
			List<Ecriture> ecritures, Map<String, String> libelles) {
	}

	private Optional<Contexte> contexte(Compte collaborateur, Long dossierId, String periode) {
		Optional<Dossier> dossier = AccesDossier.dossierAccessible(dossiers, collaborateur, dossierId);
		if (dossier.isEmpty()) {
			return Optional.empty();
		}
		String nom = nomFichier(dossier.get().getRaisonSociale());
		List<JournalEcritures.Periode> periodes = JournalEcrituresService.periodes(ecritures.datesDuDossier(dossierId));
		if (periodes.isEmpty()) {
			return Optional.of(new Contexte(nom, null, periodes, null, List.of(), Map.of()));
		}
		String choisie = periodes.stream().map(JournalEcritures.Periode::code).filter(code -> code.equals(periode))
				.findFirst().orElse(periodes.get(0).code());
		LocalDate debut = choisie.length() == 4 ? Year.parse(choisie).atDay(1) : YearMonth.parse(choisie).atDay(1);
		LocalDate fin = choisie.length() == 4 ? debut.plusYears(1).minusDays(1) : YearMonth.from(debut).atEndOfMonth();
		return Optional.of(new Contexte(nom, choisie, periodes, debut,
				ecritures.findByDossierIdAndDateEcritureLessThanEqualOrderByDateEcritureAscIdAsc(dossierId, fin),
				service.libelles(dossierId)));
	}

	/** US-49 RG3 : plage de comptes refusée si une borne n'est pas un n° de compte en chiffres. */
	public static boolean plageInvalide(String du, String au) {
		return !borneValide(du) || !borneValide(au);
	}

	private static boolean borneValide(String borne) {
		return borne == null || borne.isBlank() || NUMERO.matcher(borne.trim()).matches();
	}

	/**
	 * RG3 : compte dans la plage. « 6 » à « 6999 » : tous les comptes qui commencent par 6 ; la borne
	 * haute inclut ses sous-comptes (« 607 » à « 607 » garde 6071).
	 */
	static boolean dansLaPlage(String numero, String du, String au) {
		boolean apresDebut = du == null || numero.compareTo(du) >= 0;
		boolean avantFin = au == null || numero.compareTo(au) <= 0 || numero.startsWith(au);
		return apresDebut && avantFin;
	}

	private static String borne(String valeur) {
		return valeur == null || valeur.isBlank() ? null : valeur.trim();
	}

	/** US-49 RG1 à RG3 : grand livre de la période, pour la plage de comptes demandée (tous par défaut). */
	@Transactional(readOnly = true)
	public Optional<GrandLivre> grandLivre(Compte collaborateur, Long dossierId, String periode, String du,
			String au) {
		String debutPlage = borne(du);
		String finPlage = borne(au);
		return contexte(collaborateur, dossierId, periode).map(c -> {
			Map<String, Cumul> parCompte = new TreeMap<>();
			for (Ecriture ecriture : c.ecritures()) {
				for (LigneEcriture ligne : lignesDansLOrdre(ecriture)) {
					if (dansLaPlage(ligne.getNumeroCompte(), debutPlage, finPlage)) {
						parCompte.computeIfAbsent(ligne.getNumeroCompte(), n -> new Cumul())
								.ajouter(ecriture, ligne, ecriture.getDateEcriture().isBefore(c.debut()));
					}
				}
			}
			List<GrandLivre.CompteGrandLivre> comptes = parCompte.entrySet().stream()
					.map(e -> e.getValue().compte(e.getKey(), c.libelles().get(e.getKey()))).toList();
			return new GrandLivre(c.periode(), c.periodes(), c.dossier(), debutPlage, finPlage, comptes,
					somme(comptes.stream().map(GrandLivre.CompteGrandLivre::totalDebit).toList()),
					somme(comptes.stream().map(GrandLivre.CompteGrandLivre::totalCredit).toList()));
		});
	}

	// RG2 : solde d'ouverture (écritures avant la période), puis mouvements de la période avec le solde progressif.
	private static final class Cumul {

		private BigDecimal ouverture = ZERO;
		private BigDecimal solde = ZERO;
		private BigDecimal debit = ZERO;
		private BigDecimal credit = ZERO;
		private final List<GrandLivre.Mouvement> mouvements = new ArrayList<>();

		void ajouter(Ecriture ecriture, LigneEcriture ligne, boolean avantLaPeriode) {
			BigDecimal net = ligne.getDebit().subtract(ligne.getCredit());
			solde = solde.add(net);
			if (avantLaPeriode) {
				ouverture = ouverture.add(net);
				return;
			}
			debit = debit.add(ligne.getDebit());
			credit = credit.add(ligne.getCredit());
			String libelle = ligne.getLibelle() == null || ligne.getLibelle().isBlank() ? ecriture.getLibelle()
					: ligne.getLibelle();
			mouvements.add(new GrandLivre.Mouvement(ecriture.getDateEcriture(), ecriture.getNumeroPiece(), libelle,
					ligne.getDebit(), ligne.getCredit(), solde));
		}

		GrandLivre.CompteGrandLivre compte(String numero, String libelle) {
			return new GrandLivre.CompteGrandLivre(numero, libelle, ouverture, List.copyOf(mouvements), debit, credit,
					solde);
		}

	}

	/** US-50 RG1 à RG3 : balance des comptes mouvementés sur la période, par classe, et contrôle d'équilibre. */
	@Transactional(readOnly = true)
	public Optional<Balance> balance(Compte collaborateur, Long dossierId, String periode) {
		return contexte(collaborateur, dossierId, periode).map(c -> {
			Map<String, BigDecimal[]> parCompte = new TreeMap<>();
			for (Ecriture ecriture : c.ecritures()) {
				if (ecriture.getDateEcriture().isBefore(c.debut())) {
					continue;
				}
				for (LigneEcriture ligne : ecriture.getLignes()) {
					BigDecimal[] totaux = parCompte.computeIfAbsent(ligne.getNumeroCompte(),
							n -> new BigDecimal[] { ZERO, ZERO });
					totaux[0] = totaux[0].add(ligne.getDebit());
					totaux[1] = totaux[1].add(ligne.getCredit());
				}
			}
			Map<Character, List<Balance.LigneBalance>> parClasse = new TreeMap<>();
			parCompte.forEach((numero, totaux) -> parClasse.computeIfAbsent(numero.charAt(0), k -> new ArrayList<>())
					.add(ligneBalance(numero, c.libelles().get(numero), totaux[0], totaux[1])));
			List<Balance.Classe> classes = parClasse.entrySet().stream().map(e -> classe(e.getKey(), e.getValue()))
					.toList();
			BigDecimal debit = somme(classes.stream().map(Balance.Classe::debit).toList());
			BigDecimal credit = somme(classes.stream().map(Balance.Classe::credit).toList());
			return new Balance(c.periode(), c.periodes(), c.dossier(), classes, debit, credit,
					somme(classes.stream().map(Balance.Classe::soldeDebiteur).toList()),
					somme(classes.stream().map(Balance.Classe::soldeCrediteur).toList()), debit.compareTo(credit) == 0,
					debit.subtract(credit).abs());
		});
	}

	private static Balance.LigneBalance ligneBalance(String numero, String libelle, BigDecimal debit,
			BigDecimal credit) {
		BigDecimal solde = debit.subtract(credit);
		return new Balance.LigneBalance(numero, libelle, debit, credit, solde.signum() > 0 ? solde : ZERO,
				solde.signum() < 0 ? solde.negate() : ZERO);
	}

	private static Balance.Classe classe(char classe, List<Balance.LigneBalance> comptes) {
		return new Balance.Classe(String.valueOf(classe), CLASSES.getOrDefault(classe, "Autres comptes"), comptes,
				somme(comptes.stream().map(Balance.LigneBalance::debit).toList()),
				somme(comptes.stream().map(Balance.LigneBalance::credit).toList()),
				somme(comptes.stream().map(Balance.LigneBalance::soldeDebiteur).toList()),
				somme(comptes.stream().map(Balance.LigneBalance::soldeCrediteur).toList()));
	}

	private static List<LigneEcriture> lignesDansLOrdre(Ecriture ecriture) {
		return ecriture.getLignes().stream().sorted(Comparator.comparingInt(LigneEcriture::getOrdre)).toList();
	}

	private static BigDecimal somme(List<BigDecimal> montants) {
		return montants.stream().reduce(ZERO, BigDecimal::add);
	}

	/** RG4 : « Boulangerie Dupont » -> « boulangerie-dupont » (sans accents ni espaces), pour le nom du fichier. */
	static String nomFichier(String raisonSociale) {
		String nom = Normalizer.normalize(raisonSociale == null ? "" : raisonSociale, Normalizer.Form.NFD)
				.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
				.replaceAll("(^-+)|(-+$)", "");
		return nom.isEmpty() ? "dossier" : nom;
	}

}
