package com.returnjar.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpsTrackingProviderTest {
    private final UpsTrackingProvider provider = new UpsTrackingProvider();

    @Test
    void returnsUpsTrackingDetailsForValidTrackingNumber() {
        var details = provider.identify("1z 999 aa1 01 2345 6784").orElseThrow();

        assertEquals("1Z999AA10123456784", details.trackingNumber());
        assertEquals("UPS", details.carrierName());
        assertEquals("https://www.ups.com/track?tracknum=1Z999AA10123456784", details.trackingUrl());
    }

    @Test
    void doesNotClaimOtherOrMalformedNumbersAsUps() {
        assertTrue(provider.identify("9400111899223856928491").isEmpty());
        assertTrue(provider.identify("not-a-tracking-number").isEmpty());
        assertTrue(provider.identify("  ").isEmpty());
    }
}
