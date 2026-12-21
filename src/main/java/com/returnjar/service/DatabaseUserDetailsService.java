package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final AccountRepository accounts;

    public DatabaseUserDetailsService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return accounts.findCredentialsByEmail(email.toLowerCase(Locale.ROOT))
            .map(account -> User.withUsername(account.email())
                .password(account.passwordHash())
                .roles("USER")
                .build())
            .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }
}
