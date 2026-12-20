package com.returnjar.service;

import com.returnjar.model.CreateReturnRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class ReturnServiceTest {
    @Test
    void requiresAnItemNameOrOrderReference() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ReturnService service = new ReturnService(jdbc);
        CreateReturnRequest request = new CreateReturnRequest(
            "Northwind", null, null, null, null, null, null, null);

        ResponseStatusException error = assertThrows(
            ResponseStatusException.class, () -> service.create("shopper@example.test", request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
