package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.model.AccountView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

@Service
public class AccountService {
    private final AccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final String emailDomain;

    public AccountService(
        AccountRepository accounts,
        PasswordEncoder passwordEncoder,
        @Value("${returnjar.email.domain:}") String emailDomain
    ) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.emailDomain = emailDomain == null ? "" : emailDomain.replaceFirst("^@", "").trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public AccountView register(String email, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must not exceed 72 UTF-8 bytes");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        UUID userId = UUID.randomUUID();
        try {
            accounts.create(userId, normalizedEmail, passwordEncoder.encode(password));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        }

        return new AccountView(normalizedEmail, sharedInboxAddress());
    }

    @Transactional
    public AccountView getAccount(String email) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        AccountRepository.AccountProfile account = accounts.findProfileByEmail(normalizedEmail)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        return new AccountView(account.email(), sharedInboxAddress());
    }

    private String sharedInboxAddress() {
        return emailDomain.isBlank() ? null : "forwardorders@" + emailDomain;
    }
}
