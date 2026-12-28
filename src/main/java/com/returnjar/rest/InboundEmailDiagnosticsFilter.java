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
    private static final String PATH_PREFIX = "/api/inbound/email";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String diagnosticId = UUID.randomUUID().toString();
        MDC.put("inboundDiagnosticId", diagnosticId);
        log.info("Inbound email HTTP request started: diagnosticId={}, method={}, contentType={}, contentLength={}, senderHeaderPresent={}, timestampHeaderPresent={}, signatureHeaderPresent={}, workerFingerprintPresent={}",
            diagnosticId, request.getMethod(), request.getContentType(), request.getContentLengthLong(),
            present(request.getHeader("X-Returnjar-Sender")),
            present(request.getHeader("X-Returnjar-Timestamp")),
            present(request.getHeader("X-Returnjar-Signature")),
            present(request.getHeader("X-Returnjar-Key-Fingerprint")));
        try {
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException exception) {
            log.error("Inbound email HTTP request threw: diagnosticId={}, exceptionType={}",
                diagnosticId, exception.getClass().getSimpleName(), exception);
            throw exception;
        } finally {
            log.info("Inbound email HTTP request finished: diagnosticId={}, httpStatus={}",
                diagnosticId, response.getStatus());
            MDC.remove("inboundDiagnosticId");
        }
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
