package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.PasswordResetTokenRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(org.mockito.junit.jupiter.MockitoExtension.class)
class PasswordResetServiceTest {
    @org.mockito.Mock AccountRepository accounts;
    @org.mockito.Mock PasswordResetTokenRepository tokens;
    @org.mockito.Mock PasswordEncoder passwordEncoder;
    @org.mockito.Mock ObjectProvider<org.springframework.mail.javamail.JavaMailSender> mailSenders;

    @Test
    void unknownEmailDoesNotRevealWhetherAnAccountExists() {
        when(accounts.findIdByEmail("missing@example.com")).thenReturn(Optional.empty());

        service().requestReset(" Missing@Example.com ");

        verify(tokens, never()).create(anyString(), any(), any());
        verify(mailSenders, never()).getIfAvailable();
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
        return new PasswordResetService(accounts, tokens, passwordEncoder, mailSenders,
            "https://returnjar.com/app/", "no-reply@returnjar.com");
    }
}
