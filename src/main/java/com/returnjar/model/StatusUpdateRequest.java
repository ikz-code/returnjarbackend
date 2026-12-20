package com.returnjar.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record StatusUpdateRequest(
    @NotNull ReturnStatus status,
    @PositiveOrZero long expectedVersion,
    @Size(max = 1000) String note
) {}
