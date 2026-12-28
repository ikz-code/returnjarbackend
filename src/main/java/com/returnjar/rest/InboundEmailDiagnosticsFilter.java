package com.returnjar.rest;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
public class InboundEmailDiagnosticsFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(InboundEmailDiagnosticsFilter.class);
    private static final String INBOUND_PATH = "/api/inbound/email";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path == null || !path.startsWith(INBOUND_PATH);
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String diagnosticId = UUID.randomUUID().toString();
        long startedAt = System.nanoTime();
        String route = request.getRequestURI().endsWith("/shared") ? "shared" : "private-alias";
        MDC.put("inboundDiagnosticId", diagnosticId);
        try {
            log.info(
                "Inbound email HTTP request started: diagnosticId={}, method={}, route={}, contentType={}, contentLength={}, timestampHeaderPresent={}, signatureHeaderPresent={}, senderHeaderPresent={}, keyFingerprintHeaderPresent={}",
                diagnosticId,
                request.getMethod(),
                route,
                request.getContentType(),
                request.getContentLengthLong(),
                request.getHeader("X-Returnjar-Timestamp") != null,
                request.getHeader("X-Returnjar-Signature") != null,
                request.getHeader("X-Returnjar-Sender") != null,
                request.getHeader("X-Returnjar-Key-Fingerprint") != null
            );
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException exception) {
            log.error(
                "Inbound email HTTP request threw before completion: diagnosticId={}, exceptionType={}",
                diagnosticId,
                exception.getClass().getSimpleName(),
                exception
            );
            throw exception;
        } finally {
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;
            int status = response.getStatus();
            if (status >= 500) {
                log.error("Inbound email HTTP request completed: diagnosticId={}, status={}, elapsedMillis={}",
                    diagnosticId, status, elapsedMillis);
            } else if (status >= 400) {
                log.warn("Inbound email HTTP request completed: diagnosticId={}, status={}, elapsedMillis={}",
                    diagnosticId, status, elapsedMillis);
            } else {
                log.info("Inbound email HTTP request completed: diagnosticId={}, status={}, elapsedMillis={}",
                    diagnosticId, status, elapsedMillis);
            }
            MDC.remove("inboundDiagnosticId");
        }
    }
}
