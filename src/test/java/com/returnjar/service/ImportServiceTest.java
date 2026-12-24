package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.ImportRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ImportServiceTest {
    @Test
    void rejectsSelectedGmailMessageWithoutReturnContext() {
        AccountRepository accounts = mock(AccountRepository.class);
        ImportRepository imports = mock(ImportRepository.class);
        GmailClient gmail = mock(GmailClient.class);
        byte[] raw = """
            From: updates@northwind.example
            Subject: Your account settings changed
            Content-Type: text/plain; charset=UTF-8

            Your profile preferences were updated.
            """.getBytes(StandardCharsets.UTF_8);
        when(gmail.fetchSelected("access-token", List.of("message-1"))).thenReturn(List.of(
            new GmailClient.GmailMessage("message-1", "updates@northwind.example",
                "Your account settings changed", "", null, null, raw)));
        ImportService service = new ImportService(
            accounts, imports, new EmailParser(), mock(OcrService.class), gmail, mock(ReturnService.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.importSelectedGmail("shopper@example.test", "access-token", List.of("message-1")));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatusCode());
        verifyNoInteractions(accounts, imports);
    }
    @Test
    void rejectsForwardedEmailWithoutReturnContextBeforeLookingUpAlias() {
        AccountRepository accounts = mock(AccountRepository.class);
        ImportRepository imports = mock(ImportRepository.class);
        byte[] raw = """
            From: orders@amazon.com
            Subject: Weekly store newsletter
            Content-Type: text/plain; charset=UTF-8

            Item: Running shoes
            """.getBytes(StandardCharsets.UTF_8);
        ImportService service = new ImportService(
            accounts, imports, new EmailParser(), mock(OcrService.class),
            mock(GmailClient.class), mock(ReturnService.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.importForwarded("valid_alias_123", raw));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatusCode());
        verifyNoInteractions(accounts, imports);
    }


    @Test
    void acceptsOrderConfirmationWithoutExplicitReturnWordForForwardedImport() {
        AccountRepository accounts = mock(AccountRepository.class);
        ImportRepository imports = mock(ImportRepository.class);
        byte[] raw = """
            From: orders@amazon.com
            Subject: Your order confirmation
            Content-Type: text/plain; charset=UTF-8

            Item: Running shoes
            Order number: 12345
            """.getBytes(StandardCharsets.UTF_8);
        when(accounts.findByInboxAlias("valid_alias_123")).thenReturn(java.util.Optional.empty());
        ImportService service = new ImportService(
            accounts, imports, new EmailParser(), mock(OcrService.class),
            mock(GmailClient.class), mock(ReturnService.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.importForwarded("valid_alias_123", raw));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        org.mockito.Mockito.verify(accounts).findByInboxAlias("valid_alias_123");
        verifyNoInteractions(imports);
    }
}
