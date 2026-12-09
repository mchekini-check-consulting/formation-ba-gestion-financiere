package com.example.gestionfinanciere.logging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class RequestLoggingInterceptorTest {

	private final RequestLoggingInterceptor interceptor = new RequestLoggingInterceptor();
	private final Logger logger = (Logger) LoggerFactory.getLogger(RequestLoggingInterceptor.class);
	private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

	@AfterEach
	void detach() {
		logger.detachAppender(appender);
	}

	@Test
	void journaliseLaRouteDeclareeEtLeStatutSansExposerLesValeurs() {
		appender.start();
		logger.addAppender(appender);

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/items/42");
		request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/items/{id}");
		MockHttpServletResponse response = new MockHttpServletResponse();
		response.setStatus(200);

		assertTrue(interceptor.preHandle(request, response, new Object()));
		interceptor.afterCompletion(request, response, new Object(), null);

		ILoggingEvent event = appender.list.get(0);
		assertEquals("controller", event.getMDCPropertyMap().get("layer"));
		assertEquals("/items/{id}", event.getMDCPropertyMap().get("route"));
		assertEquals("200", event.getMDCPropertyMap().get("status"));
	}

	@Test
	void journaliseUneRouteNonMatcheeCommeUnmatched() {
		appender.start();
		logger.addAppender(appender);

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/inconnu");
		MockHttpServletResponse response = new MockHttpServletResponse();
		response.setStatus(404);

		interceptor.afterCompletion(request, response, new Object(), null);

		ILoggingEvent event = appender.list.get(0);
		assertEquals("unmatched", event.getMDCPropertyMap().get("route"));
	}

	@Test
	void niveauSelonLeStatut() {
		appender.start();
		logger.addAppender(appender);

		for (int status : new int[] { 201, 403, 503 }) {
			MockHttpServletResponse response = new MockHttpServletResponse();
			response.setStatus(status);
			interceptor.afterCompletion(new MockHttpServletRequest("GET", "/dossiers/1"), response, new Object(), null);
		}

		assertEquals(Level.INFO, appender.list.get(0).getLevel());
		assertEquals(Level.WARN, appender.list.get(1).getLevel()); // refus d'accès
		assertEquals(Level.ERROR, appender.list.get(2).getLevel()); // panne
	}

	// Vérification de la plateforme (« / ») : détail en debug si elle répond, visible si elle échoue.
	@Test
	void surveillanceEnDebug() {
		appender.start();
		logger.addAppender(appender);
		logger.setLevel(Level.DEBUG);
		try {
			for (int status : new int[] { 200, 503 }) {
				MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
				request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/");
				MockHttpServletResponse response = new MockHttpServletResponse();
				response.setStatus(status);
				interceptor.afterCompletion(request, response, new Object(), null);
			}
		} finally {
			logger.setLevel(null);
		}

		assertEquals(Level.DEBUG, appender.list.get(0).getLevel());
		assertTrue(appender.list.get(0).getFormattedMessage().startsWith("Action « Vérifier que le service répond »"));
		assertEquals(Level.ERROR, appender.list.get(1).getLevel());
	}

}
