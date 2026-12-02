package com.example.gestionfinanciere;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.cabinet.CabinetRepository;
import com.example.gestionfinanciere.compte.AccesEspaceClient;
import com.example.gestionfinanciere.compte.AccesEspaceClientRepository;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.CompteRepository;
import com.example.gestionfinanciere.compte.RoleCabinet;
import com.example.gestionfinanciere.compte.SessionService;

// US-15, US-38, US-16 (espace client du dirigeant) et US-20 (attribution des dossiers) : vrai
// serveur HTTP, migrations Flyway et PostgreSQL 16 jetable.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EspaceClientIT {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

	private static final Pattern ID = Pattern.compile("\"id\":(\\d+)");
	private static final byte[] PDF = "%PDF-1.7\nfacture\n%%EOF".getBytes(StandardCharsets.US_ASCII);
	private static final String LIMITE = "----limite-pointeo";

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private CabinetRepository cabinets;

	@Autowired
	private CompteRepository comptes;

	@Autowired
	private AccesEspaceClientRepository acces;

	@Autowired
	private SessionService sessions;

	private final HttpClient http = HttpClient.newHttpClient();

	private static String unique() {
		return UUID.randomUUID().toString().substring(0, 8);
	}

	private Cabinet cabinet() {
		String id = unique();
		return cabinets.save(new Cabinet("Cabinet Test", String.valueOf(100_000_000
				+ Math.abs(id.hashCode() % 900_000_000)), 120, null, Instant.now(), Instant.now()));
	}

	private Compte collaborateur(Cabinet cabinet, String nom, RoleCabinet role) {
		Compte compte = role == RoleCabinet.ADMINISTRATEUR
				? Compte.administrateurDe(cabinet, unique() + "@cabinet-test.fr", "x", nom)
				: Compte.invite(cabinet, unique() + "@cabinet-test.fr", "x", nom, role);
		compte.activer("x");
		return comptes.save(compte);
	}

	private HttpResponse<String> appel(String methode, String chemin, String json, String jeton)
			throws IOException, InterruptedException {
		HttpRequest.Builder requete = HttpRequest.newBuilder(URI.create("http://localhost:" + port + chemin))
				.header("Content-Type", "application/json")
				.method(methode, json == null ? HttpRequest.BodyPublishers.noBody()
						: HttpRequest.BodyPublishers.ofString(json));
		if (jeton != null) {
			requete.header("Authorization", "Bearer " + jeton);
		}
		return http.send(requete.build(), HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> deposer(String sens, String nom, byte[] contenu, String jeton)
			throws IOException, InterruptedException {
		ByteArrayOutputStream corps = new ByteArrayOutputStream();
		corps.writeBytes(("--" + LIMITE + "\r\nContent-Disposition: form-data; name=\"fichier\"; filename=\"" + nom
				+ "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
		corps.writeBytes(contenu);
		corps.writeBytes(("\r\n--" + LIMITE + "--\r\n").getBytes(StandardCharsets.UTF_8));
		HttpRequest requete = HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/espace-client/factures?sens=" + sens))
				.header("Content-Type", "multipart/form-data; boundary=" + LIMITE)
				.header("Authorization", "Bearer " + jeton)
				.POST(HttpRequest.BodyPublishers.ofByteArray(corps.toByteArray())).build();
		return http.send(requete, HttpResponse.BodyHandlers.ofString());
	}

	// Dirigeant et son accès à l'entreprise (US-17), comme après une invitation.
	private Compte dirigeant(Compte compte, Long dossier) {
		Compte enregistre = comptes.save(compte);
		acces.save(new AccesEspaceClient(enregistre, dossier, Instant.now()));
		return enregistre;
	}

	private static Long id(HttpResponse<String> reponse) {
		Matcher id = ID.matcher(reponse.body());
		assertThat(id.find()).isTrue();
		return Long.valueOf(id.group(1));
	}

	private Long dossier(String jeton, String raisonSociale) throws IOException, InterruptedException {
		String siren = String.valueOf(100_000_000 + Math.abs(unique().hashCode() % 900_000_000));
		return id(appel("POST", "/dossiers",
				"{\"raisonSociale\":\"" + raisonSociale + "\",\"siren\":\"" + siren + "\"}", jeton));
	}

	// US-15 CA1, CA2 ; US-38 CA1 ; US-16 CA1 et CA2 ; le cabinet voit tout de suite les dépôts.
	@Test
	void depotSuiviEtSuppression() throws Exception {
		Cabinet cabinet = cabinet();
		String lucie = sessions.ouvrir(collaborateur(cabinet, "Lucie Bernard", RoleCabinet.ADMINISTRATEUR));
		Long dossier = dossier(lucie, "Boulangerie Martin");
		Compte dirigeante = Compte.dirigeantInvite(dossier, unique() + "@boulangerie-test.fr", "x", "Sophie Martin");
		dirigeante.activer("x");
		String sophie = sessions.ouvrir(dirigeant(dirigeante, dossier));

		HttpResponse<String> achat = deposer("ACHAT", "facture-moulins-bertrand-0142.pdf", PDF, sophie);
		assertThat(achat.statusCode()).isEqualTo(201);
		assertThat(achat.body()).contains("\"nomFichier\":\"facture-moulins-bertrand-0142.pdf\"",
				"\"supprimable\":true");
		Long facture = id(achat);

		HttpResponse<String> refus = deposer("ACHAT", "releve.xlsx", new byte[] { 'P', 'K', 3, 4 }, sophie);
		assertThat(refus.statusCode()).isEqualTo(400);
		assertThat(refus.body()).contains("Format non accepté : PDF, JPG ou PNG uniquement");

		assertThat(deposer("VENTE", "facture-client-FC-2026-031.pdf", PDF, sophie).statusCode()).isEqualTo(201);

		// US-15 RG3 / US-38 CA1 : chaque facture dans son onglet, côté cabinet, avec « Nouvelle ».
		String achatsCabinet = appel("GET", "/dossiers/" + dossier + "/factures?sens=ACHAT", null, lucie).body();
		assertThat(achatsCabinet).contains("facture-moulins-bertrand-0142.pdf", "\"deposeePar\":\"Sophie Martin\"",
				"\"nouvelle\":true").doesNotContain("FC-2026-031");
		assertThat(appel("GET", "/dossiers/" + dossier + "/factures?sens=VENTE", null, lucie).body())
				.contains("FC-2026-031").doesNotContain("moulins");

		// US-16 RG1 : Sophie voit ses dépôts dans chaque onglet.
		assertThat(appel("GET", "/espace-client/factures?sens=ACHAT", null, sophie).body())
				.contains("moulins").doesNotContain("FC-2026-031");

		// US-16 CA2 : Lucie ouvre la facture -> Sophie ne peut plus la supprimer.
		assertThat(appel("GET", "/dossiers/" + dossier + "/factures/" + facture + "/fichier", null, lucie)
				.statusCode()).isEqualTo(200);
		assertThat(appel("GET", "/espace-client/factures?sens=ACHAT", null, sophie).body())
				.contains("\"supprimable\":false");
		assertThat(appel("DELETE", "/espace-client/factures/" + facture, null, sophie).statusCode()).isEqualTo(409);

		// US-16 CA1 : facture jamais ouverte -> supprimée de l'espace et du dossier.
		Long ticket = id(deposer("ACHAT", "ticket-carburant.pdf", PDF, sophie));
		assertThat(appel("DELETE", "/espace-client/factures/" + ticket, null, sophie).statusCode()).isEqualTo(204);
		assertThat(appel("GET", "/espace-client/factures?sens=ACHAT", null, sophie).body())
				.doesNotContain("ticket-carburant");
		assertThat(appel("GET", "/dossiers/" + dossier + "/factures?sens=ACHAT", null, lucie).body())
				.doesNotContain("ticket-carburant");

		// Le cabinet n'a pas accès à l'espace client ; sans connexion non plus.
		assertThat(appel("GET", "/espace-client/factures", null, lucie).statusCode()).isEqualTo(403);
		assertThat(appel("GET", "/espace-client/factures", null, null).statusCode()).isEqualTo(401);
	}

	private HttpResponse<String> statut(Long dossier, Long facture, String json, String jeton)
			throws IOException, InterruptedException {
		return appel("PATCH", "/dossiers/" + dossier + "/factures/" + facture + "/statut", json, jeton);
	}

	// US-51 CA1 à CA4, RG4 (historique, supprimé avec la facture) et RG5 : Lucie suit le traitement, Sophie le voit.
	@Test
	void us51StatutDeTraitement() throws Exception {
		Cabinet cabinet = cabinet();
		String lucie = sessions.ouvrir(collaborateur(cabinet, "Lucie Moreau", RoleCabinet.ADMINISTRATEUR));
		Long dossier = dossier(lucie, "Boulangerie Dupont");
		Compte dirigeante = Compte.dirigeantInvite(dossier, unique() + "@boulangerie-test.fr", "x", "Sophie Dupont");
		dirigeante.activer("x");
		String sophie = sessions.ouvrir(dirigeant(dirigeante, dossier));
		Long edf = id(deposer("ACHAT", "facture-edf.pdf", PDF, sophie));
		Long f107 = id(deposer("ACHAT", "F-107.pdf", PDF, sophie));

		// CA4 : de « Reçue », « Traitée » n'est pas proposée, et refusée si on l'envoie quand même.
		assertThat(appel("GET", "/dossiers/" + dossier + "/factures?sens=ACHAT", null, lucie).body())
				.contains("\"statut\":\"RECUE\"", "\"statutsPossibles\":[\"EN_COURS\",\"A_COMPLETER\"]");
		assertThat(statut(dossier, edf, "{\"statut\":\"TRAITEE\"}", lucie).statusCode()).isEqualTo(409);

		// CA3 : « À compléter » sans motif -> « Indiquez le motif », le statut ne change pas.
		HttpResponse<String> sansMotif = statut(dossier, edf, "{\"statut\":\"A_COMPLETER\",\"motif\":\" \"}", lucie);
		assertThat(sansMotif.statusCode()).isEqualTo(400);
		assertThat(sansMotif.body()).contains("Indiquez le motif");

		// CA1 : En cours de traitement puis Traitée, visible chez Lucie et chez Sophie.
		assertThat(statut(dossier, edf, "{\"statut\":\"EN_COURS\"}", lucie).statusCode()).isEqualTo(200);
		HttpResponse<String> traitee = statut(dossier, edf, "{\"statut\":\"TRAITEE\"}", lucie);
		assertThat(traitee.statusCode()).isEqualTo(200);
		assertThat(traitee.body()).contains("\"statut\":\"TRAITEE\"", "\"statutsPossibles\":[]");

		// CA2 : F-107 « À compléter » avec motif, vu par Sophie.
		statut(dossier, f107, "{\"statut\":\"EN_COURS\"}", lucie);
		assertThat(statut(dossier, f107, "{\"statut\":\"A_COMPLETER\",\"motif\":\"Facture illisible\"}", lucie)
				.statusCode()).isEqualTo(200);
		assertThat(appel("GET", "/espace-client/factures?sens=ACHAT", null, sophie).body()).containsSubsequence(
				"\"nomFichier\":\"F-107.pdf\"", "\"statut\":\"A_COMPLETER\",\"motif\":\"Facture illisible\"",
				"\"nomFichier\":\"facture-edf.pdf\"", "\"supprimable\":false,\"statut\":\"TRAITEE\"");

		// RG5 : la facture traitée ne peut plus être supprimée ; F-107 (jamais ouverte), oui, avec son historique.
		assertThat(appel("DELETE", "/espace-client/factures/" + edf, null, sophie).statusCode()).isEqualTo(409);
		assertThat(appel("DELETE", "/espace-client/factures/" + f107, null, sophie).statusCode()).isEqualTo(204);

		// Réservé au cabinet du dossier.
		assertThat(statut(dossier, edf, "{\"statut\":\"EN_COURS\"}", sophie).statusCode()).isEqualTo(403);
		String autreCabinet = sessions.ouvrir(collaborateur(cabinet(), "Paul Martin", RoleCabinet.ADMINISTRATEUR));
		assertThat(statut(dossier, edf, "{\"statut\":\"EN_COURS\"}", autreCabinet).statusCode()).isEqualTo(404);
	}

	// Attend la fin de la lecture automatique (arrière-plan) : page de la facture lue toutes les 200 ms,
	// 30 secondes au plus.
	private String apresLecture(Long dossier, Long facture, String jeton) {
		AtomicReference<String> page = new AtomicReference<>("");
		Awaitility.await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200)).until(() -> {
			page.set(appel("GET", "/dossiers/" + dossier + "/factures/" + facture, null, jeton).body());
			return !page.get().contains("\"statut\":\"EN_COURS\"");
		});
		return page.get();
	}

	// US-53 : la facture fournisseur déposée par Sophie est lue toute seule ; résultat chez Lucie.
	@Test
	void us53LectureAutomatique() throws Exception {
		Cabinet cabinet = cabinet();
		String lucie = sessions.ouvrir(collaborateur(cabinet, "Lucie Moreau", RoleCabinet.ADMINISTRATEUR));
		Long dossier = dossier(lucie, "Boulangerie Dupont");
		Compte dirigeante = Compte.dirigeantInvite(dossier, unique() + "@boulangerie-test.fr", "x", "Sophie Dupont");
		dirigeante.activer("x");
		String sophie = sessions.ouvrir(dirigeant(dirigeante, dossier));
		byte[] edfPdf;
		try (var flux = getClass().getResourceAsStream("/exemples/facture-electricite-octobre.pdf")) {
			edfPdf = flux.readAllBytes();
		}

		// RG1, RG6 : dépôt immédiat, lecture en arrière-plan.
		Long edf = id(deposer("ACHAT", "facture-edf-juin.pdf", edfPdf, sophie));
		Long illisible = id(deposer("ACHAT", "scan-flou.pdf", PDF, sophie));
		Long vente = id(deposer("VENTE", "facture-client.pdf", edfPdf, sophie));

		// CA1 : les 9 champs ; contrepartie proposée « À vérifier ».
		assertThat(apresLecture(dossier, edf, lucie)).contains("\"statut\":\"LUE\"",
				"\"typeTiers\":\"FOURNISSEUR\"", "\"nomTiers\":\"EDF\"", "\"numeroFacture\":\"F-2026-0611\"",
				"\"dateEmission\":\"2026-06-12\"", "\"montantHt\":155.33", "\"montantTva\":31.07",
				"\"tauxTva\":20.00", "\"montantTtc\":186.40", "\"compteContrepartie\":\"606\"",
				"\"aVerifier\":[\"COMPTE_CONTREPARTIE\"]", "\"aRenseigner\":[]");
		// CA4 : rien de lisible -> « Lecture échouée ».
		assertThat(apresLecture(dossier, illisible, lucie)).contains("\"statut\":\"ECHOUEE\"");
		// US-54 : facture client lue aussi ; le tiers n'est jamais l'entreprise du dossier (RG3).
		assertThat(apresLecture(dossier, vente, lucie)).contains("\"statut\":\"LUE\"", "\"typeTiers\":\"CLIENT\"")
				.doesNotContain("\"nomTiers\":\"Boulangerie Dupont\"");

		// Liste : statut de lecture, pastille « À vérifier » ; tiers, date et TTC lus (vides si illisible).
		assertThat(appel("GET", "/dossiers/" + dossier + "/factures?sens=ACHAT", null, lucie).body()).contains(
				"\"lecture\":\"LUE\",\"lectureAVerifier\":true,\"nomTiers\":\"EDF\",\"dateEmission\":\"2026-06-12\","
						+ "\"montantTtc\":186.40",
				"\"lecture\":\"ECHOUEE\",\"lectureAVerifier\":false,\"nomTiers\":null,\"dateEmission\":null,"
						+ "\"montantTtc\":null");

		// Suppression d'une facture lue : ses champs lus partent avec elle.
		assertThat(appel("DELETE", "/espace-client/factures/" + illisible, null, sophie).statusCode()).isEqualTo(204);
	}

	// US-20 CA1, CA2, RG3 : attribution, accès limité du comptable, attribution automatique.
	@Test
	void attributionDesDossiers() throws Exception {
		Cabinet cabinet = cabinet();
		String jean = sessions.ouvrir(collaborateur(cabinet, "Jean Dupont", RoleCabinet.ADMINISTRATEUR));
		Compte lucieCompte = collaborateur(cabinet, "Lucie Bernard", RoleCabinet.COMPTABLE);
		String lucie = sessions.ouvrir(lucieCompte);
		Long garage = dossier(jean, "Garage Morel SAS");

		// CA2 : non attribué -> introuvable pour Lucie, absent de sa liste.
		HttpResponse<String> refus = appel("GET", "/dossiers/" + garage, null, lucie);
		assertThat(refus.statusCode()).isEqualTo(404);
		assertThat(refus.body()).contains("Dossier introuvable ou accès non autorisé");
		assertThat(appel("GET", "/dossiers/" + garage + "/factures", null, lucie).statusCode()).isEqualTo(404);
		assertThat(appel("GET", "/dossiers", null, lucie).body()).doesNotContain("Garage Morel SAS");
		assertThat(appel("GET", "/dossiers/" + garage + "/comptables", null, jean).body())
				.contains("\"nomAffiche\":\"Lucie Bernard\",\"attribue\":false", "\"modifiable\":true");

		// CA1 : Jean l'attribue à Lucie -> elle le voit.
		HttpResponse<String> attribution = appel("PUT", "/dossiers/" + garage + "/comptables",
				"{\"comptableIds\":[" + lucieCompte.getId() + "]}", jean);
		assertThat(attribution.statusCode()).isEqualTo(200);
		assertThat(attribution.body()).contains("\"attribue\":true");
		assertThat(appel("GET", "/dossiers", null, lucie).body()).contains("Garage Morel SAS",
				"\"comptables\":[\"Lucie Bernard\"]");
		assertThat(appel("GET", "/dossiers/" + garage, null, lucie).statusCode()).isEqualTo(200);
		assertThat(appel("GET", "/dossiers/" + garage + "/comptables", null, lucie).body())
				.contains("\"modifiable\":false");

		// RG1 : Lucie n'attribue pas ; RG3 : le dossier qu'elle crée lui est attribué.
		assertThat(appel("PUT", "/dossiers/" + garage + "/comptables", "{\"comptableIds\":[]}", lucie).statusCode())
				.isEqualTo(403);
		Long sien = dossier(lucie, "Fleurs Martin EURL");
		assertThat(appel("GET", "/dossiers/" + sien, null, lucie).statusCode()).isEqualTo(200);

		// Retrait : liste vide -> Lucie ne voit plus Garage Morel SAS.
		assertThat(appel("PUT", "/dossiers/" + garage + "/comptables", "{\"comptableIds\":[]}", jean).statusCode())
				.isEqualTo(200);
		assertThat(appel("GET", "/dossiers/" + garage, null, lucie).statusCode()).isEqualTo(404);
	}


	// US-17 CA1 : Sophie, déjà dirigeante active de la Boulangerie, est invitée pour la Pâtisserie ->
	// pas de nouveau compte, les deux entreprises dans son sélecteur. CA2 : la facture déposée dans la
	// Pâtisserie n'apparaît que dans ce dossier ; RG1 : une entreprise d'un autre lui reste fermée.
	@Test
	void us17PlusieursEntreprises() throws Exception {
		Cabinet cabinet = cabinet();
		String lucie = sessions.ouvrir(collaborateur(cabinet, "Lucie Bernard", RoleCabinet.ADMINISTRATEUR));
		Long boulangerie = dossier(lucie, "Boulangerie Martin");
		Long patisserie = dossier(lucie, "Patisserie Martin");
		Long autre = dossier(lucie, "Garage Morel");
		String email = unique() + "@boulangerie-test.fr";
		String invitation = "{\"prenom\":\"Sophie\",\"nom\":\"Martin\",\"email\":\"" + email + "\"}";

		assertThat(appel("POST", "/dossiers/" + boulangerie + "/invitation", invitation, lucie).body())
				.contains("\"etatEspaceClient\":\"INVITE\"");
		Compte compte = comptes.findByEmail(email).orElseThrow();
		compte.activer("x");
		String sophie = sessions.ouvrir(comptes.save(compte));

		HttpResponse<String> ajout = appel("POST", "/dossiers/" + patisserie + "/invitation", invitation, lucie);
		assertThat(ajout.statusCode()).isEqualTo(201);
		assertThat(ajout.body()).contains("\"etatEspaceClient\":\"ACTIF\"");
		assertThat(comptes.findAll()).filteredOn(c -> email.equals(c.getEmail())).hasSize(1);
		assertThat(appel("GET", "/dossiers/" + patisserie, null, lucie).body())
				.contains("\"etatEspaceClient\":\"ACTIF\"");

		// RG2 : le sélecteur liste ses deux entreprises.
		assertThat(appel("GET", "/espace-client/entreprises", null, sophie).body())
				.containsSubsequence("{\"id\":" + boulangerie + ",\"raisonSociale\":\"Boulangerie Martin\",\"siren\":\"",
						"{\"id\":" + patisserie + ",\"raisonSociale\":\"Patisserie Martin\",\"siren\":\"");

		// CA2 : dépôt dans la Pâtisserie, visible seulement dans ce dossier.
		Long facture = id(deposer("ACHAT&entreprise=" + patisserie, "farine.pdf", PDF, sophie));
		assertThat(appel("GET", "/dossiers/" + patisserie + "/factures?sens=ACHAT", null, lucie).body())
				.contains("farine.pdf");
		assertThat(appel("GET", "/dossiers/" + boulangerie + "/factures?sens=ACHAT", null, lucie).body())
				.doesNotContain("farine.pdf");
		assertThat(appel("GET", "/espace-client/factures?sens=ACHAT&entreprise=" + patisserie, null, sophie).body())
				.contains("farine.pdf");
		// Sans entreprise : la première (Boulangerie).
		assertThat(appel("GET", "/espace-client/factures?sens=ACHAT", null, sophie).body()).isEqualTo("[]");
		assertThat(appel("DELETE", "/espace-client/factures/" + facture + "?entreprise=" + boulangerie, null, sophie)
				.statusCode()).isEqualTo(404);

		// Entreprise d'un autre : refusée.
		assertThat(appel("GET", "/espace-client/factures?sens=ACHAT&entreprise=" + autre, null, sophie).statusCode())
				.isEqualTo(404);
		assertThat(deposer("ACHAT&entreprise=" + autre, "x.pdf", PDF, sophie).statusCode()).isEqualTo(404);
		assertThat(appel("DELETE", "/espace-client/factures/" + facture + "?entreprise=" + patisserie, null, sophie)
				.statusCode()).isEqualTo(204);
	}

}
