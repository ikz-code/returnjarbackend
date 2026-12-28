package com.returnjar.rest;

import com.returnjar.model.ReturnView;
import com.returnjar.service.InboundEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
        @RequestHeader("X-Returnjar-Sender") String sender,
        @RequestHeader("X-Returnjar-Timestamp") String timestamp,
        @RequestHeader("X-Returnjar-Signature") String signature,
        @RequestHeader(value = "X-Returnjar-Key-Fingerprint", required = false) String workerKeyFingerprint,
        @RequestBody byte[] raw
    ) {
        log.info("Inbound email controller entered: route=shared, bodyBytes={}", raw == null ? 0 : raw.length);
        ReturnView result = inbound.receiveShared(sender, timestamp, signature, raw, workerKeyFingerprint);
        log.info("Inbound email controller succeeded: route=shared");
        return result;
    }

    @PostMapping(path = "/{alias}", consumes = {MediaType.APPLICATION_OCTET_STREAM_VALUE, "message/rfc822"})
    public ReturnView receive(
        @PathVariable String alias,
        @RequestHeader("X-Returnjar-Timestamp") String timestamp,
        @RequestHeader("X-Returnjar-Signature") String signature,
        @RequestBody byte[] raw
    ) {
        log.info("Inbound email controller entered: route=private-alias, bodyBytes={}, aliasPresent={}",
            raw == null ? 0 : raw.length, alias != null && !alias.isBlank());
        ReturnView result = inbound.receive(alias, timestamp, signature, raw);
        log.info("Inbound email controller succeeded: route=private-alias");
        return result;
    }
}
