package com.startmywedding.modules.guest.repository;

/**
 * How many guests one household has. Households without guests aren't returned.
 */
public interface HouseholdGuestCount {

    Long getHouseholdId();

    long getGuestCount();
}
