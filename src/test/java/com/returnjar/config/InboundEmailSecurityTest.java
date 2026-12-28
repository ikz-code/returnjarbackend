package com.returnjar.config;

import com.returnjar.model.ReturnView;
import com.returnjar.model.ReturnStatus;
import java.math.BigDecimal;
import com.returnjar.rest.InboundEmailController;
import com.returnjar.service.InboundEmailService;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = InboundEmailController.class)
@Import(SecurityConfig.class)
class InboundEmailSecurityTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InboundEmailService inbound;

    @Test
    void sharedInboundPostDoesNotRequireBrowserSessionOrCsrfToken() throws Exception {
        String sender = "shopper@example.test";
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String signature = "v1=synthetic-test-signature";
        String workerFingerprint = "0123456789ab";
        byte[] raw = "Synthetic order email for security routing test"
            .getBytes(StandardCharsets.UTF_8);
        ReturnView expected = new ReturnView(
            UUID.randomUUID(), "Amazon", "Shoes", "12345", null, ReturnStatus.TO_RETURN,
            null, null, true, new BigDecimal("36.79"), "USD", false, 0, Instant.now(), Instant.now());

        when(inbound.receiveShared(
            eq(sender), eq(timestamp), eq(signature), any(byte[].class), eq(workerFingerprint)
        )).thenReturn(expected);

        mockMvc.perform(post("/api/inbound/email/shared")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("X-Returnjar-Sender", sender)
                .header("X-Returnjar-Timestamp", timestamp)
                .header("X-Returnjar-Signature", signature)
                .header("X-Returnjar-Key-Fingerprint", workerFingerprint)
                .content(raw))
            .andExpect(status().isOk());

        verify(inbound).receiveShared(
            eq(sender), eq(timestamp), eq(signature), any(byte[].class), eq(workerFingerprint));
    }

    @Test
    void internalErrorDispatchPreservesOriginalBadRequestStatus() throws Exception {
        mockMvc.perform(get("/error")
                .with(request -> {
                    request.setDispatcherType(DispatcherType.ERROR);
                    return request;
                })
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, HttpStatus.BAD_REQUEST.value())
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/inbound/email/shared")
                .requestAttr(RequestDispatcher.ERROR_MESSAGE, "Missing required inbound header"))
            .andExpect(status().isBadRequest());
    }
}
