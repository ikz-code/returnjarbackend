package com.returnjar.service;

import com.returnjar.model.ImportView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.util.Locale;

@Service
public class InboundEmailService {
    private static final Logger log = LoggerFactory.getLogger(InboundEmailService.class);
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

    public ReturnView receive(String alias, String timestamp, String signature, byte[] raw) {
        if (alias == null || !alias.matches("[A-Za-z0-9_-]{8,64}")) {
            log.warn("Inbound email rejected: reason=invalid_alias_format, aliasPresent={}", alias != null);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid inbound email request");
        }
        verifySignature(timestamp, signature, timestamp + "." + alias + ".", raw, "unavailable");
        return imports.importForwarded(alias, raw);
    }

    public ReturnView receiveShared(String sender, String timestamp, String signature, byte[] raw) {
        return receiveShared(sender, timestamp, signature, raw, null);
    }

    public ReturnView receiveShared(
        String sender, String timestamp, String signature, byte[] raw, String workerKeyFingerprint
    ) {
        String normalizedSender = sender == null ? "" : sender.trim().toLowerCase(Locale.ROOT);
        if (normalizedSender.length() > 254
            || !normalizedSender.matches("^[a-z0-9.!#$%&'*+/=?^`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")) {
            log.warn("Inbound email rejected: reason=invalid_forwarding_sender, senderHeaderPresent={}",
                sender != null && !sender.isBlank());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid forwarding sender");
        }
        String normalizedFingerprint = workerKeyFingerprint != null
            && workerKeyFingerprint.matches("[a-fA-F0-9]{12}")
            ? workerKeyFingerprint.toLowerCase(Locale.ROOT)
            : "unavailable";
        verifySignature(timestamp, signature, timestamp + "." + normalizedSender + ".", raw, normalizedFingerprint);
        return imports.importForwardedFromSender(normalizedSender, raw);
    }

    private void verifySignature(
        String timestamp, String signature, String prefix, byte[] raw, String workerKeyFingerprint
    ) {
        if (signingKey.isBlank()) {
            log.error("Inbound email signature rejected: reason=missing_signing_key");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inbound email is not configured");
        }
        if (raw == null || raw.length == 0 || raw.length > 10 * 1024 * 1024) {
            log.warn("Inbound email rejected: reason=invalid_body_size, bodyBytes={}",
                raw == null ? 0 : raw.length);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid inbound email request");
        }
        long seconds;
        try {
            seconds = Long.parseLong(timestamp);
        } catch (NumberFormatException | NullPointerException exception) {
            log.warn("Inbound email signature rejected: reason=invalid_timestamp, timestampHeaderPresent={}, backendKeyFingerprint={}, workerKeyFingerprint={}, bodyBytes={}",
                timestamp != null && !timestamp.isBlank(), keyFingerprint(), workerKeyFingerprint, raw.length);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid request signature");
        }
        long now = Instant.now().getEpochSecond();
        long ageSeconds = now - seconds;
        if (Math.abs(ageSeconds) > MAX_CLOCK_SKEW_SECONDS) {
            log.warn("Inbound email signature rejected: reason=timestamp_out_of_window, backendKeyFingerprint={}, workerKeyFingerprint={}, timestampAgeSeconds={}, bodyBytes={}",
                keyFingerprint(), workerKeyFingerprint, ageSeconds, raw.length);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid request signature");
        }
        String expected = "v1=" + HexFormat.of().formatHex(sign(prefix, raw));
        if (signature == null || !MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.US_ASCII),
            signature.getBytes(StandardCharsets.US_ASCII))) {
            log.warn("Inbound email signature rejected: reason=signature_mismatch, signatureHeaderPresent={}, backendKeyFingerprint={}, workerKeyFingerprint={}, timestampAgeSeconds={}, bodyBytes={}",
                signature != null && !signature.isBlank(), keyFingerprint(), workerKeyFingerprint, ageSeconds, raw.length);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid request signature");
        }
    }

    private String keyFingerprint() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(signingKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 6);
        } catch (NoSuchAlgorithmException exception) {
            return "unavailable";
        }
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
