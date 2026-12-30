package com.returnjar.model;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateReturnRequest(
    @NotBlank @Size(max = 160) String retailer,
    @Size(max = 240) String itemName,
    @Size(max = 160) String orderReference,
    @PastOrPresent(message = "Order date cannot be in the future") LocalDate purchasedAt,
    LocalDate returnDeadline,
    @Size(max = 500) String reason,
    @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal refundAmount,
    @Pattern(regexp = "[A-Za-z]{3}") String currency,
    @Size(max = 80) String trackingNumber
) {
    public CreateReturnRequest(String retailer, String itemName, String orderReference,
        LocalDate purchasedAt, LocalDate returnDeadline, String reason,
        BigDecimal refundAmount, String currency) {
        this(retailer, itemName, orderReference, purchasedAt, returnDeadline, reason,
            refundAmount, currency, null);
    }
}
