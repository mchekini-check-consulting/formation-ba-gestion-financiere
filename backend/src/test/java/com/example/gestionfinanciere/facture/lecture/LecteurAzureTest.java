package com.example.gestionfinanciere.facture.lecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.example.gestionfinanciere.facture.ChampFacture;
import com.example.gestionfinanciere.facture.Facture;
import com.example.gestionfinanciere.facture.FactureALire;
import com.example.gestionfinanciere.facture.FichierFacture;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Lecture par Azure OpenAI, sans appeler le vrai service : un faux serveur local répond à sa place. */
class LecteurAzureTest {

	private static final ObjectMapper JSON = new ObjectMapper();
	private static final String EDF = """
			{"lisible":true,"nomTiers":"EDF","numeroFacture":"F-2026-0611","dateEmission":"2026-06-12",
			 "montantHt":155.33,"montantTva":31.07,"montantTtc":186.4,
			 "lignesTva":[{"taux":20,"baseHt":155.33,"montantTva":31.07}],
			 "compteContrepartie":"606","champsDouteux":[]}""";

	private final ExtracteurTexte extracteur = new ExtracteurTexte(mock(MoteurOcr.class));
	private final AtomicReference<String> chemin = new AtomicReference<>();
	private final AtomicReference<String> cle = new AtomicReference<>();
	private final AtomicReference<String> demande = new AtomicReference<>();
	private HttpServer serveur;
	private volatile int code = 200;
	private volatile String reponse;

