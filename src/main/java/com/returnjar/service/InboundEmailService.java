package com.returnjar.service;

import com.returnjar.model.ImportView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class InboundEmailService {
    private static final long MAX_CLOCK_SKEW_SECONDS = 300;
    private final String signingKey;
    private final ImportService imports;

    public InboundEmailService(
        @Value("${returnjar.email.signing-key:}") String signingKey,
        ImportService imports
    ) {
        this.signingKey = signingKey == null ? "" : signingKey;
        this.imports = imports;
    }

    public ImportView receive(String alias, String timestamp, String signature, byte[] raw) {
        if (signingKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inbound email is not configured");
        }
        if (raw.length == 0 || raw.length > 10 * 1024 * 1024 || alias == null
            || !alias.matches("[A-Za-z0-9_-]{8,64}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid inbound email request");
        }
        long seconds;
        try {
            seconds = Long.parseLong(timestamp);
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid request signature");
        }
        long now = Instant.now().getEpochSecond();
        if (seconds < now - MAX_CLOCK_SKEW_SECONDS || seconds > now + MAX_CLOCK_SKEW_SECONDS) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid request signature");
        }
        String expected = "v1=" + HexFormat.of().formatHex(sign(timestamp + "." + alias + ".", raw));
        if (signature == null || !MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.US_ASCII),
            signature.getBytes(StandardCharsets.US_ASCII))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid request signature");
        }
        return imports.importForwarded(alias, raw);
    }

    private byte[] sign(String prefix, byte[] raw) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(prefix.getBytes(StandardCharsets.US_ASCII));
            return mac.doFinal(raw);
        } catch (java.security.InvalidKeyException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("HMAC signature validation is unavailable", exception);
        }
    }
}
