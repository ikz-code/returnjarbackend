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
    void importsRecognizedForwardedOrderDirectlyIntoReturns() {
        AccountRepository accounts = mock(AccountRepository.class);
        ImportRepository imports = mock(ImportRepository.class);
        ReturnService returns = mock(ReturnService.class);
        java.util.UUID userId = java.util.UUID.randomUUID();
        when(accounts.findByInboxAlias("valid_alias_123")).thenReturn(
            java.util.Optional.of(new AccountRepository.AccountProfile(userId, "shopper@example.com", "valid_alias_123")));
        byte[] raw = """
            From: orders@amazon.com
            Subject: Your order confirmation
            Message-ID: <order-123@example.com>
            Content-Type: text/plain; charset=UTF-8

            Item: Wireless headphones
            Order number: 12345
            Return by: January 15, 2027
            $36.79
            """.getBytes(StandardCharsets.UTF_8);
        ImportService service = new ImportService(
            accounts, imports, new EmailParser(), mock(OcrService.class),
            mock(GmailClient.class), returns);

        service.importForwarded("valid_alias_123", raw);

        org.mockito.ArgumentCaptor<com.returnjar.model.CreateReturnRequest> request =
            org.mockito.ArgumentCaptor.forClass(com.returnjar.model.CreateReturnRequest.class);
        org.mockito.Mockito.verify(returns).create(org.mockito.ArgumentMatchers.eq("shopper@example.com"), request.capture());
        assertEquals("Amazon", request.getValue().retailer());
        assertEquals("Wireless headphones", request.getValue().itemName());
        assertEquals("12345", request.getValue().orderReference());
        assertEquals(java.time.LocalDate.of(2027, 1, 15), request.getValue().returnDeadline());
        assertEquals(new java.math.BigDecimal("36.79"), request.getValue().refundAmount());
        verifyNoInteractions(imports);
    }
    @Test
    void sharedForwardingSenderMustMatchAnExistingReturnJarAccount() {
        AccountRepository accounts = mock(AccountRepository.class);
        ImportRepository imports = mock(ImportRepository.class);
        byte[] raw = """
            From: refunds@retailer.example
            Subject: Refund issued for your order
            Content-Type: text/plain; charset=UTF-8

            Item: Cat water fountain
            Order number: 12345
            Refund issued.
            """.getBytes(StandardCharsets.UTF_8);
        when(accounts.findProfileByEmail("shopper@example.com")).thenReturn(java.util.Optional.empty());
        ImportService service = new ImportService(
            accounts, imports, new EmailParser(), mock(OcrService.class),
            mock(GmailClient.class), mock(ReturnService.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.importForwardedFromSender("shopper@example.com", raw));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        org.mockito.Mockito.verify(accounts).findProfileByEmail("shopper@example.com");
        verifyNoInteractions(imports);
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
