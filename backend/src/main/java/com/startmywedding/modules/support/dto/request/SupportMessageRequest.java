package com.startmywedding.modules.support.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// A new message in a ticket, from the user or an admin. Trimmed before saving.
public record SupportMessageRequest(
        @NotBlank(message = "Message is required")
        @Size(max = 2000, message = "Message must be at most 2000 characters")
        String message) {
}
