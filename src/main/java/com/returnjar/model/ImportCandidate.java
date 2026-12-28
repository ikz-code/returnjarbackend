package com.returnjar.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ImportCandidate(
    String retailer,
    String itemName,
    String orderReference,
    LocalDate returnDeadline,
    BigDecimal refundAmount,
    String currency,
    double confidence,
    ReturnStatus detectedStatus
) {}
