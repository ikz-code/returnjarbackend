package com.returnjar.service;

import com.returnjar.model.CreateReturnRequest;
import com.returnjar.model.ReturnStatus;
import com.returnjar.model.ReturnView;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import com.returnjar.data.AccountRepository;
import com.returnjar.data.ReturnRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

class ReturnServiceTest {
    @Test
    void requiresAnItemNameOrOrderReference() {
        AccountRepository accounts = mock(AccountRepository.class);
        ReturnRepository returns = mock(ReturnRepository.class);
        ReturnService service = new ReturnService(accounts, returns);
        CreateReturnRequest request = new CreateReturnRequest(
            "Northwind", null, null, null, null, null, null, null);

        ResponseStatusException error = assertThrows(
            ResponseStatusException.class, () -> service.create("shopper@example.test", request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(accounts, returns);
    }
}
