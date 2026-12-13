package com.example.gestionfinanciere.logging;

import java.util.Locale;
import java.util.Map;

/**
 * Logs explicites : phrase en français écrite dans le message ({@code msg}) de chaque ligne, pour lire
 * le dashboard Grafana « Logs métier » comme un journal d'activité. Les champs techniques
 * ({@code event}, {@code outcome}, {@code route}...) restent écrits à côté pour filtrer.
 * Une action ou un événement absent du catalogue garde un libellé lisible construit à partir de son nom.
 */
public final class Libelles {

	// Actions des écrans : « VERBE route déclarée » (jamais les valeurs de l'adresse).
	static final Map<String, String> ACTIONS = Map.ofEntries(
			Map.entry("GET /", "Vérifier que le service répond"),
			Map.entry("POST /auth/activation", "Activer son compte"),
			Map.entry("POST /auth/activation/verifier", "Vérifier le lien d'activation"),
			Map.entry("POST /auth/connexion", "Se connecter"),
			Map.entry("POST /auth/deconnexion", "Se déconnecter"),
			Map.entry("POST /auth/mot-de-passe-oublie", "Demander un nouveau mot de passe"),
			Map.entry("POST /auth/reinitialisation", "Changer son mot de passe"),
			Map.entry("POST /auth/reinitialisation/verifier", "Vérifier le lien de nouveau mot de passe"),
			Map.entry("GET /auth/session", "Vérifier la session"),
			Map.entry("POST /inscription", "Créer un cabinet"),
			Map.entry("GET /modules", "Afficher les modules"),
			Map.entry("GET /clients", "Afficher les clients du cabinet"),
			Map.entry("GET /equipe", "Afficher l'équipe"),
			Map.entry("POST /equipe/invitations", "Inviter un collaborateur"),
			Map.entry("GET /dossiers", "Afficher la liste des dossiers"),
			Map.entry("POST /dossiers", "Créer un dossier"),
			Map.entry("GET /dossiers/{id}", "Ouvrir un dossier"),
			Map.entry("GET /dossiers/{dossierId}/comptables", "Afficher les comptables du dossier"),
			Map.entry("PUT /dossiers/{dossierId}/comptables", "Attribuer des comptables au dossier"),
			Map.entry("POST /dossiers/{dossierId}/invitation", "Inviter le dirigeant"),
			Map.entry("POST /dossiers/{dossierId}/invitation/renvoi", "Renvoyer l'invitation du dirigeant"),
			Map.entry("GET /dossiers/{dossierId}/factures", "Afficher les factures du dossier"),
			Map.entry("POST /dossiers/{dossierId}/factures", "Importer une facture"),
			Map.entry("GET /dossiers/{dossierId}/factures/{factureId}", "Ouvrir une facture"),
			Map.entry("GET /dossiers/{dossierId}/factures/{factureId}/fichier", "Afficher le fichier d'une facture"),
			Map.entry("PUT /dossiers/{dossierId}/factures/{factureId}/informations",
					"Corriger les informations d'une facture"),
			Map.entry("POST /dossiers/{dossierId}/factures/{factureId}/validation", "Valider une facture"),
			Map.entry("PATCH /dossiers/{dossierId}/factures/{factureId}/statut", "Changer le statut d'une facture"),
			Map.entry("POST /dossiers/{dossierId}/factures/{factureId}/ecriture",
					"Recalculer l'écriture d'une facture"),
			Map.entry("GET /dossiers/{dossierId}/factures/{factureId}/rapprochement",
					"Afficher l'opération proposée pour une facture"),
			Map.entry("GET /dossiers/{dossierId}/transactions", "Afficher les opérations bancaires"),
			Map.entry("POST /dossiers/{dossierId}/transactions/{reference}/validation",
					"Valider une opération bancaire"),
			Map.entry("GET /dossiers/{dossierId}/rapprochements", "Afficher les rapprochements proposés"),
			Map.entry("POST /dossiers/{dossierId}/rapprochements/{reference}/validation", "Valider un rapprochement"),
			Map.entry("POST /dossiers/{dossierId}/rapprochements/validation", "Valider tous les rapprochements"),
			Map.entry("POST /dossiers/{dossierId}/factures/{factureId}/lettrage/annulation", "Annuler un lettrage"),
			Map.entry("GET /dossiers/{dossierId}/lettrages", "Afficher le lettrage des factures"),
			Map.entry("GET /dossiers/{dossierId}/rapprochement-bancaire", "Afficher le rapprochement bancaire"),
			Map.entry("POST /dossiers/{dossierId}/rapprochement-bancaire/{mois}", "Marquer un mois rapproché"),
			Map.entry("DELETE /dossiers/{dossierId}/rapprochement-bancaire/{mois}", "Rouvrir un mois rapproché"),
			Map.entry("PUT /dossiers/{dossierId}/rapprochement-bancaire/{mois}/lignes/{ligneId}",
					"Pointer une ligne du relevé"),
			Map.entry("GET /dossiers/{dossierId}/ecritures", "Afficher les écritures"),
			Map.entry("PUT /dossiers/{dossierId}/ecritures/{ecritureId}", "Corriger une écriture"),
			Map.entry("POST /dossiers/{dossierId}/ecritures/export-fec", "Exporter le FEC"),
			Map.entry("GET /dossiers/{dossierId}/grand-livre", "Afficher le grand livre"),
			Map.entry("GET /dossiers/{dossierId}/balance", "Afficher la balance générale"),
			Map.entry("GET /dossiers/{dossierId}/balance-fournisseur", "Afficher la balance fournisseur"),
			Map.entry("GET /dossiers/{dossierId}/balance-client", "Afficher la balance client"),
			Map.entry("GET /dossiers/{dossierId}/plan-comptable", "Afficher le plan comptable"),
			Map.entry("POST /dossiers/{dossierId}/plan-comptable", "Créer un compte du plan comptable"),
			Map.entry("PATCH /dossiers/{dossierId}/plan-comptable/{numeroCompte}",
					"Activer ou désactiver un compte comptable"),
			Map.entry("DELETE /dossiers/{dossierId}/plan-comptable/{numeroCompte}",
					"Supprimer un compte comptable"),
			Map.entry("GET /espace-client/entreprises", "Espace client : afficher ses entreprises"),
			Map.entry("GET /espace-client/factures", "Espace client : afficher ses factures"),
			Map.entry("POST /espace-client/factures", "Espace client : déposer une facture"),
			Map.entry("DELETE /espace-client/factures/{factureId}", "Espace client : supprimer une facture"),
			Map.entry("GET /espace-client/transactions", "Espace client : afficher ses opérations bancaires"));

