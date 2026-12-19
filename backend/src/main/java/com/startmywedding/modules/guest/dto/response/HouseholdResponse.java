package com.startmywedding.modules.guest.dto.response;

import com.startmywedding.modules.guest.entity.GuestSide;

// guestCount lets the UI show "4 guests" without loading them.
public record HouseholdResponse(
        Long id,
        String name,
        GuestSide side,
        String contactEmail,
        String contactPhone,
        String notes,
        long guestCount) {
}
