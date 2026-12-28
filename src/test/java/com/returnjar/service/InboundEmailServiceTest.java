package com.returnjar.service;

import com.returnjar.model.ReturnView;
import com.returnjar.model.ReturnStatus;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InboundEmailServiceTest {
    private static final String SECRET = "a-test-signing-key-that-is-not-a-production-secret";

    @Test
    void acceptsFreshlySignedMessageAndCreatesReturn() throws Exception {
        ImportService imports = mock(ImportService.class);
        ReturnView expected = new ReturnView(UUID.randomUUID(), "Amazon", "Shoes", "12345", null, ReturnStatus.TO_RETURN, null, null, true, new BigDecimal("36.79"), "USD", false, 0, Instant.now(), Instant.now());
        when(imports.importForwarded("test-alias_123", "message".getBytes(StandardCharsets.UTF_8))).thenReturn(expected);
        InboundEmailService service = new InboundEmailService(SECRET, imports);
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        byte[] body = "message".getBytes(StandardCharsets.UTF_8);

        ReturnView actual = service.receive("test-alias_123", timestamp, signature(timestamp, body), body);

        assertEquals(expected, actual);
        verify(imports).importForwarded("test-alias_123", body);
    }

    @Test
    void sharedAddressSignatureIsBoundToTheForwardingCustomer() throws Exception {
        ImportService imports = mock(ImportService.class);
        ReturnView expected = new ReturnView(UUID.randomUUID(), "Amazon", "Shoes", "12345", null, ReturnStatus.TO_RETURN, null, null, true, new BigDecimal("36.79"), "USD", false, 0, Instant.now(), Instant.now());
        byte[] body = "message".getBytes(StandardCharsets.UTF_8);
        String sender = "shopper@example.com";
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        when(imports.importForwardedFromSender(sender, body)).thenReturn(expected);
        InboundEmailService service = new InboundEmailService(SECRET, imports);

        assertEquals(expected, service.receiveShared(sender, timestamp, signature(timestamp, sender, body), body));
        verify(imports).importForwardedFromSender(sender, body);
        assertThrows(ResponseStatusException.class,
            () -> service.receiveShared("other@example.com", timestamp, signature(timestamp, sender, body), body));
    }

    @Test
    void rejectsTamperedBodyBeforeImport() {
        ImportService imports = mock(ImportService.class);
        InboundEmailService service = new InboundEmailService(SECRET, imports);
        String timestamp = Long.toString(Instant.now().getEpochSecond());

        assertThrows(ResponseStatusException.class,
            () -> service.receive("test-alias_123", timestamp, "v1=00", "message".getBytes(StandardCharsets.UTF_8)));
        verifyNoInteractions(imports);
    }

    @Test
    void signatureIsBoundToTheInboxAlias() {
        ImportService imports = mock(ImportService.class);
        InboundEmailService service = new InboundEmailService(SECRET, imports);
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        byte[] body = "message".getBytes(StandardCharsets.UTF_8);

        assertThrows(ResponseStatusException.class,
            () -> service.receive("different-alias_123", timestamp, signature(timestamp, body), body));
        verifyNoInteractions(imports);
    }

    private static String signature(String timestamp, byte[] body) throws Exception {
        return signature(timestamp, "test-alias_123", body);
    }

    private static String signature(String timestamp, String identity, byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update((timestamp + "." + identity + ".").getBytes(StandardCharsets.US_ASCII));
        return "v1=" + HexFormat.of().formatHex(mac.doFinal(body));
    }
}
