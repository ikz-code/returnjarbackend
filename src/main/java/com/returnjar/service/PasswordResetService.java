package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.PasswordResetTokenRepository;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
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
    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(30);
    private final AccountRepository accounts;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<JavaMailSender> mailSenders;
    private final String resetPageUrl;
    private final String fromAddress;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(
        AccountRepository accounts,
        PasswordResetTokenRepository tokens,
        PasswordEncoder passwordEncoder,
        ObjectProvider<JavaMailSender> mailSenders,
        @Value("${returnjar.auth.password-reset-url:https://returnjar.com/app/}") String resetPageUrl,
        @Value("${returnjar.auth.mail-from:no-reply@returnjar.com}") String fromAddress
    ) {
        this.accounts = accounts;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.mailSenders = mailSenders;
        this.resetPageUrl = resetPageUrl;
        this.fromAddress = fromAddress;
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
        sendResetEmail(normalizedEmail, rawToken);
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

    private void sendResetEmail(String email, String rawToken) {
        JavaMailSender sender = mailSenders.getIfAvailable();
        if (sender == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Password reset email is not configured.");
        }

        String separator = resetPageUrl.contains("?") ? "&" : "?";
        String link = resetPageUrl + separator + "resetToken=" +
            java.net.URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress);
            helper.setTo(email);
            helper.setSubject("Reset your ReturnJar password");
            helper.setText("""
                We received a request to reset your ReturnJar password.

                Use this secure link within 30 minutes:
                %s

                If you did not request this, you can ignore this email.
                """.formatted(link));
            sender.send(message);
        } catch (MessagingException | MailException exception) {
            // Never log the address or reset token. The provider exception is useful for
            // diagnosing SMTP authentication, TLS, DNS, and connectivity failures.
            log.error("Password reset email delivery failed", exception);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "We could not send the password reset email. Please try again later.");
        }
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
