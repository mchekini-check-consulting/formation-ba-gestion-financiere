package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.gestionfinanciere.banque.OperationValidee;
import com.example.gestionfinanciere.banque.OperationValideeRepository;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.AccesDossier;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureRepository;
import com.example.gestionfinanciere.logging.Loggable;

/**
 * US-59 Balance fournisseur (401) et US-60 Balance client (411) : lignes des comptes de la période, regroupées par tiers. Les factures
 * passent toutes sur le compte 401 : le tiers est celui de la facture (US-56) ou de l'opération bancaire
 * validée sur le 401 (US-30, paiement : CA2). Code affiché : « 401 » + premier mot du tiers (401EDF) ; un
 * sous-compte du plan (4011) reste un compte à part. Mêmes droits (RG5) et périodes que la balance générale.
 */
@Service
@Loggable
public class BalanceTiersService {

	static final String SANS_TIERS = "Tiers non renseigné";

	private static final BigDecimal ZERO = new BigDecimal("0.00");

	private final EcritureRepository ecritures;
	private final EcritureService service;
	private final DossierRepository dossiers;
	private final FactureRepository factures;
	private final OperationValideeRepository operations;

	public BalanceTiersService(EcritureRepository ecritures, EcritureService service, DossierRepository dossiers,
			FactureRepository factures, OperationValideeRepository operations) {
		this.ecritures = ecritures;
		this.service = service;
		this.dossiers = dossiers;
		this.factures = factures;
		this.operations = operations;
	}

	/** US-59 : balance des comptes fournisseurs 401 ; vide si le dossier n'est pas accessible. */
	@Transactional(readOnly = true)
	public Optional<BalanceTiers> fournisseurs(Compte collaborateur, Long dossierId, String periode) {
		return balance(collaborateur, dossierId, periode, CalculEcriture.COMPTE_FOURNISSEUR);
	}

	/** US-60 : balance des comptes clients 411 ; vide si le dossier n'est pas accessible. */
	@Transactional(readOnly = true)
	public Optional<BalanceTiers> clients(Compte collaborateur, Long dossierId, String periode) {
		return balance(collaborateur, dossierId, periode, CalculEcriture.COMPTE_CLIENT);
	}

	private Optional<BalanceTiers> balance(Compte collaborateur, Long dossierId, String periode, String racine) {
		Optional<Dossier> dossier = AccesDossier.dossierAccessible(dossiers, collaborateur, dossierId);
		if (dossier.isEmpty()) {
			return Optional.empty();
		}
		String nom = EtatsComptablesService.nomFichier(dossier.get().getRaisonSociale());
		List<JournalEcritures.Periode> periodes = JournalEcrituresService.periodes(ecritures.datesDuDossier(dossierId));
		if (periodes.isEmpty()) {
			return Optional.of(new BalanceTiers(null, periodes, nom, racine, List.of(), ZERO, ZERO, ZERO, ZERO));
		}
		String choisie = periodes.stream().map(JournalEcritures.Periode::code).filter(code -> code.equals(periode))
				.findFirst().orElse(periodes.get(0).code());
		List<BalanceTiers.CompteTiers> comptes = comptes(dossierId, choisie, racine);
		return Optional.of(new BalanceTiers(choisie, periodes, nom, racine, comptes,
				somme(comptes.stream().map(BalanceTiers.CompteTiers::debit).toList()),
				somme(comptes.stream().map(BalanceTiers.CompteTiers::credit).toList()),
				somme(comptes.stream().map(BalanceTiers.CompteTiers::soldeDebiteur).toList()),
				somme(comptes.stream().map(BalanceTiers.CompteTiers::soldeCrediteur).toList())));
	}

	// Écritures de la période (mois « 2026-06 » ou exercice « 2026 »).
	private List<Ecriture> ecrituresDeLaPeriode(Long dossierId, String periode) {
		boolean exercice = periode.length() == 4;
		LocalDate debut = exercice ? Year.parse(periode).atDay(1) : YearMonth.parse(periode).atDay(1);
		LocalDate fin = exercice ? debut.plusYears(1).minusDays(1) : YearMonth.from(debut).atEndOfMonth();
		return ecritures.findByDossierIdAndDateEcritureBetweenOrderByDateEcritureAscIdAsc(dossierId, debut, fin);
	}

