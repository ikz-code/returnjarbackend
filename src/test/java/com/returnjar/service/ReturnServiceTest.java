package com.returnjar.service;

import com.returnjar.model.CreateReturnRequest;
import com.returnjar.model.ReturnStatus;
import com.returnjar.model.ReturnView;
import com.returnjar.model.UpdateReturnRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import com.returnjar.data.AccountRepository;
import com.returnjar.data.ReturnRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

class ReturnServiceTest {
    @Test
    void requiresAnItemNameOrOrderReference() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        CreateReturnRequest request = new CreateReturnRequest(
            "Northwind", null, null, null, null, null, null, null);

        ResponseStatusException error = assertThrows(
            ResponseStatusException.class, () -> service.create("shopper@example.test", request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(accounts, returns);
    }
    @Test
    void updatesTheExistingItemForTheSamePlatformAndOrderReference() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        ReturnView existing = new ReturnView(
            returnId, "Amazon", "Wireless headphones", "ORDER-12345",
            LocalDate.of(2026, 12, 1), ReturnStatus.TO_RETURN, null,
            LocalDate.of(2027, 1, 5), false, new BigDecimal("79.99"),
            "USD", false, 1L, Instant.now(), Instant.now());
        CreateReturnRequest request = new CreateReturnRequest(
            "Amazon", "Wireless headphones", "ORDER-12345",
            LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 8),
            "Wrong size", new BigDecimal("89.99"), "USD");

        when(accounts.findIdByEmail("shopper@example.test")).thenReturn(Optional.of(userId));
        when(returns.findOrderId(userId, "Amazon", "ORDER-12345")).thenReturn(Optional.of(orderId));
        when(returns.findExistingItem(userId, orderId, "Wireless headphones")).thenReturn(Optional.of(existing));
        when(returns.findByOwner("shopper@example.test", returnId)).thenReturn(Optional.of(existing));

        ReturnView result = service.create("shopper@example.test", request);

        assertEquals(returnId, result.id());
        verify(returns).updateImportedItem(userId, returnId, "Wireless headphones",
            "Wrong size", LocalDate.of(2027, 1, 8), new BigDecimal("89.99"), "USD");
        verify(returns).updateOrderPurchaseDate(userId, orderId, LocalDate.of(2026, 12, 1));
        verify(returns).addEvent(userId, returnId, "UPDATED_FROM_ORDER_IMPORT",
            "Order details refreshed from a reviewed upload.");
        verify(returns, never()).createReturn(
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void createsAnotherItemWhenTheSameOrderContainsADifferentProduct() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID newReturnId = UUID.randomUUID();
        CreateReturnRequest request = new CreateReturnRequest(
            "Amazon", "Phone case", "ORDER-12345",
            LocalDate.of(2026, 12, 1), null, null, null, "USD");
        ReturnView created = new ReturnView(
            newReturnId, "Amazon", "Phone case", "ORDER-12345",
            LocalDate.of(2026, 12, 1), ReturnStatus.TO_RETURN, null,
            null, true, null, "USD", false, 1L, Instant.now(), Instant.now());

        when(accounts.findIdByEmail("shopper@example.test")).thenReturn(Optional.of(userId));
        when(returns.findOrderId(userId, "Amazon", "ORDER-12345")).thenReturn(Optional.of(orderId));
        when(returns.findExistingItem(userId, orderId, "Phone case")).thenReturn(Optional.empty());
        when(returns.findByOwner(org.mockito.ArgumentMatchers.eq("shopper@example.test"), org.mockito.ArgumentMatchers.any(UUID.class))).thenReturn(Optional.of(created));

        ReturnView result = service.create("shopper@example.test", request);

        assertEquals(newReturnId, result.id());
        verify(returns).createReturn(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(userId),
            org.mockito.ArgumentMatchers.eq(orderId), org.mockito.ArgumentMatchers.eq("Phone case"),
            org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(),
            org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.eq("USD"));
    }


    @Test
    void updatesReturnDetailsOnlyForTheOwningAccountAndExpectedVersion() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        UUID userId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        ReturnView current = new ReturnView(
            returnId, "Amazon", "Headphones", "ORDER-1", LocalDate.of(2026, 12, 1),
            ReturnStatus.TO_RETURN, null, LocalDate.of(2027, 1, 10), false,
            new BigDecimal("89.99"), "USD", false, 4L, Instant.now(), Instant.now());
        UpdateReturnRequest request = new UpdateReturnRequest(
            "Local Bike Shop", "Road helmet", "BIKE-22",
            LocalDate.of(2026, 12, 20), LocalDate.of(2027, 1, 15),
            "Wrong size", new BigDecimal("129.00"), "USD", 4L);

        when(accounts.findIdByEmail("shopper@example.test")).thenReturn(Optional.of(userId));
        when(returns.findByOwner("shopper@example.test", returnId))
            .thenReturn(Optional.of(current));
        when(returns.updateDetails(userId, returnId, 4L, "Local Bike Shop", "BIKE-22",
            LocalDate.of(2026, 12, 20), "Road helmet", "Wrong size",
            LocalDate.of(2027, 1, 15), new BigDecimal("129.00"), "USD")).thenReturn(1);

        ReturnView result = service.update("shopper@example.test", returnId, request);

