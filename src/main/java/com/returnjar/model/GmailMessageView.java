package com.returnjar.model;

import java.time.Instant;

public record GmailMessageView(
    String id,
    String sender,
    String subject,
    String snippet,
    String dateHeader,
    Instant receivedAt
) {}