	// RG1 : lignes des comptes de la racine, cumulées par tiers.
	private List<BalanceTiers.CompteTiers> comptes(Long dossierId, String periode, String racine) {
		List<Ecriture> periodeEcritures = ecrituresDeLaPeriode(dossierId, periode);
		Map<Long, String> tiersFactures = tiersFactures(periodeEcritures);
		Map<Long, String> tiersOperations = tiersOperations(periodeEcritures);
		Map<String, String> libelles = service.libelles(dossierId);
		Map<String, Cumul> parTiers = new LinkedHashMap<>();
		for (Ecriture ecriture : periodeEcritures) {
			String tiersEcriture = tiers(ecriture, tiersFactures, tiersOperations);
			ecriture.getLignes().stream().sorted(Comparator.comparingInt(LigneEcriture::getOrdre))
					.filter(ligne -> ligne.getNumeroCompte().startsWith(racine))
					.forEach(ligne -> cumuler(parTiers, racine, ecriture, ligne, tiersEcriture, libelles));
		}
		return parTiers.values().stream().map(Cumul::compte)
				.sorted(Comparator.comparing(BalanceTiers.CompteTiers::compte)
						.thenComparing(BalanceTiers.CompteTiers::tiers))
				.toList();
	}

	// Compte 401 : regroupé par tiers (401EDF) ; sous-compte du plan (4011) : compte à part.
	private static void cumuler(Map<String, Cumul> parTiers, String racine, Ecriture ecriture, LigneEcriture ligne,
			String tiersEcriture, Map<String, String> libelles) {
		String numero = ligne.getNumeroCompte();
		boolean racineSeule = racine.equals(numero);
		String tiers = racineSeule ? tiersEcriture : Objects.requireNonNullElse(libelles.get(numero), numero);
		String compte = racineSeule ? code(racine, tiers) : numero;
		parTiers.computeIfAbsent(compte + "|" + cle(tiers), k -> new Cumul(compte, tiers)).ajouter(ecriture, ligne);
	}

	private Map<Long, String> tiersFactures(List<Ecriture> liste) {
		List<Long> ids = liste.stream().map(Ecriture::getFactureId).filter(Objects::nonNull).distinct().toList();
		Map<Long, String> tiers = new HashMap<>();
		if (!ids.isEmpty()) {
			for (Facture facture : factures.findAllById(ids)) {
				tiers.put(facture.getId(), facture.getNomTiers());
			}
		}
		return tiers;
	}

	private Map<Long, String> tiersOperations(List<Ecriture> liste) {
		List<Long> ids = liste.stream().map(Ecriture::getOperationId).filter(Objects::nonNull).distinct().toList();
		Map<Long, String> tiers = new HashMap<>();
		if (!ids.isEmpty()) {
			for (OperationValidee operation : operations.findAllById(ids)) {
				tiers.put(operation.getId(), operation.getTiers());
			}
		}
		return tiers;
	}

	private static String tiers(Ecriture ecriture, Map<Long, String> tiersFactures, Map<Long, String> tiersOperations) {
		String nom = ecriture.getFactureId() != null ? tiersFactures.get(ecriture.getFactureId())
				: tiersOperations.get(ecriture.getOperationId());
		return nom == null || nom.isBlank() ? SANS_TIERS : nom.strip();
	}

	/** « EDF » -> « edf » : même tiers quelle que soit la casse ou les accents. */
	static String cle(String tiers) {
		return sansAccents(tiers).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
	}

	/** « Moulins Bertrand » -> « 401MOULINS » ; tiers non renseigné : « 401 ». */
	static String code(String racine, String tiers) {
		if (SANS_TIERS.equals(tiers)) {
			return racine;
		}
		String premierMot = sansAccents(tiers).strip().split("[\\s\\-]+")[0];
		return racine + premierMot.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
	}

	private static String sansAccents(String texte) {
		return Normalizer.normalize(texte, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
	}

	private static BigDecimal somme(List<BigDecimal> montants) {
		return montants.stream().reduce(ZERO, BigDecimal::add);
	}

	private static final class Cumul {

		private final String compte;
		private final String tiers;
		private BigDecimal debit = ZERO;
		private BigDecimal credit = ZERO;
		private final List<BalanceTiers.Mouvement> mouvements = new ArrayList<>();

		Cumul(String compte, String tiers) {
			this.compte = compte;
			this.tiers = tiers;
		}

		void ajouter(Ecriture ecriture, LigneEcriture ligne) {
			debit = debit.add(ligne.getDebit());
			credit = credit.add(ligne.getCredit());
			String libelle = ligne.getLibelle() == null || ligne.getLibelle().isBlank() ? ecriture.getLibelle()
					: ligne.getLibelle();
			mouvements.add(new BalanceTiers.Mouvement(ecriture.getDateEcriture(), ecriture.getNumeroPiece(), libelle,
					ligne.getDebit(), ligne.getCredit()));
		}

		BalanceTiers.CompteTiers compte() {
			BigDecimal solde = debit.subtract(credit);
			return new BalanceTiers.CompteTiers(compte, tiers, debit, credit, solde.signum() > 0 ? solde : ZERO,
					solde.signum() < 0 ? solde.negate() : ZERO, List.copyOf(mouvements));
		}

	}

}
