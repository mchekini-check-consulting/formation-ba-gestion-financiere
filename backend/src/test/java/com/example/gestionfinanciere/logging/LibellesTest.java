package com.example.gestionfinanciere.logging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Logs explicites : phrases en français écrites dans le message des lignes de log. */
class LibellesTest {

	private static final Pattern CLE_ACTION = Pattern.compile("(GET|POST|PUT|PATCH|DELETE) /[A-Za-z0-9{}/-]*");

	@Test
	void actionDuCatalogueOuAdresseBrute() {
		assertEquals("Importer une facture", Libelles.action("post", "/dossiers/{dossierId}/factures"));
		assertEquals("GET /inconnue", Libelles.action("GET", "/inconnue"));
	}

	// Résultat selon le code HTTP : réussie, refusée (4xx), en erreur (5xx).
	@Test
	void requete() {
		assertEquals("Action « Exporter le FEC » : réussie (200, 35 ms)",
				Libelles.requete("POST", "/dossiers/{dossierId}/ecritures/export-fec", 200, 35));
		assertEquals("Action « Se connecter » : refusée (401, 12 ms)",
				Libelles.requete("POST", "/auth/connexion", 401, 12));
		assertEquals("Action « GET unmatched » : en erreur (500, 3 ms)", Libelles.requete("GET", "unmatched", 500, 3));
	}

	@Test
	void evenement() {
		assertEquals("Import d'une facture : facture importée", Libelles.evenement("facture.import", "facture_importee"));
		assertEquals("Création d'un dossier", Libelles.evenement("dossier.creation", null));
		assertEquals("Création d'un dossier", Libelles.evenement("dossier.creation", " "));
		assertEquals("nouvel evenement : déjà rempli", Libelles.evenement("nouvel_evenement", "DEJA__REMPLI"));
	}

	@Test
	void regle() {
		assertEquals("Règle FactureService.importer : terminée en 12 ms",
				Libelles.regle("FactureService.importer", true, "12"));
		assertEquals("Règle FactureService.importer : en échec en 3 ms",
				Libelles.regle("FactureService.importer", false, "3"));
	}

	// Catalogue bien formé : clés « VERBE /route » et phrases non vides.
	@Test
	void catalogue() {
		Libelles.ACTIONS.forEach((cle, phrase) -> {
			assertTrue(CLE_ACTION.matcher(cle).matches(), cle);
			assertTrue(!phrase.isBlank(), cle);
		});
		Libelles.EVENEMENTS.values().forEach(phrase -> assertTrue(!phrase.isBlank()));
	}

	// Toute action d'un écran a sa phrase : routes techniques (« Hello World », exemple items) exceptées.
	@Test
	void chaqueRouteASaPhrase() throws ClassNotFoundException {
		Set<String> techniques = Set.of("GET /", "GET /items", "POST /items");
		ClassPathScanningCandidateComponentProvider scan = new ClassPathScanningCandidateComponentProvider(false);
		scan.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
		List<String> sansPhrase = new ArrayList<>();
		int routes = 0;
		for (BeanDefinition controleur : scan.findCandidateComponents("com.example.gestionfinanciere")) {
			Class<?> classe = Class.forName(controleur.getBeanClassName());
			RequestMapping base = AnnotatedElementUtils.findMergedAnnotation(classe, RequestMapping.class);
			String prefixe = base == null || base.path().length == 0 ? "" : base.path()[0];
			for (Method methode : classe.getDeclaredMethods()) {
				RequestMapping route = AnnotatedElementUtils.findMergedAnnotation(methode, RequestMapping.class);
				if (route != null) {
					String chemin = prefixe + (route.path().length == 0 ? "" : route.path()[0]);
					String cle = route.method()[0].name() + " " + (chemin.isEmpty() ? "/" : chemin);
					routes++;
					if (!techniques.contains(cle) && !Libelles.ACTIONS.containsKey(cle)) {
						sansPhrase.add(cle);
					}
				}
			}
		}
		assertTrue(routes > 50, "routes trouvées : " + routes);
		assertEquals(List.of(), sansPhrase);
	}

}