        assertEquals(returnId, result.id());
        verify(returns).addEvent(userId, returnId, "DETAILS_UPDATED", "Return details edited.");
    }

    @Test
    void rejectsEditingWhenTheReturnVersionIsStale() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        UUID userId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        ReturnView current = new ReturnView(
            returnId, "Amazon", "Headphones", "ORDER-1", null,
            ReturnStatus.TO_RETURN, null, null, true, null, "USD", false,
            5L, Instant.now(), Instant.now());
        UpdateReturnRequest request = new UpdateReturnRequest(
            "Amazon", "Headphones", "ORDER-1", null, null, null,
            null, "USD", 4L);

        when(accounts.findIdByEmail("shopper@example.test")).thenReturn(Optional.of(userId));
        when(returns.findByOwner("shopper@example.test", returnId)).thenReturn(Optional.of(current));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.update("shopper@example.test", returnId, request));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(returns, never()).updateDetails(
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
    }


    @Test
    void rejectsAnOrderDateInTheFutureBeforeWritingAnything() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        CreateReturnRequest request = new CreateReturnRequest(
            "Amazon", "Headphones", "ORDER-FUTURE",
            LocalDate.now().plusDays(1), null, null, null, "USD");

        ResponseStatusException error = assertThrows(
            ResponseStatusException.class,
            () -> service.create("shopper@example.test", request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("Order date cannot be in the future", error.getReason());
        verifyNoInteractions(accounts, returns);
    }

    @Test
    void acceptsAnOrderDateOfToday() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        LocalDate today = LocalDate.now();
        CreateReturnRequest request = new CreateReturnRequest(
            "Amazon", "Headphones", "ORDER-TODAY",
            today, null, null, null, "USD");
        ReturnView created = new ReturnView(
            returnId, "Amazon", "Headphones", "ORDER-TODAY",
            today, ReturnStatus.TO_RETURN, null, null, true,
            null, "USD", false, 1L, Instant.now(), Instant.now());

        when(accounts.findIdByEmail("shopper@example.test")).thenReturn(Optional.of(userId));
        when(returns.findOrderId(userId, "Amazon", "ORDER-TODAY")).thenReturn(Optional.empty());
        when(returns.findExistingItem(org.mockito.ArgumentMatchers.eq(userId),
            org.mockito.ArgumentMatchers.any(UUID.class), org.mockito.ArgumentMatchers.eq("Headphones")))
            .thenReturn(Optional.empty());
        when(returns.findByOwner(
            org.mockito.ArgumentMatchers.eq("shopper@example.test"),
            org.mockito.ArgumentMatchers.any(UUID.class))).thenReturn(Optional.of(created));

        ReturnView result = service.create("shopper@example.test", request);

        assertEquals(returnId, result.id());
        verify(returns).createOrder(org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq("Amazon"),
            org.mockito.ArgumentMatchers.eq("ORDER-TODAY"), org.mockito.ArgumentMatchers.eq(today));
        verify(returns).createReturn(org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.any(UUID.class),
            org.mockito.ArgumentMatchers.eq("Headphones"), org.mockito.ArgumentMatchers.isNull(),
            org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(),
            org.mockito.ArgumentMatchers.eq("USD"));
    }

    @Test
    void advancesExistingReturnWhenLaterEmailConfirmsRefund() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        UUID userId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        ReturnView current = new ReturnView(
            returnId, "Amazon", "Winter jacket", "ORDER-12345", LocalDate.of(2026, 12, 1),
            ReturnStatus.REFUND_PENDING, null, LocalDate.of(2027, 1, 10), false,
            new BigDecimal("129.00"), "USD", true, 2L, Instant.now(), Instant.now());
        ReturnView completed = new ReturnView(
            returnId, "Amazon", "Winter jacket", "ORDER-12345", LocalDate.of(2026, 12, 1),
            ReturnStatus.COMPLETED, null, LocalDate.of(2027, 1, 10), false,
            new BigDecimal("129.00"), "USD", true, 3L, Instant.now(), Instant.now());
        when(accounts.findIdByEmail("shopper@example.test")).thenReturn(Optional.of(userId));
        when(returns.findByOwner("shopper@example.test", returnId)).thenReturn(Optional.of(current), Optional.of(completed));
        when(returns.updateImportedStatus(userId, returnId, ReturnStatus.COMPLETED)).thenReturn(1);

        ReturnView result = service.applyImportedStatus("shopper@example.test", returnId, ReturnStatus.COMPLETED);

        assertEquals(ReturnStatus.COMPLETED, result.status());
        verify(returns).updateImportedStatus(userId, returnId, ReturnStatus.COMPLETED);
        verify(returns).addEvent(userId, returnId, "STATUS_UPDATED_FROM_EMAIL",
            "Return progress updated from a later retailer email.");
    }

    @Test
    void doesNotMoveReturnStatusBackwardsFromLaterOlderEmail() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        UUID userId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        ReturnView completed = new ReturnView(
            returnId, "Amazon", "Winter jacket", "ORDER-12345", LocalDate.of(2026, 12, 1),
            ReturnStatus.COMPLETED, null, LocalDate.of(2027, 1, 10), false,
            new BigDecimal("129.00"), "USD", true, 3L, Instant.now(), Instant.now());
        when(accounts.findIdByEmail("shopper@example.test")).thenReturn(Optional.of(userId));
        when(returns.findByOwner("shopper@example.test", returnId)).thenReturn(Optional.of(completed));

        ReturnView result = service.applyImportedStatus("shopper@example.test", returnId, ReturnStatus.TO_RETURN);

        assertEquals(ReturnStatus.COMPLETED, result.status());
        verify(returns, never()).updateImportedStatus(
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

}
