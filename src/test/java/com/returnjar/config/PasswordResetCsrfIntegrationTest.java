package com.returnjar.config;

import com.returnjar.service.AccountService;
import com.returnjar.service.PasswordResetService;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(com.returnjar.rest.AuthController.class)
@Import(SecurityConfig.class)
class PasswordResetCsrfIntegrationTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper objectMapper;

    @MockBean
    AccountService accounts;

    @MockBean
    PasswordResetService passwordResets;

    @Test
    void spaCanFetchCsrfCookieAndSubmitPasswordResetRequest() throws Exception {
        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
            .andReturn();

        String token = objectMapper.readTree(csrfResult.getResponse().getContentAsString())
            .get("token").asText();
        var cookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");

        org.junit.jupiter.api.Assertions.assertNotNull(cookie, "CSRF cookie must be issued");
        org.junit.jupiter.api.Assertions.assertFalse(token.isBlank(), "CSRF token must be returned");

        mvc.perform(post("/api/auth/password-reset")
                .cookie(cookie)
                .header("X-XSRF-TOKEN", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\\"email\\":\\"person@example.com\\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value(
                "If an account exists for that email, a password reset link will be sent."));

        verify(passwordResets).requestReset("person@example.com");
    }

    @Test
    void passwordResetStillRejectsRequestsWithoutCsrfToken() throws Exception {
        mvc.perform(post("/api/auth/password-reset")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\\"email\\":\\"person@example.com\\"}"))
            .andExpect(status().isForbidden());
    }
}
