package com.example.gestionfinanciere;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.example.gestionfinanciere.cabinet.Cabinet;
import com.example.gestionfinanciere.cabinet.CabinetRepository;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.compte.CompteRepository;
import com.example.gestionfinanciere.compte.SessionService;
import com.example.gestionfinanciere.dossier.Dossier;
import com.example.gestionfinanciere.dossier.DossierRepository;

// US-58 Bouchon bancaire activé : vrai serveur HTTP et PostgreSQL 16 jetable.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "pointeo.bouchon-bancaire=true")
@Testcontainers
class TransactionIT {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private CabinetRepository cabinets;

	@Autowired
	private CompteRepository comptes;

	@Autowired
	private DossierRepository dossiers;

	@Autowired
	private SessionService sessions;

	@Autowired
	private JdbcTemplate jdbc;

	private final HttpClient http = HttpClient.newHttpClient();

	// Jean, administrateur d'un nouveau cabinet, avec le dossier Boulangerie Dupont ; renvoie le jeton et le dossier.
	static String[] jeanEtSaBoulangerie(CabinetRepository cabinets, CompteRepository comptes,
			DossierRepository dossiers, SessionService sessions) {
		String id = UUID.randomUUID().toString().substring(0, 8);
		String siren = String.valueOf(100_000_000 + Math.abs(id.hashCode() % 900_000_000));
		Cabinet cabinet = cabinets.save(new Cabinet("Cabinet Test", siren, 120, null, Instant.now(), Instant.now()));
		Compte jean = comptes.save(Compte.administrateurDe(cabinet, "jean+" + id + "@cabinet-test.fr", "x",
				"Jean Dupont"));
		Dossier boulangerie = dossiers.save(new Dossier(cabinet, "Boulangerie Dupont", siren, jean, Instant.now()));
		return new String[] { sessions.ouvrir(jean), String.valueOf(boulangerie.getId()) };
	}

