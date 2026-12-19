package com.startmywedding.modules.guest.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.guest.repository.HouseholdRepository;

/**
 * What other modules (invitation) may ask the guest module. They never use guest entities or repositories.
 */
@Service
@Transactional(readOnly = true)
public class GuestDirectory {

    private final HouseholdRepository householdRepository;

    public GuestDirectory(HouseholdRepository householdRepository) {
        this.householdRepository = householdRepository;
    }

    // False for an unknown id and for another couple's household
    public boolean isCouplesHousehold(Long coupleUserId, Long householdId) {
        return householdRepository.existsByIdAndCoupleUserId(householdId, coupleUserId);
    }
}
