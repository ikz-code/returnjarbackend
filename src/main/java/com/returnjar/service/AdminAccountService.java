package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.AccountRepository.AccountSummary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AdminAccountService {
    private final AccountRepository accounts;
    private final Set<String> adminEmails;

    public AdminAccountService(
        AccountRepository accounts,
        @Value("${returnjar.admin.emails:}") String configuredAdminEmails
    ) {
        this.accounts = accounts;
        this.adminEmails = Arrays.stream(configuredAdminEmails.split(","))
            .map(String::trim)
            .filter(email -> !email.isEmpty())
            .map(email -> email.toLowerCase(Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());
    }

    public java.util.List<AccountSummary> listAccounts(String requesterEmail) {
        String normalizedEmail = requesterEmail == null
            ? ""
            : requesterEmail.trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isEmpty() || !adminEmails.contains(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access required");
        }
        return accounts.findAllSummaries();
    }
}