	static HttpResponse<String> transactions(HttpClient http, int port, String dossier, String jeton)
			throws IOException, InterruptedException {
		HttpRequest.Builder requete = HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + dossier + "/transactions")).GET();
		if (jeton != null) {
			requete.header("Authorization", "Bearer " + jeton);
		}
		return http.send(requete.build(), HttpResponse.BodyHandlers.ofString());
	}

	// Bouchon activé : le dossier Boulangerie Dupont reçoit le jeu de test, marqué « Bouchon ».
	@Test
	void bouchonActive() throws Exception {
		String[] jeanEtDossier = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);

		HttpResponse<String> reponse = transactions(http, port, jeanEtDossier[1], jeanEtDossier[0]);

		assertThat(reponse.statusCode()).isEqualTo(200);
		assertThat(reponse.body()).contains(
				"\"libelle\":\"PRLV SEPA EDF - Facture electricite octobre\",\"tiers\":\"EDF\",\"montant\":186.40,"
						+ "\"sens\":\"SORTIE\",\"source\":\"BOUCHON\"")
				.contains("\"sens\":\"ENTREE\"").doesNotContain("\"source\":\"BANQUE\"");

		// Dossier d'un autre cabinet -> 404 ; sans connexion -> 401.
		String[] autre = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);
		assertThat(transactions(http, port, autre[1], jeanEtDossier[0]).statusCode()).isEqualTo(404);
		assertThat(transactions(http, port, jeanEtDossier[1], null).statusCode()).isEqualTo(401);
	}

	private HttpResponse<String> valider(String dossier, String reference, String corps, String jeton)
			throws IOException, InterruptedException {
		return http.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + dossier + "/transactions/" + reference
						+ "/validation"))
				.header("Authorization", "Bearer " + jeton).header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(corps)).build(), HttpResponse.BodyHandlers.ofString());
	}

	// US-30 CA1, RG1, RG2 : le prélèvement EDF validé en « Achat » génère son écriture au journal de banque,
	// visible dans l'onglet Banque ; contrôles SQL de la US : zéro écriture déséquilibrée, zéro compte absent.
	@Test
	void us30EcritureDUneOperationValidee() throws Exception {
		String[] jeanEtDossier = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);
		String dossier = jeanEtDossier[1];
		String jeton = jeanEtDossier[0];
		// Plan comptable du dossier (US-41 RG1), copié du plan général comme à la création d'un dossier.
		jdbc.update("""
				insert into compte_comptable (dossier_id, numero, libelle, sous_compte, actif, cree_le)
				select ?, numero, libelle, false, true, now() from plan_comptable_general""", Long.valueOf(dossier));

		HttpResponse<String> absent = valider(dossier, "bouchon-22", """
				{"categorie":"ACHAT","numeroCompte":"6069","tauxTva":20}""", jeton);
		assertThat(absent.statusCode()).isEqualTo(400);
		assertThat(absent.body()).contains("Le compte 6069 n'est pas dans le plan comptable du dossier");

		HttpResponse<String> validee = valider(dossier, "bouchon-22", """
				{"categorie":"ACHAT","tauxTva":20}""", jeton);
		assertThat(validee.statusCode()).isEqualTo(200);
		assertThat(validee.body()).contains("\"reference\":\"bouchon-22\"", "\"categorie\":\"ACHAT\"",
				"\"numeroCompte\":\"607\"", "\"journal\":\"BQ\"",
				"{\"numeroCompte\":\"607\",\"libelleCompte\":\"Achats de marchandises\",\"libelle\":\"PRLV SEPA EDF - Facture electricite octobre\",\"debit\":155.33,\"credit\":0.00}",
				"{\"numeroCompte\":\"44566\"", "\"debit\":31.07",
				"{\"numeroCompte\":\"512\",\"libelleCompte\":\"Banque\"", "\"credit\":186.40",
				"\"totalDebit\":186.40,\"totalCredit\":186.40");
		assertThat(transactions(http, port, dossier, jeton).body()).contains("\"journal\":\"BQ\"");
		assertThat(valider(dossier, "bouchon-22", """
				{"categorie":"ACHAT","tauxTva":20}""", jeton).statusCode()).isEqualTo(409);

		assertThat(jdbc.queryForList("""
				select e.id from ecriture e join ligne_ecriture l on l.ecriture_id = e.id
				group by e.id having sum(l.debit) <> sum(l.credit)""")).isEmpty();
		assertThat(jdbc.queryForList("""
				select l.id from ligne_ecriture l join ecriture e on e.id = l.ecriture_id
				left join compte_comptable c on c.dossier_id = e.dossier_id and c.numero = l.numero_compte
				where c.id is null""")).isEmpty();
	}

	private HttpResponse<String> exporterFec(String dossier, String jeton) throws IOException, InterruptedException {
		return http.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + dossier + "/ecritures/export-fec"))
				.header("Authorization", "Bearer " + jeton).header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString("""
						{"du":"2000-01-01","au":"2099-12-31"}""")).build(), HttpResponse.BodyHandlers.ofString());
	}

	// US-40 CA1, CA2, RG2, RG3 : l'écriture de l'opération validée part dans le FEC, une seule fois, puis ne
	// se modifie plus ; les autres opérations du bouchon, non validées, sont comptées.
	@Test
	void us40ExportFec() throws Exception {
		String[] jeanEtDossier = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);
		String dossier = jeanEtDossier[1];
		String jeton = jeanEtDossier[0];
		jdbc.update("""
				insert into compte_comptable (dossier_id, numero, libelle, sous_compte, actif, cree_le)
				select ?, numero, libelle, false, true, now() from plan_comptable_general""", Long.valueOf(dossier));
		assertThat(valider(dossier, "bouchon-22", """
				{"categorie":"ACHAT","tauxTva":20}""", jeton).statusCode()).isEqualTo(200);

		HttpResponse<String> premier = exporterFec(dossier, jeton);
		assertThat(premier.statusCode()).isEqualTo(200);
		assertThat(premier.body()).contains("\"ecritures\":1", "\"ecrituresDesequilibrees\":0",
				"FEC20991231.txt", "JournalCode\\tJournalLib", "BQ\\tBanque", "\\t607\\tAchats de marchandises\\t")
				.doesNotContain("\"operationsNonValidees\":0");
		assertThat(jdbc.queryForObject("select count(*) from ecriture where dossier_id = ? and exportee_le is not null",
				Integer.class, Long.valueOf(dossier))).isEqualTo(1);

		HttpResponse<String> second = exporterFec(dossier, jeton);
		assertThat(second.statusCode()).isEqualTo(200);
		assertThat(second.body()).contains("\"ecritures\":0", "\"nomFichier\":null");

		Long ecriture = jdbc.queryForObject("select id from ecriture where dossier_id = ?", Long.class,
				Long.valueOf(dossier));
		HttpResponse<String> correction = http.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + dossier + "/ecritures/" + ecriture))
				.header("Authorization", "Bearer " + jeton).header("Content-Type", "application/json")
				.PUT(HttpRequest.BodyPublishers.ofString("""
						{"libelle":"EDF","lignes":[]}""")).build(), HttpResponse.BodyHandlers.ofString());
		assertThat(correction.statusCode()).isEqualTo(409);
	}

	private HttpResponse<String> rapprochement(String methode, String chemin, String corps, String jeton)
			throws IOException, InterruptedException {
		HttpRequest.Builder requete = HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + chemin))
				.header("Authorization", "Bearer " + jeton).header("Content-Type", "application/json");
		requete.method(methode, corps == null ? HttpRequest.BodyPublishers.noBody()
				: HttpRequest.BodyPublishers.ofString(corps));
		return http.send(requete.build(), HttpResponse.BodyHandlers.ofString());
	}

	// US-48 CA1, CA3, RG2 à RG4 : rapprochement du mois du prélèvement EDF validé (512 au crédit de 186,40 €).
	@Test
	void us48RapprochementBancaire() throws Exception {
		String[] jeanEtDossier = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);
		String dossier = jeanEtDossier[1];
		String jeton = jeanEtDossier[0];
		jdbc.update("""
				insert into compte_comptable (dossier_id, numero, libelle, sous_compte, actif, cree_le)
				select ?, numero, libelle, false, true, now() from plan_comptable_general""", Long.valueOf(dossier));
		assertThat(valider(dossier, "bouchon-22", """
				{"categorie":"ACHAT","tauxTva":20}""", jeton).statusCode()).isEqualTo(200);
		String base = dossier + "/rapprochement-bancaire";

		HttpResponse<String> etat = rapprochement("GET", base, null, jeton);
		assertThat(etat.statusCode()).isEqualTo(200);
		assertThat(etat.body()).contains("\"solde512\":-186.40", "\"pointee\":true", "\"pointees\":1",
				"\"nonPointees\":0", "\"rapprocheLe\":null");
		String mois = etat.body().replaceAll(".*\"mois\":\"([0-9-]{7})\".*", "$1");
		Long ligne = jdbc.queryForObject("""
				select l.id from ligne_ecriture l join ecriture e on e.id = l.ecriture_id
				where e.dossier_id = ? and l.numero_compte = '512'""", Long.class, Long.valueOf(dossier));

		// RG3 : dépointer puis repointer la ligne.
		assertThat(rapprochement("PUT", base + "/" + mois + "/lignes/" + ligne, """
				{"pointee":false}""", jeton).body()).contains("\"nonPointees\":1");
		assertThat(rapprochement("PUT", base + "/" + mois + "/lignes/" + ligne, """
				{"pointee":true}""", jeton).body()).contains("\"pointees\":1");
		// CA3 : écart restant.
		HttpResponse<String> ecart = rapprochement("POST", base + "/" + mois, """
				{"soldeReleve":"0"}""", jeton);
		assertThat(ecart.statusCode()).isEqualTo(409);
		assertThat(ecart.body()).contains("Impossible : écart restant de 186,40 €");
		// CA1, RG4 : écart nul, rapproché par Jean ; verrouillé jusqu'à réouverture.
		HttpResponse<String> rapproche = rapprochement("POST", base + "/" + mois, """
				{"soldeReleve":"-186,40"}""", jeton);
		assertThat(rapproche.statusCode()).isEqualTo(200);
		assertThat(rapproche.body()).contains("\"soldeReleve\":-186.40", "\"rapprochePar\":\"Jean Dupont\"");
		assertThat(rapprochement("PUT", base + "/" + mois + "/lignes/" + ligne, """
				{"pointee":false}""", jeton).statusCode()).isEqualTo(409);
		assertThat(rapprochement("DELETE", base + "/" + mois, null, jeton).body()).contains("\"rapprocheLe\":null");
		// RG4 : après l'export, plus rien n'est modifiable.
		assertThat(exporterFec(dossier, jeton).statusCode()).isEqualTo(200);
		assertThat(rapprochement("DELETE", base + "/" + mois, null, jeton).statusCode()).isEqualTo(409);
		assertThat(rapprochement("GET", base, null, jeton).body()).contains("\"exporte\":true");
	}

	// US-59 RG1, RG2 : prélèvement EDF validé sur le compte 401 (paiement du fournisseur) ; balance
	// fournisseur : 401EDF au débit ; RG5 : dossier d'un autre cabinet -> 404.
	@Test
	void us59BalanceFournisseur() throws Exception {
		String[] jeanEtDossier = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);
		String dossier = jeanEtDossier[1];
		String jeton = jeanEtDossier[0];
		jdbc.update("""
				insert into compte_comptable (dossier_id, numero, libelle, sous_compte, actif, cree_le)
				select ?, numero, libelle, false, true, now() from plan_comptable_general""", Long.valueOf(dossier));
		HttpResponse<String> vide = http.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + dossier + "/balance-fournisseur"))
				.header("Authorization", "Bearer " + jeton).GET().build(), HttpResponse.BodyHandlers.ofString());
		assertThat(vide.statusCode()).isEqualTo(200);
		assertThat(vide.body()).contains("\"periode\":null", "\"comptes\":[]");

		assertThat(valider(dossier, "bouchon-22", """
				{"categorie":"ACHAT","numeroCompte":"401","tauxTva":0}""", jeton).statusCode()).isEqualTo(200);
		HttpResponse<String> balance = http.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + dossier + "/balance-fournisseur"))
				.header("Authorization", "Bearer " + jeton).GET().build(), HttpResponse.BodyHandlers.ofString());
		assertThat(balance.statusCode()).isEqualTo(200);
		assertThat(balance.body()).contains("\"compte\":\"401EDF\",\"tiers\":\"EDF\",\"debit\":186.40",
				"\"soldeDebiteur\":186.40");

		String[] autre = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);
		assertThat(http.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + autre[1] + "/balance-fournisseur"))
				.header("Authorization", "Bearer " + jeton).GET().build(), HttpResponse.BodyHandlers.ofString())
				.statusCode()).isEqualTo(404);
	}

	// US-60 RG1, RG2 : virement du Restaurant Le Fournil validé sur le compte 411 (encaissement client) ;
	// balance client : 411RESTAURANT au crédit.
	@Test
	void us60BalanceClient() throws Exception {
		String[] jeanEtDossier = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);
		String dossier = jeanEtDossier[1];
		String jeton = jeanEtDossier[0];
		jdbc.update("""
				insert into compte_comptable (dossier_id, numero, libelle, sous_compte, actif, cree_le)
				select ?, numero, libelle, false, true, now() from plan_comptable_general""", Long.valueOf(dossier));
		assertThat(valider(dossier, "bouchon-24", """
				{"categorie":"VENTE","numeroCompte":"411","tauxTva":0}""", jeton).statusCode()).isEqualTo(200);

		HttpResponse<String> balance = http.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port + "/dossiers/" + dossier + "/balance-client"))
				.header("Authorization", "Bearer " + jeton).GET().build(), HttpResponse.BodyHandlers.ofString());
		assertThat(balance.statusCode()).isEqualTo(200);
		assertThat(balance.body()).contains("\"racine\":\"411\"",
				"\"compte\":\"411RESTAURANT\",\"tiers\":\"Restaurant Le Fournil\"", "\"credit\":640.00",
				"\"soldeCrediteur\":640.00");
	}

	@Autowired
	private org.springframework.context.ApplicationContext contexte;

	// Jeu de démonstration (dev) : le dossier nommé reçoit factures, paiements et rapprochements, une seule
	// fois, par les vrais services (écritures équilibrées, comptes du plan).
	@Test
	void jeuDemo() {
		String[] jeanEtDossier = jeanEtSaBoulangerie(cabinets, comptes, dossiers, sessions);
		Long dossier = Long.valueOf(jeanEtDossier[1]);
		String nom = "Boulangerie Fleurs Julie " + dossier;
		jdbc.update("update dossier set raison_sociale = ? where id = ?", nom, dossier);
		jdbc.update("""
				insert into compte_comptable (dossier_id, numero, libelle, sous_compte, actif, cree_le)
				select ?, numero, libelle, false, true, now() from plan_comptable_general""", dossier);
		com.example.gestionfinanciere.demo.JeuDemoService jeu = new com.example.gestionfinanciere.demo.JeuDemoService(
				nom.toUpperCase(java.util.Locale.ROOT), dossiers, comptes,
				contexte.getBean(com.example.gestionfinanciere.facture.FactureRepository.class),
				contexte.getBean(com.example.gestionfinanciere.facture.LectureFactureService.class),
				contexte.getBean(com.example.gestionfinanciere.facture.CorrectionFactureService.class),
				contexte.getBean(com.example.gestionfinanciere.facture.FactureService.class),
				contexte.getBean(com.example.gestionfinanciere.banque.TransactionService.class),
				contexte.getBean(com.example.gestionfinanciere.banque.ValidationOperationService.class),
				contexte.getBean(com.example.gestionfinanciere.ecriture.RapprochementBancaireService.class),
				contexte.getBean(java.time.Clock.class));

		assertThat(jeu.remplir()).isEqualTo(1);
		assertThat(jeu.remplir()).isZero();

		String compter = "select count(*) from facture where dossier_id = ? and nom_fichier like 'demo-%'";
		assertThat(jdbc.queryForObject(compter, Integer.class, dossier)).isEqualTo(29);
		assertThat(jdbc.queryForObject(compter + " and statut = 'TRAITEE'", Integer.class, dossier)).isEqualTo(24);
		assertThat(jdbc.queryForObject(compter + " and statut = 'A_COMPLETER'", Integer.class, dossier)).isEqualTo(1);
		assertThat(jdbc.queryForObject(compter + " and lecture_statut = 'ECHOUEE'", Integer.class, dossier)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from operation_validee where dossier_id = ?", Integer.class,
				dossier)).isEqualTo(32);
		assertThat(jdbc.queryForObject("select count(*) from ecriture where dossier_id = ?", Integer.class, dossier))
				.isEqualTo(56);
		assertThat(jdbc.queryForObject("""
				select count(*) from rapprochement_bancaire where dossier_id = ? and rapproche_le is not null""",
				Integer.class, dossier)).isPositive();
		assertThat(jdbc.queryForObject("select count(*) from pointage_bancaire where dossier_id = ? and not pointee",
				Integer.class, dossier)).isEqualTo(1);
		// US-59 CA1 : Moulins Bertrand non payé ; US-60 CA1 : Mairie de Lyon non encaissée.
		assertThat(jdbc.queryForObject("""
				select sum(l.credit) - sum(l.debit) from ligne_ecriture l join ecriture e on e.id = l.ecriture_id
				where e.dossier_id = ? and l.numero_compte = '401'""", java.math.BigDecimal.class, dossier))
				.isEqualByComparingTo("2636.40");

		// Le bouchon a glissé : une facture du jeu trop loin de son opération est redatée au démarrage suivant.
		String loyers = "select date_emission from facture where dossier_id = ? and nom_tiers = 'SCI Les Halles'"
				+ " order by date_emission";
		java.util.List<java.time.LocalDate> avant = jdbc.queryForList(loyers, java.time.LocalDate.class, dossier);
		jdbc.update("""
				update facture set date_emission = date_emission - 40 where id = (
				select min(id) from facture where dossier_id = ? and nom_tiers = 'SCI Les Halles')""", dossier);
		assertThat(jdbc.queryForList(loyers, java.time.LocalDate.class, dossier)).isNotEqualTo(avant);
		assertThat(jeu.remplir()).isZero();
		assertThat(jdbc.queryForList(loyers, java.time.LocalDate.class, dossier)).isEqualTo(avant);
	}

}
