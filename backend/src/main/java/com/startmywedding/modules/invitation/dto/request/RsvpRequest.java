package com.startmywedding.modules.invitation.dto.request;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of PUT /api/v1/rsvp/{token}: one answer for every guest on the invitation.
 * Replaces the household's message too: left out or blank clears it.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RsvpRequest(
        @Schema(description = "Exactly one answer per guest from GET /api/v1/rsvp/{token}")
        @NotEmpty @Size(max = 100) List<@Valid @NotNull Answer> answers,

        @Schema(description = "Note to the couple; trimmed, blank is saved as none", example = "See you there!")
        @Size(max = 500) String message) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Answer(
            @Schema(description = "A guest id from GET /api/v1/rsvp/{token}")
            @NotNull Long guestId,

            @Schema(description = "ACCEPTED, DECLINED or MAYBE")
            @NotNull RsvpAnswerStatus rsvpStatus) {
    }
}
