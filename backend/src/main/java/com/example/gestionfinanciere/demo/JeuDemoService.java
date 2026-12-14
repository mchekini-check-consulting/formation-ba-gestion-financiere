package com.example.gestionfinanciere.demo;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import com.example.gestionfinanciere.banque.BouchonPaiementsFactures;
import com.example.gestionfinanciere.banque.ResultatValidation;
import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.banque.TransactionService;
import com.example.gestionfinanciere.banque.ValidationOperationService;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.CompteRepository;
import com.example.gestionfinanciere.dossier.AccesDossier;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.ecriture.JournalEcritures;
import com.example.gestionfinanciere.ecriture.RapprochementBancaireService;
import com.example.gestionfinanciere.ecriture.ResultatRapprochementBancaire;
import com.example.gestionfinanciere.ecriture.VueRapprochementBancaire;
import com.example.gestionfinanciere.facture.CorrectionFactureService;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureRepository;
import com.example.gestionfinanciere.facture.FactureService;
import com.example.gestionfinanciere.facture.InformationsFacture;
import com.example.gestionfinanciere.facture.LectureFactureService;
import com.example.gestionfinanciere.facture.ResultatCorrection;
import com.example.gestionfinanciere.facture.ResultatStatut;
import com.example.gestionfinanciere.facture.TypeFichier;
import com.example.gestionfinanciere.logging.EvenementMetier;
import com.example.gestionfinanciere.logging.Loggable;

/**
 * Jeu de démonstration pour tester les US du sprint sur dev : au démarrage, le ou les dossiers dont la
 * raison sociale vaut pointeo.jeu-demo.dossier (POINTEO_JEU_DEMO_DOSSIER, helm.yaml : dev seulement ; vide
 * ailleurs = rien n'est fait) reçoivent factures, validations bancaires et rapprochements (PlanDemo), une
 * seule fois. Tout passe par les services de l'application (mêmes règles, mêmes écritures), au nom du
 * collaborateur qui a créé le dossier. Rien de ce qui existe déjà n'est modifié ni supprimé ; une étape
 * refusée (opération déjà validée par quelqu'un, mois déjà rapproché) est simplement passée.
 */
@Service
@Loggable
public class JeuDemoService {

	private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
	private static final LocalTime HEURE_DEPOT = LocalTime.of(10, 0);
	private static final Duration DUREE_LECTURE = Duration.ofSeconds(4);
	private static final int JOURS_AVANT_DEPOT = 2;
	// Les deux derniers mois restent ouverts : un à rapprocher (US-48 CA1), un avec un écart (CA2).
	private static final int MOIS_OUVERTS = 2;
	private static final String EVENEMENT = "jeu_demo.remplissage";
	private static final String CHAMP_DOSSIER = "dossierId";

	private final String raisonSociale;
	private final DossierRepository dossiers;
	private final CompteRepository comptes;
	private final FactureRepository factures;
	private final LectureFactureService lectures;
	private final CorrectionFactureService corrections;
	private final FactureService statuts;
	private final TransactionService transactions;
	private final ValidationOperationService validations;
	private final RapprochementBancaireService rapprochements;
	private final Clock horloge;

	public JeuDemoService(@Value("${pointeo.jeu-demo.dossier:}") String raisonSociale, DossierRepository dossiers,
			CompteRepository comptes,
			FactureRepository factures, LectureFactureService lectures, CorrectionFactureService corrections,
			FactureService statuts, TransactionService transactions, ValidationOperationService validations,
			RapprochementBancaireService rapprochements, Clock horloge) {
		this.raisonSociale = raisonSociale == null ? "" : raisonSociale.strip();
		this.dossiers = dossiers;
		this.comptes = comptes;
		this.factures = factures;
		this.lectures = lectures;
		this.corrections = corrections;
		this.statuts = statuts;
		this.transactions = transactions;
		this.validations = validations;
		this.rapprochements = rapprochements;
		this.horloge = horloge;
	}

