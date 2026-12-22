package com.returnjar.rest;

import com.returnjar.model.AccountView;
import com.returnjar.service.AccountService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AccountService accounts;

    public AuthController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/me")
    public AccountView me(Authentication authentication) {
        return accounts.getAccount(authentication.getName());
    }
}
