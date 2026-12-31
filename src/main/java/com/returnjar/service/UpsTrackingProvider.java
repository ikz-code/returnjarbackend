package com.returnjar.service;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;

@Component
public class UpsTrackingProvider {
    private static final String TRACKING_NUMBER_PATTERN = "1Z[0-9A-Z]{16}";
    private static final String TRACKING_URL =
        "https://www.ups.com/track?tracknum=";

    public Optional<TrackingDetails> identify(String trackingNumber) {
        String normalized = normalize(trackingNumber);
        if (normalized == null || !normalized.matches(TRACKING_NUMBER_PATTERN)) {
            return Optional.empty();
        }

        return Optional.of(new TrackingDetails(
            normalized,
            "UPS",
            TRACKING_URL + normalized
        ));
    }

    private static String normalize(String trackingNumber) {
        if (trackingNumber == null || trackingNumber.isBlank()) {
            return null;
        }
        return trackingNumber.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    public record TrackingDetails(String trackingNumber, String carrierName, String trackingUrl) {}
}
