package com.startmywedding.modules.support.dto.request;

import com.startmywedding.modules.support.entity.SupportCategory;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// POST /api/v1/support/tickets. Texts are trimmed before saving.
public record CreateTicketRequest(
        @NotNull(message = "Category is required")
        SupportCategory category,

        @Schema(example = "I can't change my phone number")
        @NotBlank(message = "Subject is required")
        @Size(max = 120, message = "Subject must be at most 120 characters")
        String subject,

        @Schema(example = "The profile page shows an error when I save.")
        @NotBlank(message = "Message is required")
        @Size(max = 2000, message = "Message must be at most 2000 characters")
        String message) {
}
