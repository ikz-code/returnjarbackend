package com.returnjar.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class GmailClient {
    private static final String API = "https://gmail.googleapis.com/gmail/v1/users/me";
    private static final Pattern MESSAGE_ID = Pattern.compile("[A-Za-z0-9_-]{1,200}");
    private static final int PAGE_SIZE = 500;
    private final RestClient client;

    public GmailClient(RestClient.Builder builder) {
        this.client = builder.baseUrl(API).build();
    }

    public List<GmailMessage> search(String accessToken, int days, String retailer) {
        try {
            List<GmailMessage> messages = new ArrayList<>();
            String pageToken = null;
            do {
                String currentPageToken = pageToken;
                JsonNode result = client.get()
                    .uri(uri -> {
                        var builder = uri.path("/messages")
                            .queryParam("q", "newer_than:" + days + "d {return refund exchange RMA} \"" + retailer.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                            .queryParam("maxResults", PAGE_SIZE);
                        if (currentPageToken != null) {
                            builder.queryParam("pageToken", currentPageToken);
                        }
                        return builder.build();
                    })
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(JsonNode.class);
                if (result == null) {
                    break;
                }
                if (result.path("messages").isArray()) {
                    for (JsonNode message : result.path("messages")) {
                        String id = message.path("id").asText(null);
                        if (id != null && MESSAGE_ID.matcher(id).matches()) {
                            messages.add(getMetadata(accessToken, id));
                        }
                    }
                }
                pageToken = result.path("nextPageToken").asText(null);
            } while (pageToken != null && !pageToken.isBlank());
            return messages;
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Gmail search failed");
        }
    }

    public List<GmailMessage> fetchSelected(String accessToken, List<String> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 50
            || ids.stream().anyMatch(id -> id == null || !MESSAGE_ID.matcher(id).matches())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select between 1 and 50 valid Gmail messages");
        }
        try {
            return ids.stream().distinct().map(id -> getRaw(accessToken, id)).toList();
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Selected Gmail messages could not be fetched");
        }
    }

    private GmailMessage getMetadata(String accessToken, String id) {
        JsonNode message = client.get()
            .uri(uri -> uri.path("/messages/{id}")
                .queryParam("format", "metadata")
                .queryParam("metadataHeaders", "From")
                .queryParam("metadataHeaders", "Subject")
                .queryParam("metadataHeaders", "Date")
                .build(id))
            .headers(headers -> headers.setBearerAuth(accessToken))
            .retrieve()
            .body(JsonNode.class);
        return toMessage(id, message, null);
    }

    private GmailMessage getRaw(String accessToken, String id) {
        JsonNode message = client.get()
            .uri(uri -> uri.path("/messages/{id}")
                .queryParam("format", "raw")
                .build(id))
            .headers(headers -> headers.setBearerAuth(accessToken))
            .retrieve()
            .body(JsonNode.class);
        if (message == null || message.path("raw").isMissingNode()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Gmail returned an empty message");
        }
        try {
            byte[] raw = Base64.getUrlDecoder().decode(message.path("raw").asText());
            return toMessage(id, message, raw);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Gmail returned an invalid message");
        }
    }

    private static GmailMessage toMessage(String id, JsonNode message, byte[] raw) {
        String from = "";
        String subject = "";
        String date = null;
        JsonNode headers = message == null ? null : message.path("payload").path("headers");
        if (headers != null && headers.isArray()) {
            for (JsonNode header : headers) {
                switch (header.path("name").asText("").toLowerCase(Locale.ROOT)) {
                    case "from" -> from = header.path("value").asText("");
                    case "subject" -> subject = header.path("value").asText("");
                    case "date" -> date = header.path("value").asText(null);
                    default -> { }
                }
            }
        }
        Instant receivedAt = message == null ? null : message.path("internalDate").isNumber()
            ? Instant.ofEpochMilli(message.path("internalDate").asLong()) : null;
        return new GmailMessage(id, from, subject,
            message == null ? "" : message.path("snippet").asText(""),
            date, receivedAt, raw);
    }

    public record GmailMessage(
        String id,
        String sender,
        String subject,
        String snippet,
        String dateHeader,
        Instant receivedAt,
        byte[] raw
    ) {}
}
