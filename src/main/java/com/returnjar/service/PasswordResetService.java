package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.PasswordResetTokenRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

@Service
public class PasswordResetService {
    private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(30);
    private final AccountRepository accounts;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetEmailSender emailSender;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(
        AccountRepository accounts,
        PasswordResetTokenRepository tokens,
        PasswordEncoder passwordEncoder,
        PasswordResetEmailSender emailSender
    ) {
        this.accounts = accounts;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
    }

    @Transactional
    public void requestReset(String email) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        var accountId = accounts.findIdByEmail(normalizedEmail);
        if (accountId.isEmpty()) {
            return;
        }

        String rawToken = newToken();
        tokens.invalidateActiveForUser(accountId.get());
        tokens.create(hash(rawToken), accountId.get(), Instant.now().plus(TOKEN_LIFETIME));
        emailSender.sendPasswordReset(normalizedEmail, rawToken);
    }

    @Transactional
    public void confirmReset(String rawToken, String newPassword) {
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Password must not exceed 72 UTF-8 bytes");
        }
        UUID userId = tokens.consumeIfValid(hash(rawToken))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "This password reset link is invalid or has expired."));
        accounts.updatePasswordHash(userId, passwordEncoder.encode(newPassword));
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
