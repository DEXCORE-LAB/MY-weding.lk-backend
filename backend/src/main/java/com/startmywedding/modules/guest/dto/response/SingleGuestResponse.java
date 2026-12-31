package com.startmywedding.modules.guest.dto.response;

import java.time.Instant;

import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;

// householdId is the id for this API, the RSVP link and DELETE /couple/households/{id}.
public record SingleGuestResponse(
        Long householdId,
        Long guestId,
        HouseholdType type,
        String fullName,
        GuestSide side,
        String email,
        String phone,
        String notes,
        RsvpStatus rsvpStatus,
        RsvpUpdatedBy rsvpUpdatedBy,
        Instant rsvpUpdatedAt,
        String tableLabel) {
}
