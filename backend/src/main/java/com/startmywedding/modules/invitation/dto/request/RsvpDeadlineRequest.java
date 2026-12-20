package com.startmywedding.modules.invitation.dto.request;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;

// Body of PUT /api/v1/couple/households/{householdId}/rsvp-deadline
@JsonIgnoreProperties(ignoreUnknown = true)
public record RsvpDeadlineRequest(
        @Schema(description = "Last day guests can answer (closes at the end of the day, Asia/Colombo). "
                + "Null or left out removes the deadline", example = "2027-02-01")
        LocalDate deadline) {
}
