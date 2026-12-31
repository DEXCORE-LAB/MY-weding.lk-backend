package com.startmywedding.modules.guest.mapper;

import com.startmywedding.modules.guest.dto.response.HouseholdResponse;
import com.startmywedding.modules.guest.entity.Household;

public final class HouseholdMapper {

    private HouseholdMapper() {
    }

    public static HouseholdResponse toResponse(Household household, long guestCount) {
        return new HouseholdResponse(
                household.getId(),
                household.getName(),
                household.getType(),
                household.getSide(),
                household.getContactEmail(),
                household.getContactPhone(),
                household.getNotes(),
                guestCount);
    }
}
