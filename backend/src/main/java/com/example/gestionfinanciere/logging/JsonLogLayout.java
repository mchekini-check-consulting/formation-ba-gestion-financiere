package com.example.gestionfinanciere.logging;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.LayoutBase;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

public class JsonLogLayout extends LayoutBase<ILoggingEvent> {

	// Seules les lignes écrites par l'application portent la couche (layer) : celles des bibliothèques
	// (requêtes SQL de Hibernate, transactions de Spring...), écrites pendant une action, l'héritent
	// sinon du contexte et encombrent le dashboard « Logs métier ». Sans layer, Alloy les écarte du
	// dashboard (elles restent visibles avec kubectl logs).
	static final String PAQUET_APPLICATION = "com.example.gestionfinanciere.";

	private final ObjectMapper mapper = new ObjectMapper();

	@Override
	public String doLayout(ILoggingEvent event) {
		Map<String, Object> fields = new LinkedHashMap<>();
		fields.put("time", Instant.ofEpochMilli(event.getTimeStamp()).toString());
		fields.put("level", event.getLevel().toString().toLowerCase(Locale.ROOT));
		fields.put("msg", event.getFormattedMessage());
		fields.put("logger", event.getLoggerName());
		fields.putAll(event.getMDCPropertyMap());
		if (event.getLoggerName() == null || !event.getLoggerName().startsWith(PAQUET_APPLICATION)) {
			fields.remove("layer");
		}
		// Champs métier ajoutés à la ligne par addKeyValue, ex. le numéro du dossier
		if (event.getKeyValuePairs() != null) {
			event.getKeyValuePairs().forEach(paire -> fields.put(paire.key, paire.value));
		}

		IThrowableProxy throwable = event.getThrowableProxy();
		if (throwable != null) {
			fields.put("err", throwable.getClassName() + ": " + throwable.getMessage());
		}

		try {
			return mapper.writeValueAsString(fields) + System.lineSeparator();
		} catch (JacksonException e) {
			return "{\"level\":\"error\",\"msg\":\"log serialization failed\"}" + System.lineSeparator();
		}
	}

}
