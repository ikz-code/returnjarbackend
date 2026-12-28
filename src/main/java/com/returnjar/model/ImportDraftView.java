package com.returnjar.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ImportDraftView(
    UUID id,
    String retailer,
    String itemName,
    String orderReference,
    LocalDate returnDeadline,
    BigDecimal refundAmount,
    String currency,
    double confidence,
    String reviewState,
    long version,
    UUID returnId,
    ReturnStatus detectedStatus
) {}
