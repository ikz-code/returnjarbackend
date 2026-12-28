package com.returnjar.rest;

import com.returnjar.model.ReturnView;
import com.returnjar.service.InboundEmailService;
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
        return inbound.receiveShared(sender, timestamp, signature, raw, workerKeyFingerprint);
    }

    @PostMapping(path = "/{alias}", consumes = {MediaType.APPLICATION_OCTET_STREAM_VALUE, "message/rfc822"})
    public ReturnView receive(
        @PathVariable String alias,
        @RequestHeader("X-Returnjar-Timestamp") String timestamp,
        @RequestHeader("X-Returnjar-Signature") String signature,
        @RequestBody byte[] raw
    ) {
        return inbound.receive(alias, timestamp, signature, raw);
    }
}
