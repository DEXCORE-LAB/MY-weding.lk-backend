package com.startmywedding.modules.guest.service;

import java.util.EnumMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.guest.dto.response.GuestSummaryResponse;
import com.startmywedding.modules.guest.entity.GuestSettings;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.GuestSettingsRepository;
import com.startmywedding.modules.guest.repository.HouseholdRepository;
import com.startmywedding.modules.guest.repository.HouseholdTypeCount;
import com.startmywedding.modules.guest.repository.RsvpStatusCount;

/**
 * Guest counts for the couple's dashboard (SMW-113). Nothing is stored: it's counted on each call.
 */
@Service
@Transactional(readOnly = true)
public class GuestSummaryService {

    private final GuestRepository guestRepository;
    private final HouseholdRepository householdRepository;
    private final GuestSettingsRepository settingsRepository;

    public GuestSummaryService(GuestRepository guestRepository, HouseholdRepository householdRepository,
            GuestSettingsRepository settingsRepository) {
        this.guestRepository = guestRepository;
        this.householdRepository = householdRepository;
        this.settingsRepository = settingsRepository;
    }

    public GuestSummaryResponse summary(Long coupleUserId) {
        Map<RsvpStatus, Long> counts = new EnumMap<>(RsvpStatus.class);
        for (RsvpStatusCount row : guestRepository.countPerStatus(coupleUserId)) {
            counts.put(row.getStatus(), row.getTotal());
        }
        Map<HouseholdType, Long> types = new EnumMap<>(HouseholdType.class);
        for (HouseholdTypeCount row : householdRepository.countPerType(coupleUserId)) {
            types.put(row.getType(), row.getTotal());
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
                types.getOrDefault(HouseholdType.HOUSEHOLD, 0L),
                types.getOrDefault(HouseholdType.FRIEND, 0L),
                types.getOrDefault(HouseholdType.OTHER, 0L),
                settingsRepository.findByCoupleUserId(coupleUserId).map(GuestSettings::getTotalChairs).orElse(null));
    }
}
