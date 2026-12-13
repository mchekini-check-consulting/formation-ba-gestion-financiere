package com.example.gestionfinanciere.rapprochement;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.gestionfinanciere.banque.TransactionService;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.AccesDossier;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureRepository;
import com.example.gestionfinanciere.logging.EvenementMetier;
import com.example.gestionfinanciere.logging.Loggable;
import com.example.gestionfinanciere.rapprochement.CalculRapprochement.Proposition;

/**
 * US-25 Rapprocher les opérations bancaires avec les factures du dossier. Pointéo propose (RG1, RG2,
 * CalculRapprochement), la comptable valide une ligne ou toutes les lignes « Rapprochée » d'un coup
 * (RG3). Mêmes droits que le dossier (US-20) ; l'appelant a vérifié que la personne connectée est un
 * collaborateur du cabinet.
 * US-26 Lettrage : un rapprochement validé lettre sa facture avec son paiement (RG1, RG2) ; la comptable
 * peut annuler le lettrage, ce qui annule aussi le rapprochement (RG3, l'annulation est gardée).
 */
@Service
@Loggable
public class RapprochementService {

	static final String MESSAGE_INTROUVABLE = "Opération introuvable";
	static final String MESSAGE_SANS_FACTURE = "Aucune facture proposée pour cette opération";
	static final String MESSAGE_DEJA_VALIDE = "Rapprochement déjà validé";
	static final String MESSAGE_FACTURE_INTROUVABLE = "Facture introuvable";
	static final String MESSAGE_SANS_LETTRAGE = "Cette facture n'a pas de lettrage en cours";

	// Champs des logs métier.
	private static final String LOG_DOSSIER = "dossierId";
	private static final String LOG_ISSUE = "issue";

	private final DossierRepository dossiers;
	private final TransactionService transactions;
	private final FactureRepository factures;
	private final RapprochementRepository rapprochements;
	private final LettrageRepository lettrages;
	private final Clock horloge;

	public RapprochementService(DossierRepository dossiers, TransactionService transactions,
			FactureRepository factures, RapprochementRepository rapprochements, LettrageRepository lettrages,
			Clock horloge) {
		this.dossiers = dossiers;
		this.transactions = transactions;
		this.factures = factures;
		this.rapprochements = rapprochements;
		this.lettrages = lettrages;
		this.horloge = horloge;
	}

	// Propositions du dossier et rapprochements déjà validés, par référence d'opération.
	private record Etat(List<Proposition> propositions, Map<String, Rapprochement> valides) {

		Optional<Proposition> de(String reference) {
			return propositions.stream().filter(p -> p.transaction().reference().equals(reference)).findFirst();
		}

		List<VueRapprochement> vues() {
			return propositions.stream().map(p -> VueRapprochement.de(p, valides.get(p.transaction().reference())))
					.toList();
		}

	}

	private Etat etat(Dossier dossier) {
		Map<String, Rapprochement> valides = rapprochements.findByDossierId(dossier.getId()).stream()
				.collect(Collectors.toMap(Rapprochement::getReference, Function.identity(), (a, b) -> a));
		Map<String, Facture> facturesValidees = valides.values().stream()
				.collect(Collectors.toMap(Rapprochement::getReference, Rapprochement::getFacture));
		List<Proposition> propositions = CalculRapprochement.proposer(transactions.transactions(dossier),
				factures.findByDossierId(dossier.getId()), facturesValidees);
		return new Etat(propositions, valides);
	}

	// Une ligne par opération de l'onglet Banque ; vide si le dossier n'est pas accessible.
	@Transactional(readOnly = true)
	public Optional<List<VueRapprochement>> lister(Compte collaborateur, Long dossierId) {
		Optional<Dossier> dossier = accessible(collaborateur, dossierId, "rapprochement.liste");
		if (dossier.isEmpty()) {
			return Optional.empty();
		}
		Etat etat = etat(dossier.get());
		Map<CalculRapprochement.Statut, Long> parStatut = etat.propositions().stream()
				.collect(Collectors.groupingBy(Proposition::statut, Collectors.counting()));
		EvenementMetier.de("rapprochement.liste", "consulte").avec(collaborateur.identifiantsPourLogs())
				.avec(LOG_DOSSIER, dossierId)
				.avec("rapprochees", parStatut.getOrDefault(CalculRapprochement.Statut.RAPPROCHEE, 0L))
				.avec("aVerifier", parStatut.getOrDefault(CalculRapprochement.Statut.A_VERIFIER, 0L))
				.avec("justificatifManquant",
						parStatut.getOrDefault(CalculRapprochement.Statut.JUSTIFICATIF_MANQUANT, 0L))
				.info();
		return Optional.of(etat.vues());
	}

