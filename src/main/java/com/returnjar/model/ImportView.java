package com.returnjar.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ImportView(
    UUID id,
    String source,
    String status,
    Instant createdAt,
    List<ImportDraftView> items
) {}
