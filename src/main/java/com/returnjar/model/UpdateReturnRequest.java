package com.returnjar.model;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateReturnRequest(
    @NotBlank @Size(max = 160) String retailer,
    @NotBlank @Size(max = 240) String itemName,
    @Size(max = 160) String orderReference,
    LocalDate purchasedAt,
    LocalDate returnDeadline,
    @Size(max = 500) String reason,
    @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal refundAmount,
    @Pattern(regexp = "[A-Za-z]{3}") String currency,
    @NotNull Long expectedVersion,
    @Size(max = 80) String trackingNumber
) {
    public UpdateReturnRequest(String retailer, String itemName, String orderReference,
        LocalDate purchasedAt, LocalDate returnDeadline, String reason,
        BigDecimal refundAmount, String currency, Long expectedVersion) {
        this(retailer, itemName, orderReference, purchasedAt, returnDeadline, reason,
            refundAmount, currency, expectedVersion, null);
    }
}
