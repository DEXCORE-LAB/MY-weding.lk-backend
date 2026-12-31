package com.startmywedding.modules.guest.dto.response;

import java.time.Instant;

import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;

// Household name included so the list can group guests without a second call.
public record GuestResponse(
        Long id,
        Long householdId,
        String householdName,
        HouseholdType householdType,
        String fullName,
        String phone,
        String email,
        GuestSide side,
        RsvpStatus rsvpStatus,
        RsvpUpdatedBy rsvpUpdatedBy,
        Instant rsvpUpdatedAt,
        String tableLabel) {
}
