package com.startmywedding.modules.guest.dto.response;

import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.HouseholdType;

// guestCount lets the UI show "4 guests" without loading them.
public record HouseholdResponse(
        Long id,
        String name,
        HouseholdType type,
        GuestSide side,
        String contactEmail,
        String contactPhone,
        String notes,
        long guestCount) {
}
