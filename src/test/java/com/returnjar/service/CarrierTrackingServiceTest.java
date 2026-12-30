package com.returnjar.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CarrierTrackingServiceTest {
    private final CarrierTrackingService carriers = new CarrierTrackingService(new UpsTrackingProvider());

    @Test
    void recognizesOneHundredValidUpsTrackingNumbersAndBuildsSafeLinks() {
        for (int sample = 0; sample < 100; sample++) {
            String tracking = "1Z" + String.format("%016X", sample);
            var match = carriers.identify(tracking);
            assertEquals("UPS", match.carrierName(), "sample " + sample);
            assertTrue(match.supported(), "sample " + sample);
            assertFalse(match.guessed(), "sample " + sample);
            assertEquals("https://www.ups.com/track?tracknum=" + tracking, match.trackingUrl());
        }
    }

    @Test
    void recognizesCommonUnsupportedCarrierPatternsWithoutCreatingLinks() {
        var usps = carriers.identify("9400111899223856928491");
        assertEquals("USPS", usps.carrierName());
        assertTrue(usps.guessed());
        assertFalse(usps.supported());
        assertNull(usps.trackingUrl());

        var fedex = carriers.identify("123456789012");
        assertEquals("FedEx", fedex.carrierName());
        assertTrue(fedex.guessed());
        assertFalse(fedex.supported());
        assertNull(fedex.trackingUrl());
    }

    @Test
    void treatsAmbiguousOrMalformedNumbersAsUnknown() {
        var match = carriers.identify("not-a-tracking-number");
        assertEquals("Unknown carrier", match.carrierName());
        assertFalse(match.guessed());
        assertFalse(match.supported());
        assertNull(match.trackingUrl());
    }

    @Test
    void handlesBlankAndWhitespaceSeparatedNumbers() {
        assertNull(carriers.identify("  ").carrierName());
        assertEquals("UPS", carriers.identify("1Z 999 AA1 01 2345 6784").carrierName());
    }
}
