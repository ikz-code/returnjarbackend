package com.returnjar.service;

import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class CarrierTrackingService {
    public CarrierMatch identify(String trackingNumber) {
        if (trackingNumber == null || trackingNumber.isBlank()) {
            return new CarrierMatch(null, null, null, false, false);
        }
        String normalized = trackingNumber.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (normalized.matches("1Z[0-9A-Z]{16}")) {
            return new CarrierMatch(normalized, "UPS",
                "https://www.ups.com/track?tracknum=" + normalized, true, false);
        }
        if (normalized.matches("9[2345][0-9]{18,20}")) {
            return new CarrierMatch(normalized, "USPS",
                null, false, true);
        }
        if (normalized.matches("(?:[0-9]{12}|[0-9]{15}|[0-9]{20}|[0-9]{22})")) {
            return new CarrierMatch(normalized, "FedEx",
                null, false, true);
        }
        return new CarrierMatch(normalized, "Unknown carrier", null, false, false);
    }

    public record CarrierMatch(
        String trackingNumber,
        String carrierName,
        String trackingUrl,
        boolean supported,
        boolean guessed
    ) {}
}
