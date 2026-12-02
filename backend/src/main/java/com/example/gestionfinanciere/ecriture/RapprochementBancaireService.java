package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.AccesDossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.logging.EvenementMetier;
import com.example.gestionfinanciere.logging.Loggable;

/**
 * US-48 Établir l'état de rapprochement bancaire d'un mois : solde du relevé saisi (RG1) comparé au
 * solde du compte 512 au dernier jour du mois (RG2), lignes du 512 « Pointées » ou non (RG3), mois
 * « Rapproché » seulement à écart nul, modifiable tant que ses écritures ne sont pas exportées (RG4).
 * Mêmes droits que le dossier (US-11 RG3, US-20). Jamais de montant dans les logs.
 */
@Service
@Loggable
public class RapprochementBancaireService {

	static final String COMPTE_BANQUE = "512";
	static final String MESSAGE_SOLDE = "Saisissez le solde du relevé, par exemple 15 231,01 €.";
	static final String MESSAGE_RAPPROCHE = "Ce mois est rapproché : cliquez sur « Modifier le rapprochement » pour le changer.";
	static final String MESSAGE_EXPORTE = "Les écritures de ce mois sont exportées : le rapprochement n'est plus modifiable.";

	private static final BigDecimal ZERO = new BigDecimal("0.00");
	private static final Pattern MONTANT = Pattern.compile("-?\\d{1,12}(\\.\\d{1,2})?");
	private static final String EVENEMENT = "rapprochement_bancaire";
	private static final String CHAMP_DOSSIER = "dossierId";

	// Une ligne du 512 du mois et son écriture.
	private record LigneDuMois(Ecriture ecriture, LigneEcriture ligne) {
	}

	private final DossierRepository dossiers;
	private final EcritureRepository ecritures;
	private final RapprochementBancaireRepository rapprochements;
	private final PointageBancaireRepository pointages;
	private final Clock horloge;

	public RapprochementBancaireService(DossierRepository dossiers, EcritureRepository ecritures,
			RapprochementBancaireRepository rapprochements, PointageBancaireRepository pointages, Clock horloge) {
		this.dossiers = dossiers;
		this.ecritures = ecritures;
		this.rapprochements = rapprochements;
		this.pointages = pointages;
		this.horloge = horloge;
	}

	/** RG1 : le mois demandé s'il a des écritures, sinon le plus récent ; vide si le dossier n'est pas accessible. */
	@Transactional(readOnly = true)
	public Optional<VueRapprochementBancaire> consulter(Compte collaborateur, Long dossierId, String mois) {
		if (AccesDossier.dossierAccessible(dossiers, collaborateur, dossierId).isEmpty()) {
			return Optional.empty();
		}
		List<JournalEcritures.Periode> disponibles = moisDisponibles(dossierId);
		String choisi = disponibles.stream().map(JournalEcritures.Periode::code).filter(code -> code.equals(mois))
				.findFirst().orElse(disponibles.isEmpty() ? null : disponibles.get(0).code());
		return Optional.of(vue(dossierId, choisi == null ? null : YearMonth.parse(choisi), disponibles));
	}

	/** RG3 : « Pointer » ou non une ligne du 512 du mois, tant que le mois n'est ni rapproché ni exporté. */
	@Transactional
	public ResultatRapprochementBancaire pointer(Compte collaborateur, Long dossierId, String mois, Long ligneId,
			boolean pointee) {
		Optional<YearMonth> periode = periode(collaborateur, dossierId, mois);
		if (periode.isEmpty()) {
			return introuvable();
		}
		VueRapprochementBancaire vue = vue(dossierId, periode.get(), moisDisponibles(dossierId));
		if (vue.lignes().stream().noneMatch(ligne -> ligne.id().equals(ligneId))) {
			return introuvable();
		}
		Optional<ResultatRapprochementBancaire> verrou = verrou(vue);
		if (verrou.isPresent()) {
			return verrou.get();
		}
		PointageBancaire pointage = pointages.findByLigneEcritureId(ligneId)
				.orElseGet(() -> new PointageBancaire(dossierId, ligneId));
		pointage.pointer(pointee, horloge.instant(), collaborateur);
		pointages.save(pointage);
		EvenementMetier.de(EVENEMENT + ".pointage", pointee ? "pointee" : "non_pointee")
				.avec(collaborateur.identifiantsPourLogs()).avec(CHAMP_DOSSIER, dossierId).avec("ligneId", ligneId)
				.info();
		return ResultatRapprochementBancaire.ok(vue(dossierId, periode.get(), vue.moisDisponibles()));
	}

