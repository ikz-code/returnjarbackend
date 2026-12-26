package com.returnjar.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class BrevoPasswordResetEmailSender implements PasswordResetEmailSender {
    private static final Logger log = LoggerFactory.getLogger(BrevoPasswordResetEmailSender.class);
    private static final URI SEND_EMAIL_URI = URI.create("https://api.brevo.com/v3/smtp/email");
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final String fromAddress;\n    private final String resetPageUrl;

    public BrevoPasswordResetEmailSender(
        ObjectMapper objectMapper,
        @Value("${RETURNS_BREVO_API_KEY:}") String apiKey,
        @Value("${returnjar.auth.mail-from:no-reply@returnjar.com}") String fromAddress
    ) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey;
        this.fromAddress = fromAddress;\n        this.resetPageUrl = resetPageUrl;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public void sendPasswordReset(String recipientEmail, String rawToken) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Password reset email is not configured.");
        }

        String separator = System.getProperty("returnjar.password-reset-url-separator", "?");
        String resetPageUrl = System.getProperty("returnjar.password-reset-url",
            "https://returnjar.com/app/");
        if (resetPageUrl.contains("?")) separator = "&";
        String link = resetPageUrl + separator + "resetToken=" +
            java.net.URLEncoder.encode(rawToken, StandardCharsets.UTF_8);

        Map<String, Object> payload = Map.of(
            "sender", Map.of("name", "ReturnJar", "email", fromAddress),
            "to", List.of(Map.of("email", recipientEmail)),
            "subject", "Reset your ReturnJar password",
            "textContent", "We received a request to reset your ReturnJar password.\n\n"
                + "Use this secure link within 30 minutes:\n" + link + "\n\n"
                + "If you did not request this, you can ignore this email."
        );

        try {
            String body = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(SEND_EMAIL_URI)
                .timeout(Duration.ofSeconds(20))
                .header("api-key", apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Brevo password reset API rejected delivery with HTTP {}", response.statusCode());
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "We could not send the password reset email. Please try again later.");
            }
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not encode password reset email", exception);
        } catch (IOException exception) {
            log.error("Brevo password reset API request failed", exception);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "We could not send the password reset email. Please try again later.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.error("Brevo password reset API request was interrupted");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "We could not send the password reset email. Please try again later.");
        }
    }
}
