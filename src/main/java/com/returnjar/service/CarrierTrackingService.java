package com.returnjar.service;

import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class CarrierTrackingService {
    private final UpsTrackingProvider upsTrackingProvider;

    public CarrierTrackingService(UpsTrackingProvider upsTrackingProvider) {
        this.upsTrackingProvider = upsTrackingProvider;
    }

    public CarrierMatch identify(String trackingNumber) {
        String normalized = normalize(trackingNumber);
        if (normalized == null) {
            return CarrierMatch.unknown(null);
        }

        return upsTrackingProvider.identify(normalized)
            .map(ups -> new CarrierMatch(
                ups.trackingNumber(), ups.carrierName(), ups.trackingUrl(), true, false))
            .orElseGet(() -> identifyUnsupportedCarrier(normalized));
    }

    private static CarrierMatch identifyUnsupportedCarrier(String trackingNumber) {
        if (trackingNumber.matches("9[2345][0-9]{18,20}")) {
            return new CarrierMatch(trackingNumber, "USPS", null, false, true);
        }
        if (trackingNumber.matches("(?:[0-9]{12}|[0-9]{15}|[0-9]{20}|[0-9]{22})")) {
            return new CarrierMatch(trackingNumber, "FedEx", null, false, true);
        }
        return CarrierMatch.unknown(trackingNumber);
    }

    private static String normalize(String trackingNumber) {
        if (trackingNumber == null || trackingNumber.isBlank()) {
            return null;
        }
        return trackingNumber.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    public record CarrierMatch(
        String trackingNumber,
        String carrierName,
        String trackingUrl,
        boolean supported,
        boolean guessed
    ) {
        private static CarrierMatch unknown(String trackingNumber) {
            return new CarrierMatch(trackingNumber, trackingNumber == null ? null : "Unknown carrier",
                null, false, false);
        }
    }
}
