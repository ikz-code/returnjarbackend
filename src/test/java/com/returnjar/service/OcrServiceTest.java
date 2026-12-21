package com.returnjar.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertThrows;

class OcrServiceTest {
    @Test
    void rejectsUnsupportedDataBeforeLaunchingOcr() {
        OcrService service = new OcrService("missing-tesseract-command", 1);

        assertThrows(ResponseStatusException.class, () -> service.readText(new byte[]{1, 2, 3}));
    }

    @Test
    void rejectsEmptyScreenshots() {
        OcrService service = new OcrService("missing-tesseract-command", 1);

        assertThrows(ResponseStatusException.class, () -> service.readText(new byte[0]));
    }
}
