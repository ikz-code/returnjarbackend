package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminAccountServiceTest {
    private final AccountRepository accounts = mock(AccountRepository.class);

    @Test
    void configuredAdministratorCanListAccountMetadata() {
        UUID accountId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-12-20T10:15:30Z");
        var expected = List.of(new AccountRepository.AccountSummary(
            accountId, "shopper@example.com", createdAt));
        when(accounts.findAllSummaries()).thenReturn(expected);

        var service = new AdminAccountService(accounts, "admin@returnjar.com, other@returnjar.com");

        assertEquals(expected, service.listAccounts(" ADMIN@returnjar.com "));
        verify(accounts).findAllSummaries();
    }

    @Test
    void nonAdministratorCannotReadAccounts() {
        var service = new AdminAccountService(accounts, "admin@returnjar.com");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.listAccounts("shopper@example.com"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(accounts, never()).findAllSummaries();
    }

    @Test
    void emptyAdminAllowlistDeniesEveryAccount() {
        var service = new AdminAccountService(accounts, "");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.listAccounts("admin@returnjar.com"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(accounts, never()).findAllSummaries();
    }
}