	// Événements métier (EvenementMetier) : ce qui s'est passé, le résultat est ajouté après.
	static final Map<String, String> EVENEMENTS = Map.ofEntries(
			Map.entry("inscription.creee", "Création d'un cabinet"),
			Map.entry("compte.activation", "Activation d'un compte"),
			Map.entry("session.ouverte", "Ouverture de session"),
			Map.entry("connexion.mot_de_passe", "Connexion par mot de passe"),
			Map.entry("connexion.compte_bloque", "Connexion refusée : compte bloqué"),
			Map.entry("mot_de_passe.lien_demande", "Demande de lien de nouveau mot de passe"),
			Map.entry("mot_de_passe.reinitialisation", "Changement de mot de passe"),
			Map.entry("module.liste", "Affichage des modules"),
			Map.entry("equipe.acces", "Accès à l'équipe"),
			Map.entry("equipe.invitation", "Invitation d'un collaborateur"),
			Map.entry("dossier.creation", "Création d'un dossier"),
			Map.entry("dossier.consultation", "Consultation d'un dossier"),
			Map.entry("dossier.acces", "Accès à un dossier"),
			Map.entry("dossier.comptables", "Consultation des comptables d'un dossier"),
			Map.entry("dossier.attribution", "Attribution de comptables à un dossier"),
			Map.entry("dossier.invitation_dirigeant", "Invitation du dirigeant"),
			Map.entry("dossier.renvoi_invitation_dirigeant", "Renvoi de l'invitation du dirigeant"),
			Map.entry("facture.import", "Import d'une facture"),
			Map.entry("facture.lecture", "Lecture automatique d'une facture"),
			Map.entry("facture.liste", "Affichage des factures"),
			Map.entry("facture.statut", "Changement de statut d'une facture"),
			Map.entry("facture.regeneration_ecriture", "Recalcul de l'écriture d'une facture"),
			Map.entry("ecriture.generation", "Génération d'une écriture comptable"),
			Map.entry("ecriture.correction", "Correction d'une écriture"),
			Map.entry("ecriture.export_fec", "Export du FEC"),
			Map.entry("transaction.liste", "Affichage des opérations bancaires"),
			Map.entry("operation.validation", "Validation d'une opération bancaire"),
			Map.entry("rapprochement.liste", "Affichage des rapprochements proposés"),
			Map.entry("rapprochement.validation", "Validation d'un rapprochement"),
			Map.entry("lettrage.annulation", "Annulation d'un lettrage"),
			Map.entry("lettrage.liste", "Affichage du lettrage des factures"),
			Map.entry("rapprochement_bancaire", "Rapprochement bancaire"),
			Map.entry("plan_comptable.consultation", "Consultation du plan comptable"),
			Map.entry("plan_comptable.creation", "Création d'un compte comptable"),
			Map.entry("plan_comptable.activation", "Activation ou désactivation d'un compte comptable"),
			Map.entry("plan_comptable.suppression", "Suppression d'un compte comptable"),
			Map.entry("espace_client.acces", "Espace client : accès"),
			Map.entry("espace_client.entreprise", "Espace client : affichage des entreprises"),
			Map.entry("espace_client.factures", "Espace client : affichage des factures"),
			Map.entry("espace_client.depot", "Espace client : dépôt d'une facture"),
			Map.entry("espace_client.suppression", "Espace client : suppression d'une facture"),
			Map.entry("espace_client.transactions", "Espace client : affichage des opérations bancaires"),
			Map.entry("kafka.facture_traitee", "Publication d'une facture traitée"),
			Map.entry("jeu_demo.remplissage", "Jeu de démonstration"));