	// RG3 : valider la proposition d'une opération (« Rapprochée » ou « À vérifier » après contrôle).
	@Transactional
	public ResultatRapprochement valider(Compte collaborateur, Long dossierId, String reference) {
		EvenementMetier evenement = EvenementMetier.de("rapprochement.validation", "valide")
				.avec(collaborateur.identifiantsPourLogs()).avec(LOG_DOSSIER, dossierId);
		Optional<Dossier> dossier = AccesDossier.dossierAccessible(dossiers, collaborateur, dossierId);
		if (dossier.isEmpty()) {
			return refus(evenement, ResultatRapprochement.Issue.INTROUVABLE, MESSAGE_INTROUVABLE);
		}
		Etat etat = etat(dossier.get());
		Optional<Proposition> proposition = etat.de(reference);
		if (proposition.isEmpty()) {
			return refus(evenement, ResultatRapprochement.Issue.INTROUVABLE, MESSAGE_INTROUVABLE);
		}
		Proposition p = proposition.get();
		if (p.validee()) {
			return refus(evenement, ResultatRapprochement.Issue.DEJA_VALIDE, MESSAGE_DEJA_VALIDE);
		}
		if (p.facture() == null) {
			return refus(evenement, ResultatRapprochement.Issue.SANS_FACTURE, MESSAGE_SANS_FACTURE);
		}
		Rapprochement rapprochement = enregistrer(dossierId, p, collaborateur, horloge.instant());
		evenement.avec(LOG_ISSUE, ResultatRapprochement.Issue.VALIDE).avec("statutPropose", p.statut()).info();
		return new ResultatRapprochement(ResultatRapprochement.Issue.VALIDE, null,
				VueRapprochement.de(validee(p), rapprochement));
	}

	// RG3 : valider d'un coup toutes les lignes « Rapprochée » pas encore validées.
	@Transactional
	public Optional<ValidationGroupee> validerRapprochees(Compte collaborateur, Long dossierId) {
		Optional<Dossier> dossier = accessible(collaborateur, dossierId, "rapprochement.validation-groupee");
		if (dossier.isEmpty()) {
			return Optional.empty();
		}
		Etat etat = etat(dossier.get());
		Instant maintenant = horloge.instant();
		Map<String, Rapprochement> valides = new HashMap<>(etat.valides());
		int nombre = 0;
		List<Proposition> propositions = new ArrayList<>();
		for (Proposition p : etat.propositions()) {
			if (p.statut() == CalculRapprochement.Statut.RAPPROCHEE && !p.validee()) {
				valides.put(p.transaction().reference(), enregistrer(dossierId, p, collaborateur, maintenant));
				propositions.add(validee(p));
				nombre++;
			} else {
				propositions.add(p);
			}
		}
		EvenementMetier.de("rapprochement.validation-groupee", "valide").avec(collaborateur.identifiantsPourLogs())
				.avec(LOG_DOSSIER, dossierId).avec("nombre", nombre).info();
		return Optional.of(new ValidationGroupee(nombre, new Etat(propositions, valides).vues()));
	}

