package com.startmywedding.modules.invitation.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.startmywedding.modules.guest.entity.RsvpStatus;

import io.swagger.v3.oas.annotations.media.Schema;

// Anyone with the link can read this: never add the couple's email, phone or user id, or guests' contacts.
public record RsvpResponse(
        String householdName,
        List<Guest> guests,
        String message,
        LocalDate deadline,
        boolean open,

        @Schema(description = "Null for couples who signed up before names were stored", example = "Nimali",
                nullable = true)
        String brideName,

        @Schema(description = "Null for couples who signed up before names were stored", example = "Kasun",
                nullable = true)
        String groomName,

        @Schema(description = "Null until the couple sets it", example = "2027-03-14", nullable = true)
        LocalDate weddingDate,

        @Schema(description = "Null until the couple sets it", example = "Cinnamon Grand", nullable = true)
        String venueName,

        @Schema(description = "The household's latest reply through the link (UTC), null before the first one",
                example = "2026-12-22T09:30:00Z", nullable = true)
        Instant lastRespondedAt) {

    public record Guest(Long id, String fullName, RsvpStatus rsvpStatus) {
    }
}