	// Une erreur ici ne doit jamais empêcher l'application de démarrer.
	@EventListener(ApplicationReadyEvent.class)
	public void auDemarrage() {
		try {
			remplir();
		} catch (RuntimeException e) {
			EvenementMetier.de(EVENEMENT, "erreur").avec("erreur", e.getClass().getSimpleName()).warn();
		}
	}

	/** Remplit les dossiers concernés qui n'ont pas encore le jeu ; renvoie leur nombre. */
	public int remplir() {
		if (raisonSociale.isEmpty()) {
			return 0;
		}
		int remplis = 0;
		for (Dossier dossier : dossiers.findByRaisonSocialeIgnoreCase(raisonSociale)) {
			Optional<Compte> auteur = auteur(dossier);
			if (auteur.isEmpty()) {
				EvenementMetier.de(EVENEMENT, "sans_collaborateur").avec(CHAMP_DOSSIER, dossier.getId()).warn();
			} else if (factures.existsByDossierIdAndNomFichierStartingWith(dossier.getId(), PlanDemo.PREFIXE_FICHIER)) {
				int recalees = recaler(dossier, auteur.get());
				EvenementMetier.de(EVENEMENT, "deja_rempli").avec(CHAMP_DOSSIER, dossier.getId())
						.avec("facturesRecalees", recalees).info();
			} else {
				remplir(dossier, auteur.get());
				remplis++;
			}
		}
		return remplis;
	}

	/**
	 * Collaborateur au nom de qui tout est fait : celui qui a créé le dossier s'il y a toujours accès, sinon un
	 * collaborateur du cabinet qui y a accès (US-20) ; vide si personne, et alors rien n'est ajouté.
	 */
	Optional<Compte> auteur(Dossier dossier) {
		return Stream.concat(Stream.ofNullable(dossier.getCreePar()),
				comptes.findByCabinetIdOrderByNomAfficheAsc(dossier.getCabinet().getId()).stream())
				.filter(c -> c.getCabinet() != null && c.getRoleCabinet() != null)
				.filter(c -> AccesDossier.dossierAccessible(dossiers, c, dossier.getId()).isPresent()).findFirst();
	}

	private void remplir(Dossier dossier, Compte auteur) {
		PlanDemo.Plan plan = PlanDemo.plan(LocalDate.ofInstant(horloge.instant(), PARIS),
				operationsFixes(dossier));
		long facturesAjoutees = plan.factures().stream().filter(f -> ajouter(dossier, auteur, f)).count();
		long operations = plan.validations().stream().filter(v -> valider(dossier, auteur, v)).count();
		int moisRapproches = rapprocher(dossier.getId(), auteur);
		EvenementMetier.de(EVENEMENT, "rempli").avec(CHAMP_DOSSIER, dossier.getId())
				.avec("factures", facturesAjoutees).avec("operations", operations)
				.avec("moisRapproches", moisRapproches).info();
	}

	// Opérations fixes du bouchon : sans les paiements simulés de vos factures (BouchonPaiementsFactures),
	// qui sinon recevraient eux aussi une facture de démonstration.
	List<Transaction> operationsFixes(Dossier dossier) {
		return transactions.transactions(dossier).stream()
				.filter(t -> !t.reference().startsWith(BouchonPaiementsFactures.PREFIXE_REFERENCE)).toList();
	}

