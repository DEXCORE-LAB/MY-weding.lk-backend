package com.startmywedding.modules.guest.service;

import java.util.EnumMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.guest.dto.response.GuestSummaryResponse;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdRepository;
import com.startmywedding.modules.guest.repository.RsvpStatusCount;

/**
 * Guest counts for the couple's dashboard (SMW-113). Nothing is stored: it's counted on each call.
 */
@Service
@Transactional(readOnly = true)
public class GuestSummaryService {

    private final GuestRepository guestRepository;
    private final HouseholdRepository householdRepository;

    public GuestSummaryService(GuestRepository guestRepository, HouseholdRepository householdRepository) {
        this.guestRepository = guestRepository;
        this.householdRepository = householdRepository;
    }

    public GuestSummaryResponse summary(Long coupleUserId) {
        Map<RsvpStatus, Long> counts = new EnumMap<>(RsvpStatus.class);
        for (RsvpStatusCount row : guestRepository.countPerStatus(coupleUserId)) {
            counts.put(row.getStatus(), row.getTotal());
        }
        long accepted = counts.getOrDefault(RsvpStatus.ACCEPTED, 0L);
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        return new GuestSummaryResponse(
                total,
                accepted,
                counts.getOrDefault(RsvpStatus.DECLINED, 0L),
                counts.getOrDefault(RsvpStatus.MAYBE, 0L),
                counts.getOrDefault(RsvpStatus.PENDING, 0L),
                // No plus-ones yet, so everyone coming is an accepted guest
                accepted,
                householdRepository.countByCoupleUserId(coupleUserId));
    }
}
