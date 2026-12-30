package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.ReturnRepository;
import com.returnjar.model.CreateReturnRequest;
import com.returnjar.model.DashboardView;
import com.returnjar.model.ReturnEventView;
import com.returnjar.model.ReturnStatus;
import com.returnjar.model.ReturnView;
import com.returnjar.model.UpdateReturnRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.time.LocalDate;

@Service
public class ReturnService {
    private final AccountRepository accounts;
    private final ReturnRepository returns;

    public ReturnService(AccountRepository accounts, ReturnRepository returns) {
        this.accounts = accounts;
        this.returns = returns;
    }

    @Transactional
    public ReturnView create(String email, CreateReturnRequest request) {
        String itemName = blankToNull(request.itemName());
        String orderReference = blankToNull(request.orderReference());
        if (itemName == null && orderReference == null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "An item name or order reference is required");
        }
        validatePurchasedAt(request.purchasedAt());
        validateRefundAmount(request.refundAmount());

        UUID userId = accountId(email);
        String retailer = request.retailer().trim();
        UUID orderId = returns.findOrderId(userId, retailer, orderReference)
            .orElseGet(() -> {
                UUID newOrderId = UUID.randomUUID();
                returns.createOrder(newOrderId, userId, retailer, orderReference, request.purchasedAt());
                return newOrderId;
            });
        returns.updateOrderTracking(userId, orderId, request.trackingNumber());
        String currency = request.currency() == null || request.currency().isBlank()
            ? "USD" : request.currency().toUpperCase(Locale.ROOT);
        String reason = blankToNull(request.reason());
        ReturnView existing = itemName == null
            ? returns.findOnlyItemForOrder(userId, orderId).orElse(null)
            : returns.findExistingItem(userId, orderId, itemName).orElse(null);
        if (existing != null) {
            returns.updateImportedItem(userId, existing.id(), itemName, reason,
                request.returnDeadline(), request.refundAmount(), currency);
            returns.updateOrderPurchaseDate(userId, orderId, request.purchasedAt());
            returns.addEvent(userId, existing.id(), "UPDATED_FROM_ORDER_IMPORT",
                "Order details refreshed from a reviewed upload.");
            return get(email, existing.id());
        }

        if (itemName == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Item name is required when the order has no single unambiguous tracked item");
        }

        UUID returnId = UUID.randomUUID();
        returns.createReturn(returnId, userId, orderId, itemName,
            reason, request.returnDeadline(), request.refundAmount(), currency);
        returns.addEvent(userId, returnId, "CREATED",
            request.returnDeadline() == null ? "Return created; check the order for its deadline." : "Return created.");
        return get(email, returnId);
    }

    @Transactional
    public ReturnView applyImportedStatus(String email, UUID returnId, ReturnStatus importedStatus) {
        UUID userId = accountId(email);
        ReturnView current = get(email, returnId);
        if (statusRank(importedStatus) > statusRank(current.status())) {
            if (returns.updateImportedStatus(userId, returnId, importedStatus) == 1) {
                returns.addEvent(userId, returnId, "STATUS_UPDATED_FROM_EMAIL",
                    "Return progress updated from a later retailer email.");
            }
        }
        return get(email, returnId);
    }

    private static int statusRank(ReturnStatus status) {
        return switch (status) {
            case TO_RETURN -> 0;
            case REFUND_PENDING -> 1;
            case COMPLETED -> 2;
        };
    }

    public List<ReturnView> list(String email, ReturnStatus status, String retailer) {
        return returns.findAll(normalizeEmail(email), status, retailer);
    }

    public ReturnView get(String email, UUID id) {
        return returns.findByOwner(normalizeEmail(email), id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Return not found"));
    }

    public List<ReturnEventView> events(String email, UUID returnId) {
        get(email, returnId);
        return returns.findEvents(normalizeEmail(email), returnId);
    }

    @Transactional
    public ReturnView update(String email, UUID returnId, UpdateReturnRequest request) {
        UUID userId = accountId(email);
        ReturnView current = get(email, returnId);
        validateRefundAmount(request.refundAmount());
        String retailer = request.retailer().trim();
        String itemName = blankToNull(request.itemName());
        String currency = request.currency() == null || request.currency().isBlank()
            ? "USD" : request.currency().toUpperCase(Locale.ROOT);
        if (current.version() != request.expectedVersion()
            || returns.updateDetails(userId, returnId, request.expectedVersion(),
                retailer, blankToNull(request.orderReference()), request.purchasedAt(),
                itemName, blankToNull(request.reason()), request.returnDeadline(),
                request.refundAmount(), currency) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Return was changed; reload and try again");
        }
        returns.findOrderIdForReturn(userId, returnId)
            .ifPresent(orderId -> returns.updateOrderTracking(userId, orderId, request.trackingNumber()));
        returns.addEvent(userId, returnId, "DETAILS_UPDATED", "Return details edited.");
        return get(email, returnId);
    }

    @Transactional
    public ReturnView updateStatus(
        String email, UUID returnId, ReturnStatus status, long expectedVersion, String note
    ) {
        UUID userId = accountId(email);
        ReturnView current = get(email, returnId);
        if (current.version() != expectedVersion
            || returns.updateStatus(userId, returnId, status, expectedVersion) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Return was changed; reload and try again");
        }
        returns.addEvent(userId, returnId, "STATUS_CHANGED", blankToNull(note));
        return get(email, returnId);
    }

    public DashboardView dashboard(String email) {
        List<ReturnView> items = list(email, null, null);
        long toReturn = items.stream().filter(item -> item.status() == ReturnStatus.TO_RETURN).count();
        long refundPending = items.stream().filter(item -> item.status() == ReturnStatus.REFUND_PENDING).count();
        long completed = items.stream().filter(item -> item.status() == ReturnStatus.COMPLETED).count();
        return new DashboardView(toReturn, refundPending, completed, items);
    }

    private UUID accountId(String email) {
        return accounts.findIdByEmail(normalizeEmail(email))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
    }

    private static void validatePurchasedAt(LocalDate purchasedAt) {
        if (purchasedAt != null && purchasedAt.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Order date cannot be in the future");
        }
    }

    private static void validateRefundAmount(BigDecimal amount) {
        if (amount != null
            && (amount.signum() < 0 || amount.scale() > 2
                || amount.precision() - amount.scale() > 10)) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Refund amount must fit a 10-digit amount with 2 decimals");
        }
    }

    private static String normalizeEmail(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
