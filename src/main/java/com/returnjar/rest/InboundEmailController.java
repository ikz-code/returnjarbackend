package com.returnjar.rest;

import com.returnjar.model.ReturnView;
import com.returnjar.service.InboundEmailService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;


@RestController
@RequestMapping("/api/inbound/email")
public class InboundEmailController {
    private static final Logger log = LoggerFactory.getLogger(InboundEmailController.class);
    private final InboundEmailService inbound;

    public InboundEmailController(InboundEmailService inbound) {
        this.inbound = inbound;
    }

    @PostMapping(path = "/shared", consumes = {MediaType.APPLICATION_OCTET_STREAM_VALUE, "message/rfc822"})
    public ReturnView receiveShared(
        @RequestHeader(value = "X-Returnjar-Sender", required = false) String sender,
        @RequestHeader(value = "X-Returnjar-Timestamp", required = false) String timestamp,
        @RequestHeader(value = "X-Returnjar-Signature", required = false) String signature,
        @RequestHeader(value = "X-Returnjar-Key-Fingerprint", required = false) String workerKeyFingerprint,
        @RequestBody(required = false) byte[] raw,
        HttpServletRequest request
    ) {
        String diagnosticId = MDC.get("inboundDiagnosticId");
        log.info("Inbound email request received: diagnosticId={}, mode=shared, contentType={}, bodyBytes={}, senderHeaderPresent={}, timestampHeaderPresent={}, signatureHeaderPresent={}, workerFingerprintPresent={}",
            diagnosticId, request.getContentType(), raw == null ? 0 : raw.length,
            sender != null && !sender.isBlank(), timestamp != null && !timestamp.isBlank(),
            signature != null && !signature.isBlank(), workerKeyFingerprint != null && !workerKeyFingerprint.isBlank());
        try {
            ReturnView result = inbound.receiveShared(sender, timestamp, signature, raw, workerKeyFingerprint);
            log.info("Inbound email request completed: diagnosticId={}, mode=shared, result=created, returnId={}",
                diagnosticId, result.id());
            return result;
        } catch (ResponseStatusException exception) {
            log.warn("Inbound email request rejected: diagnosticId={}, mode=shared, status={}, reason={}",
                diagnosticId, "HTTP_" + exception.getStatusCode().value(), exception.getReason());
            throw exception;
        } catch (RuntimeException exception) {
            log.error("Inbound email request failed unexpectedly: diagnosticId={}, mode=shared, exceptionType={}",
                diagnosticId, exception.getClass().getSimpleName(), exception);
            throw exception;
        }
    }

    @PostMapping(path = "/{alias}", consumes = {MediaType.APPLICATION_OCTET_STREAM_VALUE, "message/rfc822"})
    public ReturnView receive(
        @PathVariable String alias,
        @RequestHeader(value = "X-Returnjar-Timestamp", required = false) String timestamp,
        @RequestHeader(value = "X-Returnjar-Signature", required = false) String signature,
        @RequestBody(required = false) byte[] raw,
        HttpServletRequest request
    ) {
        String diagnosticId = MDC.get("inboundDiagnosticId");
        log.info("Inbound email request received: diagnosticId={}, mode=alias, contentType={}, bodyBytes={}, timestampHeaderPresent={}, signatureHeaderPresent={}",
            diagnosticId, request.getContentType(), raw == null ? 0 : raw.length,
            timestamp != null && !timestamp.isBlank(), signature != null && !signature.isBlank());
        try {
            ReturnView result = inbound.receive(alias, timestamp, signature, raw);
            log.info("Inbound email request completed: diagnosticId={}, mode=alias, result=created, returnId={}",
                diagnosticId, result.id());
            return result;
        } catch (ResponseStatusException exception) {
            log.warn("Inbound email request rejected: diagnosticId={}, mode=alias, status={}, reason={}",
                diagnosticId, "HTTP_" + exception.getStatusCode().value(), exception.getReason());
            throw exception;
        } catch (RuntimeException exception) {
            log.error("Inbound email request failed unexpectedly: diagnosticId={}, mode=alias, exceptionType={}",
                diagnosticId, exception.getClass().getSimpleName(), exception);
            throw exception;
        }
    }
}
