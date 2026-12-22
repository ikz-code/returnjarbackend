package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.model.AccountView;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class AccountService {
    private final AccountRepository accounts;

    public AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public AccountView getAccount(String email) {
        return accounts.findProfileByEmail(email.toLowerCase(Locale.ROOT))
            .map(account -> new AccountView(account.email(), account.inboxAddress()))
            .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.NOT_FOUND, "Account not found"));
    }
}