	// Mots des résultats (codes sans accents : facture_importee) remis en français : « facture importée ».
	static final Map<String, String> MOTS = Map.ofEntries(
			Map.entry("ajoutee", "ajoutée"),
			Map.entry("annule", "annulé"),
			Map.entry("attribue", "attribué"),
			Map.entry("bloquee", "bloquée"),
			Map.entry("change", "changé"),
			Map.entry("connecte", "connecté"),
			Map.entry("consulte", "consulté"),
			Map.entry("consultee", "consultée"),
			Map.entry("consultees", "consultées"),
			Map.entry("cree", "créé"),
			Map.entry("creee", "créée"),
			Map.entry("deja", "déjà"),
			Map.entry("deposee", "déposée"),
			Map.entry("ecart", "écart"),
			Map.entry("enregistree", "enregistrée"),
			Map.entry("envoye", "envoyé"),
			Map.entry("envoyee", "envoyée"),
			Map.entry("etat", "état"),
			Map.entry("expire", "expiré"),
			Map.entry("expiree", "expirée"),
			Map.entry("exporte", "exporté"),
			Map.entry("figee", "figée"),
			Map.entry("general", "général"),
			Map.entry("generee", "générée"),
			Map.entry("importee", "importée"),
			Map.entry("modifie", "modifié"),
			Map.entry("modifiee", "modifiée"),
			Map.entry("refuse", "refusé"),
			Map.entry("refusee", "refusée"),
			Map.entry("regeneree", "régénérée"),
			Map.entry("reussie", "réussie"),
			Map.entry("supprime", "supprimé"),
			Map.entry("supprimee", "supprimée"),
			Map.entry("traitee", "traitée"),
			Map.entry("utilise", "utilisé"),
			Map.entry("valide", "validé"),
			Map.entry("validee", "validée"),
			Map.entry("verrouille", "verrouillé"));

	private Libelles() {
	}

	// « Importer une facture » ; action inconnue : « POST /route ».
	public static String action(String verbe, String route) {
		String cle = verbe.toUpperCase(Locale.ROOT) + " " + route;
		return ACTIONS.getOrDefault(cle, cle);
	}

	/**
	 * « Action « Importer une facture » : réussie (201, 120 ms) » ; refusée pour un code 4xx, en erreur
	 * pour un code 5xx.
	 */
	public static String requete(String verbe, String route, int status, long durationMs) {
		String resultat;
		if (status >= 500) {
			resultat = "en erreur";
		} else if (status >= 400) {
			resultat = "refusée";
		} else {
			resultat = "réussie";
		}
		return "Action « %s » : %s (%d, %d ms)".formatted(action(verbe, route), resultat, status, durationMs);
	}

	// « Import d'une facture : facture importée » ; événement inconnu : son nom.
	public static String evenement(String event, String outcome) {
		String quoi = EVENEMENTS.getOrDefault(event, lisible(event));
		return outcome == null || outcome.isBlank() ? quoi : quoi + " : " + lisible(outcome);
	}

	// Règle métier (couche service) : « Règle FactureService.importer : terminée en 12 ms ».
	public static String regle(String methode, boolean reussie, String durationMs) {
		return "Règle %s : %s en %s ms".formatted(methode, reussie ? "terminée" : "en échec", durationMs);
	}

	// facture_importee -> « facture importée », dossier.creation -> « dossier creation ».
	static String lisible(String code) {
		StringBuilder phrase = new StringBuilder();
		for (String mot : code.toLowerCase(Locale.ROOT).split("[_.]")) {
			if (!mot.isEmpty()) {
				phrase.append(phrase.isEmpty() ? "" : " ").append(MOTS.getOrDefault(mot, mot));
			}
		}
		return phrase.toString();
	}

}
