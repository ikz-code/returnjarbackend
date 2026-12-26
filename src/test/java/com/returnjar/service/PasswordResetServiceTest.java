package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.PasswordResetTokenRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(org.mockito.junit.jupiter.MockitoExtension.class)
class PasswordResetServiceTest {
    @org.mockito.Mock AccountRepository accounts;
    @org.mockito.Mock PasswordResetTokenRepository tokens;
    @org.mockito.Mock PasswordEncoder passwordEncoder;
    @org.mockito.Mock PasswordResetEmailSender emailSender;

    @Test
    void unknownEmailDoesNotRevealWhetherAnAccountExists() {
        when(accounts.findIdByEmail("missing@example.com")).thenReturn(Optional.empty());
        service().requestReset(" Missing@Example.com ");
        verify(tokens, never()).create(anyString(), any(), any());
        verifyNoInteractions(emailSender);
    }

    @Test
    void requestResetSendsOneTimeTokenThroughEmailSender() {
        UUID userId = UUID.randomUUID();
        when(accounts.findIdByEmail("person@example.com")).thenReturn(Optional.of(userId));
        service().requestReset(" Person@Example.com ");
        verify(tokens).invalidateActiveForUser(userId);
        verify(tokens).create(argThat(hash -> hash != null && hash.matches("[0-9a-f]{64}")),
            eq(userId), any(Instant.class));
        verify(emailSender).sendPasswordReset(eq("person@example.com"), argThat(token ->
            token != null && token.matches("[A-Za-z0-9_-]{43}")));
    }

    @Test
    void emailDeliveryFailurePropagatesAndDoesNotPretendSuccess() {
        UUID userId = UUID.randomUUID();
        when(accounts.findIdByEmail("person@example.com")).thenReturn(Optional.of(userId));
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE))
            .when(emailSender).sendPasswordReset(eq("person@example.com"), anyString());
        assertThrows(ResponseStatusException.class, () -> service().requestReset("person@example.com"));
    }

    @Test
    void resetConsumesTokenAndReplacesPasswordHash() {
        UUID userId = UUID.randomUUID();
        when(tokens.consumeIfValid(anyString())).thenReturn(Optional.of(userId));
        when(passwordEncoder.encode("a-new-strong-password")).thenReturn("new-hash");
        service().confirmReset("opaque-token", "a-new-strong-password");
        verify(accounts).updatePasswordHash(userId, "new-hash");
        verify(tokens).consumeIfValid(argThat(hash -> hash != null && hash.matches("[0-9a-f]{64}")));
    }

    @Test
    void invalidOrExpiredTokenIsRejected() {
        when(tokens.consumeIfValid(anyString())).thenReturn(Optional.empty());
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service().confirmReset("expired-token", "a-new-strong-password"));
        assertEquals(400, error.getStatusCode().value());
        verify(accounts, never()).updatePasswordHash(any(), anyString());
    }

    @Test
    void passwordLongerThanBcryptByteLimitIsRejected() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service().confirmReset("opaque-token", "é".repeat(37)));
        assertEquals(400, error.getStatusCode().value());
        verify(tokens, never()).consumeIfValid(anyString());
    }

    private PasswordResetService service() {
        return new PasswordResetService(accounts, tokens, passwordEncoder, emailSender);
    }
}
