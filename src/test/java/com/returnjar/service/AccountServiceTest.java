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
    void registrationCreatesOneLowercaseForwardingAddressForTheAccount() {
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("hashed");

        AccountService service = new AccountService(accounts, passwordEncoder, "returnjar.com");

        var account = service.register("shopper@example.com", "StrongPass123!");

        assertEquals("shopper@example.com", account.email());
        org.junit.jupiter.api.Assertions.assertTrue(
            account.inboxAddress().matches("[0-9a-f]{36}@returnjar\\.com"));
        verify(accounts).createInbox(any(), eq(account.inboxAddress()));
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

    @Test
    void returnsTheExistingForwardingAddressWithoutGeneratingAnotherOne() {
        var userId = java.util.UUID.randomUUID();
        var stableAddress = "0123456789abcdef0123456789abcdef0123@returnjar.com";
        var existing = new AccountRepository.AccountProfile(userId, "shopper@example.com", stableAddress);
        when(accounts.findProfileByEmail("shopper@example.com"))
            .thenReturn(java.util.Optional.of(existing));

        AccountService service = new AccountService(accounts, passwordEncoder, "returnjar.com");

        var first = service.getAccount("SHOPPER@example.com");
        var second = service.getAccount("shopper@example.com");

        assertEquals(stableAddress, first.inboxAddress());
        assertEquals(stableAddress, second.inboxAddress());
        verify(accounts, never()).createInbox(any(), any());
        verify(accounts, never()).createInboxIfMissing(any(), any());
    }

    @Test
    void provisionsForwardingAddressForExistingAccountWhenDomainIsConfigured() {
        var userId = java.util.UUID.randomUUID();
        var existing = new AccountRepository.AccountProfile(userId, "shopper@example.com", null);
        var provisioned = new AccountRepository.AccountProfile(
            userId, "shopper@example.com", "random_alias_1234567890@returnjar.com");
        when(accounts.findProfileByEmail("shopper@example.com"))
            .thenReturn(java.util.Optional.of(existing), java.util.Optional.of(provisioned));

        AccountService service = new AccountService(accounts, passwordEncoder, "returnjar.com");

        var account = service.getAccount("SHOPPER@example.com");

        assertEquals("random_alias_1234567890@returnjar.com", account.inboxAddress());
        verify(accounts).createInboxIfMissing(eq(userId), any());
    }
}
