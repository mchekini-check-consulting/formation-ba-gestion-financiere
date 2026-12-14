package com.example.gestionfinanciere.facture.lecture;

import java.time.Duration;
import java.util.Optional;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureALire;
import com.example.gestionfinanciere.facture.FichierFacture;
import com.example.gestionfinanciere.facture.LectureFactureService;

/**
 * US-53 RG1 et RG6, US-54 RG1 : lecture en arrière-plan (asynchrone), lancée une fois le dépôt enregistré.
 * La personne qui dépose n'attend pas : la facture reste « Lecture en cours » jusqu'au résultat.
 * Toute erreur pendant la lecture : « Lecture échouée » (CA4), jamais une lecture bloquée.
 */
@Component
public class LanceurLecture {

	private final LectureFactureService lectures;
	private final ExtracteurTexte extracteur;
	private final LecteurAzure azure;

	public LanceurLecture(LectureFactureService lectures, ExtracteurTexte extracteur, LecteurAzure azure) {
		this.lectures = lectures;
		this.extracteur = extracteur;
		this.azure = azure;
	}

	@Async(LectureConfiguration.EXECUTEUR)
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void lancer(DemandeLecture demande) {
		lire(demande.factureId());
	}

	void lire(Long factureId) {
		Optional<FactureALire> aLire = lectures.factureALire(factureId);
		if (aLire.isEmpty()) {
			return;
		}
		long debut = System.nanoTime();
		ResultatLecture resultat;
		try {
			// Azure d'abord ; non configuré ou en échec : lecture habituelle.
			resultat = azure.lire(aLire.get()).orElseGet(() -> lectureHabituelle(aLire.get()));
		} catch (RuntimeException e) {
			resultat = ResultatLecture.illisible();
		}
		lectures.enregistrer(factureId, resultat, Duration.ofNanos(System.nanoTime() - debut));
	}

	private ResultatLecture lectureHabituelle(FactureALire facture) {
		FichierFacture fichier = facture.fichier();
		ExtracteurTexte.TexteLu lu = extracteur.texte(fichier.contenu(), fichier.typeFichier());
		// US-54 : facture client, le tiers est le destinataire et la contrepartie un compte de produit.
		ResultatLecture resultat = facture.sens() == Facture.Sens.VENTE
				? AnalyseurFacture.analyserFactureClient(lu.texte(), facture.entrepriseDuDossier())
				: AnalyseurFacture.analyser(lu.texte());
		return resultat.avecParIa(lu.parIa());
	}

}
