package com.startmywedding.modules.guest.entity;

/**
 * HOUSEHOLD is a family with any number of guests. FRIEND and OTHER always hold exactly one person (SMW-159).
 */
public enum HouseholdType {
    HOUSEHOLD,
    FRIEND,
    OTHER;

    public boolean isSingleGuest() {
        return this != HOUSEHOLD;
    }
}
