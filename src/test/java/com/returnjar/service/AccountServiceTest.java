package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {
    @Mock
    private AccountRepository accounts;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void registrationNormalizesEmailBeforePersisting() {
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("hashed");

        AccountService service = new AccountService(accounts, passwordEncoder, "");

        var account = service.register("  Shopper@Example.com  ", "StrongPass123!");

        assertEquals("shopper@example.com", account.email());
        verify(accounts).create(any(), eq("shopper@example.com"), eq("hashed"));
    }

    @Test
    void duplicateEmailIsReportedAsConflict() {
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("hashed");
        org.mockito.Mockito.doThrow(new DuplicateKeyException("duplicate"))
            .when(accounts).create(any(), eq("shopper@example.com"), eq("hashed"));

        AccountService service = new AccountService(accounts, passwordEncoder, "");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.register("SHOPPER@example.com", "StrongPass123!"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(accounts, never()).createInbox(any(), any());
    }
}
