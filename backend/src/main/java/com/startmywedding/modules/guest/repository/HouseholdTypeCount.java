package com.startmywedding.modules.guest.repository;

import com.startmywedding.modules.guest.entity.HouseholdType;

/**
 * How many households of one type a couple has. Types with none aren't returned.
 */
public interface HouseholdTypeCount {

    HouseholdType getType();

    long getTotal();
}
