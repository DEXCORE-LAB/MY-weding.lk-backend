package com.startmywedding.modules.guest.mapper;

import com.startmywedding.modules.guest.dto.response.SingleGuestResponse;
import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.Household;

public final class SingleGuestMapper {

    private SingleGuestMapper() {
    }

    // Email, phone and notes are the household's: that's where the invitation goes
    public static SingleGuestResponse toResponse(Household household, Guest guest) {
        return new SingleGuestResponse(
                household.getId(),
                guest.getId(),
                household.getType(),
                guest.getFullName(),
                guest.getSide(),
                household.getContactEmail(),
                household.getContactPhone(),
                household.getNotes(),
                guest.getRsvpStatus(),
                guest.getRsvpUpdatedBy(),
                guest.getRsvpUpdatedAt(),
                guest.getTableLabel());
    }
}
