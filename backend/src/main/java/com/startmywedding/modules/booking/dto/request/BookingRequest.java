package com.startmywedding.modules.booking.dto.request;

import jakarta.validation.constraints.NotNull;

// A couple's booking request: one of their tasks and the package they want for it
public record BookingRequest(
        @NotNull Long taskId,
        @NotNull Long packageId) {
}
