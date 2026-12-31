package com.startmywedding.modules.guest.dto.request;

import com.startmywedding.modules.guest.entity.HouseholdType;

/**
 * What a guest without a family can be. No HOUSEHOLD: a friend never becomes a household.
 */
public enum SingleGuestType {
    FRIEND,
    OTHER;

    public HouseholdType toHouseholdType() {
        return HouseholdType.valueOf(name());
    }
}
