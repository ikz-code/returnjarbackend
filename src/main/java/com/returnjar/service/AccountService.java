package com.returnjar.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

@Service
public class AccountService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final String emailDomain;
    private final SecureRandom random = new SecureRandom();

    public AccountService(
        JdbcTemplate jdbc,
        PasswordEncoder passwordEncoder,
        @Value("${returnjar.email.domain:}") String emailDomain
    ) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.emailDomain = emailDomain == null ? "" : emailDomain.replaceFirst("^@", "").trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public Account register(String email, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must not exceed 72 UTF-8 bytes");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        UUID userId = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO app_users (id, email, password_hash) VALUES (?, ?, ?)",
                userId, normalizedEmail, passwordEncoder.encode(password));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        }

        String inboxAddress = null;
        if (!emailDomain.isBlank()) {
            byte[] aliasBytes = new byte[18];
            random.nextBytes(aliasBytes);
            String alias = Base64.getUrlEncoder().withoutPadding().encodeToString(aliasBytes);
            inboxAddress = alias + "@" + emailDomain;
            jdbc.update("INSERT INTO email_inboxes (id, user_id, alias_address) VALUES (?, ?, ?)",
                UUID.randomUUID(), userId, inboxAddress);
        }
        return new Account(normalizedEmail, inboxAddress);
    }

    public Account getAccount(String email) {
        return jdbc.query("""
                SELECT u.email, i.alias_address
                FROM app_users u
                LEFT JOIN email_inboxes i ON i.user_id = u.id
                WHERE u.email = ?
                """,
            (rs, rowNum) -> new Account(rs.getString("email"), rs.getString("alias_address")),
            email.toLowerCase(Locale.ROOT)).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
    }

    public record Account(String email, String inboxAddress) {}
}
