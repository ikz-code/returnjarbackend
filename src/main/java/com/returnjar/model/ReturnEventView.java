package com.returnjar.model;

import java.time.Instant;
import java.util.UUID;

public record ReturnEventView(UUID id, String type, String note, Instant occurredAt) {}