	/**
	 * Factures du jeu redatées près de leur opération bancaire (PlanDemo.recalages), pour que le
	 * rapprochement (US-25) les propose ; écriture recalculée (US-56 RG5). Vos autres factures ne sont pas
	 * touchées. Renvoie le nombre de factures redatées.
	 */
	int recaler(Dossier dossier, Compte auteur) {
		Map<Long, Facture> demos = factures.findByDossierId(dossier.getId()).stream()
				.filter(f -> f.getNomFichier().startsWith(PlanDemo.PREFIXE_FICHIER))
				.collect(Collectors.toMap(Facture::getId, f -> f));
		Map<Long, LocalDate> dates = PlanDemo.recalages(demos.values().stream()
				.map(f -> new PlanDemo.FactureExistante(f.getId(), f.getSens(), f.getNomTiers(), f.getMontantTtc(),
						f.getDateEmission()))
				.toList(), operationsFixes(dossier));
		int recalees = 0;
		for (Map.Entry<Long, LocalDate> date : dates.entrySet()) {
			Facture f = demos.get(date.getKey());
			InformationsFacture redatee = new InformationsFacture(f.getTypeTiers(), f.getNomTiers(),
					f.getNumeroFacture(), date.getValue(), f.getMontantHt(), f.getMontantTva(), f.getTauxTva(),
					f.getMontantTtc(), f.getCompteContrepartie());
			boolean traitee = f.getStatut() == Facture.Statut.TRAITEE;
			if (corrections.enregistrer(auteur, dossier.getId(), f.getId(), redatee)
					.issue() == ResultatCorrection.Issue.ENREGISTREE
					&& (!traitee || corrections.regenerer(auteur, dossier.getId(), f.getId())
							.issue() == ResultatCorrection.Issue.REGENEREE)) {
				recalees++;
			}
		}
		return recalees;
	}

	// Facture importée, lue, puis menée à son statut ; vrai si tout est passé.
	boolean ajouter(Dossier dossier, Compte auteur, PlanDemo.FactureDemo demo) {
		Instant depot = demo.date().plusDays(JOURS_AVANT_DEPOT).atTime(HEURE_DEPOT).atZone(PARIS).toInstant();
		Facture facture = Facture.importee(dossier, demo.sens(), demo.fichier(), TypeFichier.PDF, depot, auteur,
				FacturePdf.contenu(demo));
		if (demo.statut() != Facture.Statut.RECUE) {
			facture.marquerOuverte(depot);
		}
		Long id = factures.save(facture).getId();
		lectures.enregistrer(id, PlanDemo.lecture(demo), DUREE_LECTURE);
		return switch (demo.statut()) {
			case RECUE -> true;
			case TRAITEE -> corrections.valider(auteur, dossier.getId(), id, demo.informations())
					.issue() == ResultatCorrection.Issue.VALIDEE;
			default -> statuts.changerStatut(auteur, dossier.getId(), id, demo.statut(), demo.motif())
					.issue() == ResultatStatut.Issue.CHANGE;
		};
	}

	private boolean valider(Dossier dossier, Compte auteur, PlanDemo.ValidationDemo validation) {
		return validations.valider(auteur, dossier.getId(), validation.reference(), validation.demande())
				.issue() == ResultatValidation.Issue.VALIDEE;
	}

	/**
	 * US-48 : les mois anciens sont marqués « Rapproché » (solde du relevé = solde du 512). Dans le dernier
	 * mois, la première entrée d'argent est laissée « Non pointée » pour montrer un écart expliqué (CA2).
	 */
	int rapprocher(Long dossierId, Compte auteur) {
		List<String> mois = rapprochements.consulter(auteur, dossierId, null)
				.map(vue -> vue.moisDisponibles().stream().map(JournalEcritures.Periode::code).sorted().toList())
				.orElse(List.of());
		int rapproches = 0;
		for (String m : mois.subList(0, Math.max(0, mois.size() - MOIS_OUVERTS))) {
			Optional<VueRapprochementBancaire> vue = rapprochements.consulter(auteur, dossierId, m);
			if (vue.isPresent() && rapprochements.marquer(auteur, dossierId, m, vue.get().solde512().toPlainString())
					.statut() == ResultatRapprochementBancaire.Statut.OK) {
				rapproches++;
			}
		}
		if (!mois.isEmpty()) {
			String dernier = mois.get(mois.size() - 1);
			rapprochements.consulter(auteur, dossierId, dernier)
					.flatMap(vue -> vue.lignes().stream().filter(l -> l.pointee() && l.debit() != null && l.debit().signum() > 0).findFirst())
					.ifPresent(ligne -> rapprochements.pointer(auteur, dossierId, dernier, ligne.id(), false));
		}
		return rapproches;
	}

}