	/**
	 * Bloc « Réconciliation » de la fiche facture : l'opération du rapprochement validé (gardée telle
	 * qu'elle était à la validation), sinon celle que Pointéo propose, sinon aucune. Vide si le dossier
	 * ou la facture n'est pas accessible. US-26 : avec le lettrage en cours et les lettrages annulés.
	 */
	@Transactional(readOnly = true)
	public Optional<ReconciliationFacture> deLaFacture(Compte collaborateur, Long dossierId, Long factureId) {
		Optional<Dossier> dossier = accessible(collaborateur, dossierId, "rapprochement.facture");
		Optional<Facture> facture = dossier.flatMap(d -> factures.findByIdAndDossierId(factureId, d.getId()));
		if (facture.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(reconciliation(dossier.get(), facture.get()));
	}

	/**
	 * US-26 : état de lettrage de chaque facture lettrée du dossier (colonne « Lettrage » des listes de
	 * factures). Vide si le dossier n'est pas accessible.
	 */
	@Transactional(readOnly = true)
	public Optional<List<EtatLettrageFacture>> lettragesDuDossier(Compte collaborateur, Long dossierId) {
		return accessible(collaborateur, dossierId, "lettrage.liste").map(
				d -> lettrages.findByDossierIdAndAnnuleLeIsNull(d.getId()).stream().map(EtatLettrageFacture::de).toList());
	}

	/**
	 * US-26 RG3 : annuler le lettrage en cours de la facture. L'annulation est gardée (auteur, date) et le
	 * rapprochement validé est annulé avec : la facture repasse « À payer », l'opération redevient une
	 * proposition de Pointéo dans l'onglet Banque.
	 */
	@Transactional
	public ResultatAnnulationLettrage annulerLettrage(Compte collaborateur, Long dossierId, Long factureId) {
		EvenementMetier evenement = EvenementMetier.de("lettrage.annulation", "annule")
				.avec(collaborateur.identifiantsPourLogs()).avec(LOG_DOSSIER, dossierId);
		Optional<Dossier> dossier = AccesDossier.dossierAccessible(dossiers, collaborateur, dossierId);
		Optional<Facture> facture = dossier.flatMap(d -> factures.findByIdAndDossierId(factureId, d.getId()));
		if (facture.isEmpty()) {
			evenement.avec(LOG_ISSUE, ResultatAnnulationLettrage.Issue.INTROUVABLE).warn();
			return ResultatAnnulationLettrage.refuse(ResultatAnnulationLettrage.Issue.INTROUVABLE,
					MESSAGE_FACTURE_INTROUVABLE);
		}
		Optional<Lettrage> enCours = lettrages.findByDossierIdAndFactureIdAndAnnuleLeIsNull(dossierId, factureId);
		if (enCours.isEmpty()) {
			evenement.avec(LOG_ISSUE, ResultatAnnulationLettrage.Issue.SANS_LETTRAGE).warn();
			return ResultatAnnulationLettrage.refuse(ResultatAnnulationLettrage.Issue.SANS_LETTRAGE,
					MESSAGE_SANS_LETTRAGE);
		}
		Lettrage lettrage = enCours.get();
		lettrage.annuler(collaborateur, horloge.instant());
		lettrages.save(lettrage);
		rapprochements.findByDossierIdAndFactureId(dossierId, factureId).ifPresent(rapprochements::delete);
		evenement.avec(LOG_ISSUE, ResultatAnnulationLettrage.Issue.ANNULE).info();
		return new ResultatAnnulationLettrage(ResultatAnnulationLettrage.Issue.ANNULE, null,
				reconciliation(dossier.get(), facture.get()));
	}

	private ReconciliationFacture reconciliation(Dossier dossier, Facture facture) {
		Long dossierId = dossier.getId();
		Long factureId = facture.getId();
		List<VueLettrage> annules = lettrages.findByDossierIdAndFactureIdOrderByLettreLeAscIdAsc(dossierId, factureId)
				.stream().filter(Lettrage::estAnnule).map(VueLettrage::de).toList();
		return reconciliationSansHistorique(dossier, facture).avecHistorique(annules);
	}

	private ReconciliationFacture reconciliationSansHistorique(Dossier dossier, Facture facture) {
		Long dossierId = dossier.getId();
		Long factureId = facture.getId();
		Optional<Rapprochement> valide = rapprochements.findByDossierIdAndFactureId(dossierId, factureId);
		if (valide.isPresent()) {
			Rapprochement r = valide.get();
			return new ReconciliationFacture(
					new ReconciliationFacture.OperationRapprochee(r.getReference(), r.getDateOperation(),
							r.getLibelle(), r.getMontant()),
					CalculRapprochement.Statut.RAPPROCHEE, null,
					facture.getMontantTtc() == null ? null : facture.getMontantTtc().subtract(r.getMontant()),
					VueRapprochement.Validation.de(r),
					lettrages.findByDossierIdAndFactureIdAndAnnuleLeIsNull(dossierId, factureId).map(VueLettrage::de)
							.orElse(null),
					List.of());
		}
		return etat(dossier).propositions().stream()
				.filter(p -> p.facture() != null && factureId.equals(p.facture().getId())).findFirst()
				.map(p -> new ReconciliationFacture(new ReconciliationFacture.OperationRapprochee(
						p.transaction().reference(), p.transaction().date(), p.transaction().libelle(),
						p.transaction().montant()), p.statut(), p.motif(), p.ecart(), null, null, List.of()))
				.orElse(ReconciliationFacture.AUCUNE);
	}

	private Optional<Dossier> accessible(Compte collaborateur, Long dossierId, String evenement) {
		Optional<Dossier> dossier = AccesDossier.dossierAccessible(dossiers, collaborateur, dossierId);
		if (dossier.isEmpty()) {
			EvenementMetier.de(evenement, "introuvable").avec(collaborateur.identifiantsPourLogs())
					.avec(LOG_DOSSIER, dossierId).warn();
		}
		return dossier;
	}

	// US-26 RG1, RG2 : un rapprochement validé lettre aussitôt sa facture avec son paiement.
	private Rapprochement enregistrer(Long dossierId, Proposition p, Compte collaborateur, Instant maintenant) {
		Rapprochement rapprochement = rapprochements.save(new Rapprochement(dossierId, p.transaction(), p.facture(),
				collaborateur, maintenant));
		lettrages.save(new Lettrage(rapprochement));
		return rapprochement;
	}

	// Une proposition validée par la comptable devient « Rapprochée » (l'écart éventuel reste affiché).
	private static Proposition validee(Proposition p) {
		return new Proposition(p.transaction(), CalculRapprochement.Statut.RAPPROCHEE, null, p.ecart(), p.facture(),
				true);
	}

	private static ResultatRapprochement refus(EvenementMetier evenement, ResultatRapprochement.Issue issue,
			String message) {
		evenement.avec(LOG_ISSUE, issue).warn();
		return ResultatRapprochement.refuse(issue, message);
	}

}
