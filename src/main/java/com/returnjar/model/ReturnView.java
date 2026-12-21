package com.returnjar.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReturnView(
    UUID id,
    String retailer,
    String itemName,
    String orderReference,
    LocalDate purchasedAt,
    ReturnStatus status,
    String reason,
    LocalDate returnDeadline,
    boolean checkDeadline,
    BigDecimal refundAmount,
    String currency,
    boolean highValue,
    long version,
    Instant createdAt,
    Instant updatedAt
) {}
