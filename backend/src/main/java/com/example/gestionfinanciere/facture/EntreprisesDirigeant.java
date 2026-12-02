package com.example.gestionfinanciere.facture;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierController;
import com.example.gestionfinanciere.dossier.DossierRepository;
import com.example.gestionfinanciere.logging.EvenementMetier;
import com.example.gestionfinanciere.logging.Loggable;

/**
 * US-17 Entreprises de l'espace client d'un dirigeant (une ou plusieurs, RG1). RG2 : le sélecteur
 * les liste ; RG3, RG4 : chaque appel de l'espace client porte l'entreprise sélectionnée, qui doit
 * être l'une des siennes. Sans entreprise demandée : la première ajoutée.
 */
@Service
@Loggable
public class EntreprisesDirigeant {

	// Une entreprise du sélecteur : nom et SIREN (maquette « Espace client »).
	public record Entreprise(Long id, String raisonSociale, String siren) {
	}

	private final DossierRepository dossiers;

	public EntreprisesDirigeant(DossierRepository dossiers) {
		this.dossiers = dossiers;
	}

	@Transactional(readOnly = true)
	public List<Entreprise> lister(Compte dirigeant) {
		return dossiers.entreprisesDuDirigeant(dirigeant.getId()).stream()
				.map(dossier -> new Entreprise(dossier.getId(), dossier.getRaisonSociale(), dossier.getSiren())).toList();
	}

	/**
	 * Entreprise sur laquelle porte l'appel : celle demandée si le dirigeant y a accès, la première
	 * sans demande ; vide sinon (aucune entreprise, numéro mal écrit ou entreprise d'un autre).
	 */
	@Transactional(readOnly = true)
	public Optional<Long> choisir(Compte dirigeant, String demandee) {
		List<Long> siennes = dossiers.entreprisesDuDirigeant(dirigeant.getId()).stream().map(Dossier::getId).toList();
		if (demandee == null || demandee.isBlank()) {
			return siennes.stream().findFirst();
		}
		Optional<Long> choisie = DossierController.numero(demandee.trim()).filter(siennes::contains);
		if (choisie.isEmpty()) {
			EvenementMetier.de("espace_client.entreprise", "refusee").avec(dirigeant.identifiantsPourLogs())
					.avec("entreprises", siennes.size()).warn();
		}
		return choisie;
	}

}
