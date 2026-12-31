package com.startmywedding.modules.invitation.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;

import io.swagger.v3.oas.annotations.media.Schema;

// One household on the couple's RSVP page. Never add the link's token here: GET .../rsvp-link returns the link.
public record HouseholdRsvpResponse(
        Long householdId,
        String householdName,

        @Schema(description = "FRIEND and OTHER always have exactly one guest")
        HouseholdType type,

        @Schema(description = "False until the couple makes a link")
        boolean hasLink,

        @Schema(description = "Null when there is no deadline", example = "2027-02-01", nullable = true)
        LocalDate deadline,

        @Schema(description = "The latest reply through the link (UTC). Null when nobody used the link, "
                + "even if the couple entered the answers", example = "2026-12-22T09:30:00Z", nullable = true)
        Instant lastRespondedAt,

        @Schema(description = "The household's message from its latest reply", nullable = true)
        String message,

        @Schema(description = "By name; empty for a household without guests")
        List<Guest> guests) {

    public record Guest(
            Long id,
            String fullName,
            RsvpStatus rsvpStatus,

            @Schema(description = "GUEST through the link, COUPLE from the guest list. Null until someone answers",
                    nullable = true)
            RsvpUpdatedBy rsvpUpdatedBy) {
    }
}