	/** RG4, CA1, CA3 : « Marquer comme rapproché », seulement si solde relevé − solde 512 = 0,00 €. */
	@Transactional
	public ResultatRapprochementBancaire marquer(Compte collaborateur, Long dossierId, String mois,
			String soldeReleve) {
		Optional<YearMonth> periode = periode(collaborateur, dossierId, mois);
		if (periode.isEmpty()) {
			return introuvable();
		}
		Optional<BigDecimal> solde = montant(soldeReleve);
		if (solde.isEmpty()) {
			return journal(collaborateur, dossierId,
					ResultatRapprochementBancaire.refus(ResultatRapprochementBancaire.Statut.INVALIDE, MESSAGE_SOLDE));
		}
		VueRapprochementBancaire vue = vue(dossierId, periode.get(), moisDisponibles(dossierId));
		Optional<ResultatRapprochementBancaire> verrou = verrou(vue);
		if (verrou.isPresent()) {
			return journal(collaborateur, dossierId, verrou.get());
		}
		BigDecimal ecart = solde.get().subtract(vue.solde512());
		if (ecart.signum() != 0) {
			return journal(collaborateur, dossierId, ResultatRapprochementBancaire.refus(
					ResultatRapprochementBancaire.Statut.ECART, "Impossible : écart restant de " + euros(ecart.abs())));
		}
		LocalDate debut = periode.get().atDay(1);
		RapprochementBancaire rapprochement = rapprochements.findByDossierIdAndMois(dossierId, debut)
				.orElseGet(() -> new RapprochementBancaire(dossierId, debut));
		rapprochement.marquer(solde.get(), horloge.instant(), collaborateur);
		rapprochements.save(rapprochement);
		return journal(collaborateur, dossierId,
				ResultatRapprochementBancaire.ok(vue(dossierId, periode.get(), vue.moisDisponibles())));
	}

	/** RG4 : rouvrir un mois rapproché pour le modifier, tant que ses écritures ne sont pas exportées. */
	@Transactional
	public ResultatRapprochementBancaire rouvrir(Compte collaborateur, Long dossierId, String mois) {
		Optional<YearMonth> periode = periode(collaborateur, dossierId, mois);
		if (periode.isEmpty()) {
			return introuvable();
		}
		Optional<RapprochementBancaire> rapprochement = rapprochements.findByDossierIdAndMois(dossierId,
				periode.get().atDay(1));
		VueRapprochementBancaire vue = vue(dossierId, periode.get(), moisDisponibles(dossierId));
		if (vue.exporte()) {
			return ResultatRapprochementBancaire.refus(ResultatRapprochementBancaire.Statut.VERROUILLE, MESSAGE_EXPORTE);
		}
		if (rapprochement.isPresent() && rapprochement.get().estRapproche()) {
			rapprochement.get().rouvrir();
			rapprochements.save(rapprochement.get());
			EvenementMetier.de(EVENEMENT + ".reouverture", "rouvert").avec(collaborateur.identifiantsPourLogs())
					.avec(CHAMP_DOSSIER, dossierId).info();
		}
		return ResultatRapprochementBancaire.ok(vue(dossierId, periode.get(), vue.moisDisponibles()));
	}

	private Optional<YearMonth> periode(Compte collaborateur, Long dossierId, String mois) {
		if (AccesDossier.dossierAccessible(dossiers, collaborateur, dossierId).isEmpty() || mois == null) {
			return Optional.empty();
		}
		try {
			return Optional.of(YearMonth.parse(mois.trim()));
		} catch (DateTimeParseException e) {
			return Optional.empty();
		}
	}

	private static ResultatRapprochementBancaire introuvable() {
		return ResultatRapprochementBancaire.refus(ResultatRapprochementBancaire.Statut.INTROUVABLE, null);
	}

	private static Optional<ResultatRapprochementBancaire> verrou(VueRapprochementBancaire vue) {
		if (vue.exporte()) {
			return Optional.of(
					ResultatRapprochementBancaire.refus(ResultatRapprochementBancaire.Statut.VERROUILLE, MESSAGE_EXPORTE));
		}
		if (vue.rapprocheLe() != null) {
			return Optional.of(ResultatRapprochementBancaire.refus(ResultatRapprochementBancaire.Statut.VERROUILLE,
					MESSAGE_RAPPROCHE));
		}
		return Optional.empty();
	}

	private static ResultatRapprochementBancaire journal(Compte collaborateur, Long dossierId,
			ResultatRapprochementBancaire resultat) {
		EvenementMetier.de(EVENEMENT + ".marquage", resultat.statut()).avec(collaborateur.identifiantsPourLogs())
				.avec(CHAMP_DOSSIER, dossierId).journaliser(resultat.statut() == ResultatRapprochementBancaire.Statut.OK);
		return resultat;
	}