	@BeforeEach
	void demarrer() throws IOException {
		serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		serveur.createContext("/", echange -> {
			demande.set(new String(echange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			chemin.set(echange.getRequestURI().toString());
			cle.set(echange.getRequestHeaders().getFirst("api-key"));
			byte[] corps = reponse.getBytes(StandardCharsets.UTF_8);
			echange.sendResponseHeaders(code, corps.length);
			echange.getResponseBody().write(corps);
			echange.close();
		});
		serveur.start();
	}

	@AfterEach
	void arreter() {
		serveur.stop(0);
	}

	private String adresse() {
		return "http://127.0.0.1:" + serveur.getAddress().getPort();
	}

	private LecteurAzure lecteur(String adresse, String cleApi, String deploiement, String version) {
		return new LecteurAzure(JSON, extracteur, adresse, cleApi, deploiement, version, Duration.ofSeconds(10));
	}

	private static FactureALire facture(Facture.Sens sens) {
		return new FactureALire(new FichierFacture("f.png", "image/png", new byte[] { 1, 2, 3 }), sens,
				"Boulangerie Martin");
	}

	private Optional<ResultatLecture> lire(Facture.Sens sens, String champs) {
		reponse = JSON.writeValueAsString(
				Map.of("choices", List.of(Map.of("message", Map.of("role", "assistant", "content", champs)))));
		return lecteur(adresse(), "cle-de-test", "gpt-4o", "").lire(facture(sens));
	}

	// Facture fournisseur : champs repris ; seule la contrepartie, une proposition, est « À vérifier ».
	@Test
	void factureFournisseur() {
		ResultatLecture lu = lire(Facture.Sens.ACHAT, EDF).orElseThrow();

		assertTrue(lu.lisible());
		assertEquals("FOURNISSEUR", lu.typeTiers());
		assertEquals("EDF", lu.nomTiers());
		assertEquals("F-2026-0611", lu.numeroFacture());
		assertEquals(LocalDate.of(2026, 6, 12), lu.dateEmission());
		assertEquals(new BigDecimal("155.33"), lu.montantHt());
		assertEquals(new BigDecimal("31.07"), lu.montantTva());
		assertEquals(new BigDecimal("20.00"), lu.tauxTva());
		assertEquals(new BigDecimal("186.40"), lu.montantTtc());
		assertEquals("606", lu.compteContrepartie());
		assertEquals(Set.of(ChampFacture.COMPTE_CONTREPARTIE), lu.aVerifier());
		assertTrue(lu.aRenseigner().isEmpty());
		assertTrue(lu.parIa());
	}

	// Demande envoyée : adresse, clé, modèle, format imposé, image et comptes de charge seulement.
	@Test
	void demandeEnvoyee() {
		lire(Facture.Sens.ACHAT, EDF);

		assertEquals("/openai/v1/chat/completions", chemin.get());
		assertEquals("cle-de-test", cle.get());
		JsonNode corps = JSON.readTree(demande.get());
		assertEquals("gpt-4o", corps.path("model").asString());
		assertEquals("json_schema", corps.path("response_format").path("type").asString());
		assertEquals("data:image/png;base64,AQID", corps.path("messages").path(1).path("content").path(1)
				.path("image_url").path("url").asString());
		String consigne = corps.path("messages").path(0).path("content").asString();
		assertTrue(consigne.contains("626 (Frais postaux"));
		assertFalse(consigne.contains("706 ("));
	}

	// Facture client : plusieurs taux ; l'entreprise du dossier n'est jamais le client ; compte inconnu remplacé.
	@Test
	void factureClientPlusieursTaux() {
		ResultatLecture lu = lire(Facture.Sens.VENTE, """
				{"lisible":true,"nomTiers":"BOULANGERIE MARTIN SARL","numeroFacture":" ","dateEmission":"12/06/2026",
				 "montantHt":150,"montantTva":22.75,"montantTtc":172.75,
				 "lignesTva":[{"taux":5.5,"baseHt":null,"montantTva":2.75},{"taux":20,"baseHt":100,"montantTva":20},
				  {"taux":20,"baseHt":100,"montantTva":20},{"taux":80,"baseHt":1,"montantTva":1}],
				 "compteContrepartie":"606","champsDouteux":["NOM_TIERS","MONTANT_HT"]}""").orElseThrow();

		assertEquals("CLIENT", lu.typeTiers());
		assertNull(lu.nomTiers());
		assertNull(lu.tauxTva());
		assertTrue(lu.tauxMultiple());
		assertEquals(List.of(new TvaParTaux(new BigDecimal("20.00"), new BigDecimal("100.00"), new BigDecimal("20.00")),
				new TvaParTaux(new BigDecimal("5.50"), null, new BigDecimal("2.75"))), lu.detailTva());
		assertEquals("706", lu.compteContrepartie());
		assertEquals(Set.of(ChampFacture.MONTANT_HT, ChampFacture.COMPTE_CONTREPARTIE), lu.aVerifier());
		assertEquals(Set.of(ChampFacture.NOM_TIERS, ChampFacture.NUMERO_FACTURE, ChampFacture.DATE_EMISSION),
				lu.aRenseigner());
	}

	// HT + TVA différent du TTC, et TVA par taux différente de la TVA totale : « À vérifier ».
	@Test
	void montantsIncoherents() {
		ResultatLecture lu = lire(Facture.Sens.ACHAT, """
				{"lisible":true,"nomTiers":"Metro","montantHt":100,"montantTva":20,"montantTtc":150,
				 "lignesTva":[{"taux":20,"baseHt":50,"montantTva":10},{"taux":10,"baseHt":50,"montantTva":5}]}""")
				.orElseThrow();

		assertTrue(lu.aVerifier().containsAll(Set.of(ChampFacture.MONTANT_HT, ChampFacture.MONTANT_TVA,
				ChampFacture.MONTANT_TTC, ChampFacture.TAUX_TVA)));
		assertEquals("607", lu.compteContrepartie());
	}

	// Pas une facture, ou aucun montant exploitable : « Lecture échouée ».
	@Test
	void illisible() {
		assertFalse(lire(Facture.Sens.ACHAT, "{\"lisible\":false,\"montantTtc\":12}").orElseThrow().lisible());
		assertFalse(lire(Facture.Sens.ACHAT, "{\"lisible\":true,\"montantTtc\":99999999999}").orElseThrow().lisible());
	}

	// Azure en échec : vide, la lecture habituelle prend le relais, jamais d'exception.
	@Test
	void azureEnEchec() {
		assertTrue(lire(Facture.Sens.ACHAT, "").isEmpty());
		assertTrue(lire(Facture.Sens.ACHAT, "pas du json").isEmpty());
		code = 429;
		assertTrue(lire(Facture.Sens.ACHAT, EDF).isEmpty());
		LecteurAzure lecteur = lecteur(adresse(), "cle", "gpt-4o", "");
		serveur.stop(0);
		assertTrue(lecteur.lire(facture(Facture.Sens.ACHAT)).isEmpty());
	}

	// Adresse complète copiée depuis Azure, avec une version d'API : seul le nom de la ressource est gardé.
	@Test
	void adresseAvecVersion() {
		lire(Facture.Sens.ACHAT, EDF);
		assertTrue(lecteur(adresse() + "/openai/deployments/autre/chat/completions?api-version=x", " cle ", "mon gpt",
				"2024-10-21").lire(facture(Facture.Sens.ACHAT)).isPresent());
		assertEquals("/openai/deployments/mon%20gpt/chat/completions?api-version=2024-10-21", chemin.get());
		assertEquals("cle", cle.get());
	}

	// Configuration absente, incomplète ou invalide : aucun appel.
	@ParameterizedTest
	@CsvSource({ "'','',''", "https://x.openai.azure.com,'',gpt-4o", "'',cle,gpt-4o", "https://x.openai.azure.com,cle,''",
			"adresse invalide,cle,gpt-4o", "https:///chemin,cle,gpt-4o" })
	void nonConfigure(String adresse, String cleApi, String deploiement) {
		assertTrue(lecteur(adresse, cleApi, deploiement, "").lire(facture(Facture.Sens.ACHAT)).isEmpty());
		assertNull(demande.get());
	}

	// Fichier illisible : rien à envoyer.
	@Test
	void fichierAbime() {
		FactureALire abime = new FactureALire(new FichierFacture("f.pdf", "application/pdf", new byte[] { 1 }),
				Facture.Sens.ACHAT, null);
		assertTrue(lecteur(adresse(), "cle", "gpt-4o", "").lire(abime).isEmpty());
		assertNull(demande.get());
	}

}
