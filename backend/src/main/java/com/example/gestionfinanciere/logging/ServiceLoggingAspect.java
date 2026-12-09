package com.example.gestionfinanciere.logging;

import java.time.Duration;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class ServiceLoggingAspect {

	private static final Logger log = LoggerFactory.getLogger(ServiceLoggingAspect.class);

	@Around("@within(Loggable) && execution(public * *(..))")
	public Object logServiceCall(ProceedingJoinPoint joinPoint) throws Throwable {
		String method = joinPoint.getSignature().toShortString();
		// « FactureService.importer(..) » -> « FactureService.importer ».
		String regle = method.replace("(..)", "").replace("()", "");
		MdcContext ctx = MdcContext.open().with("layer", "service").with("method", method);
		try {
			long start = System.nanoTime();
			try {
				Object result = joinPoint.proceed();
				logCompletion(regle, start, null);
				return result;
			} catch (Throwable ex) {
				logCompletion(regle, start, ex);
				throw ex;
			}
		} finally {
			ctx.close();
		}
	}

	// Journal d'activité : la réussite d'une règle est un détail (debug, visible en dev seulement), l'action
	// et son événement métier disent déjà ce qui s'est passé ; un échec reste visible (warn).
	private void logCompletion(String regle, long startNanos, Throwable error) {
		String durationMs = String.valueOf(Duration.ofNanos(System.nanoTime() - startNanos).toMillis());
		MdcContext ctx = MdcContext.open().with("durationMs", durationMs);
		try {
			if (error == null) {
				log.debug(Libelles.regle(regle, true, durationMs));
			} else {
				ctx.with("error", error.getClass().getSimpleName());
				log.warn(Libelles.regle(regle, false, durationMs));
			}
		} finally {
			ctx.close();
		}
	}

}