	private List<JournalEcritures.Periode> moisDisponibles(Long dossierId) {
		return JournalEcrituresService.periodes(ecritures.datesDuDossier(dossierId)).stream()
				.filter(periode -> periode.code().length() == 7).toList();
	}

	// RG2 : solde du 512 (sous-comptes compris) au dernier jour du mois ; RG3 : ses lignes du mois.
	private VueRapprochementBancaire vue(Long dossierId, YearMonth mois, List<JournalEcritures.Periode> disponibles) {
		if (mois == null) {
			return new VueRapprochementBancaire(null, disponibles, null, ZERO, null, List.of(), 0, 0, null, null, false);
		}
		LocalDate debut = mois.atDay(1);
		BigDecimal solde = ZERO;
		boolean exporte = false;
		List<LigneDuMois> duMois = new ArrayList<>();
		for (Ecriture ecriture : ecritures.findByDossierIdAndDateEcritureLessThanEqualOrderByDateEcritureAscIdAsc(
				dossierId, mois.atEndOfMonth())) {
			boolean dansLeMois = !ecriture.getDateEcriture().isBefore(debut);
			for (LigneEcriture ligne : ecriture.getLignes().stream()
					.sorted(Comparator.comparingInt(LigneEcriture::getOrdre)).toList()) {
				if (ligne.getNumeroCompte().startsWith(COMPTE_BANQUE)) {
					solde = solde.add(ligne.getDebit()).subtract(ligne.getCredit());
					if (dansLeMois) {
						duMois.add(new LigneDuMois(ecriture, ligne));
						exporte = exporte || ecriture.isExportee();
					}
				}
			}
		}
		List<VueRapprochementBancaire.Ligne> lignes = lignes(duMois);
		int pointees = (int) lignes.stream().filter(VueRapprochementBancaire.Ligne::pointee).count();
		Optional<RapprochementBancaire> rapprochement = rapprochements.findByDossierIdAndMois(dossierId, debut);
		return new VueRapprochementBancaire(mois.toString(), disponibles, mois.atEndOfMonth(), solde,
				rapprochement.map(RapprochementBancaire::getSoldeReleve).orElse(null), lignes, pointees,
				lignes.size() - pointees, rapprochement.map(RapprochementBancaire::getRapprocheLe).orElse(null),
				rapprochement.map(RapprochementBancaire::getRapprochePar).map(Compte::getNomAffiche).orElse(null),
				exporte);
	}

	// RG3 : sans pointage à la main, une ligne venant d'une opération bancaire validée (US-30) est pointée.
	private List<VueRapprochementBancaire.Ligne> lignes(List<LigneDuMois> duMois) {
		List<Long> ids = duMois.stream().map(paire -> paire.ligne().getId()).toList();
		Map<Long, Boolean> manuels = new HashMap<>();
		if (!ids.isEmpty()) {
			pointages.findByLigneEcritureIdIn(ids)
					.forEach(pointage -> manuels.put(pointage.getLigneEcritureId(), pointage.isPointee()));
		}
		return duMois.stream().map(paire -> {
			Ecriture ecriture = paire.ecriture();
			LigneEcriture ligne = paire.ligne();
			String libelle = ligne.getLibelle() == null || ligne.getLibelle().isBlank() ? ecriture.getLibelle()
					: ligne.getLibelle();
			return new VueRapprochementBancaire.Ligne(ligne.getId(), ecriture.getDateEcriture(), libelle,
					ligne.getDebit(), ligne.getCredit(),
					manuels.getOrDefault(ligne.getId(), ecriture.getOperationId() != null));
		}).toList();
	}

	/** RG1 : « 15 231,01 », « 15231.01 € » ou « -120 » ; vide si ce n'est pas un montant. */
	static Optional<BigDecimal> montant(String saisie) {
		if (saisie == null) {
			return Optional.empty();
		}
		String texte = saisie.replaceAll("[\\s\\u00A0\\u202F€]", "").replace(',', '.');
		return MONTANT.matcher(texte).matches() ? Optional.of(new BigDecimal(texte).setScale(2))
				: Optional.empty();
	}

	/** « 1 234,50 € ». */
	static String euros(BigDecimal montant) {
		DecimalFormatSymbols symboles = new DecimalFormatSymbols();
		symboles.setGroupingSeparator(' ');
		symboles.setDecimalSeparator(',');
		symboles.setMinusSign('-');
		return new DecimalFormat("#,##0.00", symboles).format(montant) + " €";
	}

}
