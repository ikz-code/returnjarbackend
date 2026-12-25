package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.PasswordResetTokenRepository;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(org.mockito.junit.jupiter.MockitoExtension.class)
class PasswordResetServiceTest {
    @org.mockito.Mock AccountRepository accounts;
    @org.mockito.Mock PasswordResetTokenRepository tokens;
    @org.mockito.Mock PasswordEncoder passwordEncoder;
    @org.mockito.Mock ObjectProvider<JavaMailSender> mailSenders;

    @Test
    void unknownEmailDoesNotRevealWhetherAnAccountExists() {
        when(accounts.findIdByEmail("missing@example.com")).thenReturn(Optional.empty());

        service().requestReset(" Missing@Example.com ");

        verify(tokens, never()).create(anyString(), any(), any());
        verify(mailSenders, never()).getIfAvailable();
    }

    @Test
    void requestResetSendsAOneTimeLinkToTheNormalizedAccountEmail() throws Exception {
        UUID userId = UUID.randomUUID();
        JavaMailSender sender = mock(JavaMailSender.class);
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        when(accounts.findIdByEmail("person@example.com")).thenReturn(Optional.of(userId));
        when(mailSenders.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(message);

        service().requestReset(" Person@Example.com ");

        verify(tokens).invalidateActiveForUser(userId);
        verify(tokens).create(argThat(hash -> hash != null && hash.matches("[0-9a-f]{64}")),
            eq(userId), any(Instant.class));
        verify(sender).send(message);
        assertEquals("Reset your ReturnJar password", message.getSubject());
        assertEquals("person@example.com", message.getAllRecipients()[0].toString());
        assertTrue(((String) message.getContent()).contains("https://returnjar.com/app/?resetToken="));
    }

    @Test
    void smtpFailureReturnsServiceUnavailableInsteadOfPretendingEmailWasSent() {
        UUID userId = UUID.randomUUID();
        JavaMailSender sender = mock(JavaMailSender.class);
        when(accounts.findIdByEmail("person@example.com")).thenReturn(Optional.of(userId));
        when(mailSenders.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("SMTP authentication failed"))
            .when(sender).send(any(MimeMessage.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service().requestReset("person@example.com"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }

    @Test
    void missingMailSenderReturnsServiceUnavailable() {
        UUID userId = UUID.randomUUID();
        when(accounts.findIdByEmail("person@example.com")).thenReturn(Optional.of(userId));
        when(mailSenders.getIfAvailable()).thenReturn(null);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service().requestReset("person@example.com"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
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
