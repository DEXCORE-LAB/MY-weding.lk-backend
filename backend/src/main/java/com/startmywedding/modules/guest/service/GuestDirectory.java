package com.startmywedding.modules.guest.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdRepository;

/**
 * What other modules (invitation) may ask the guest module. They never use guest entities or repositories.
 */
@Service
@Transactional(readOnly = true)
public class GuestDirectory {

    private final HouseholdRepository householdRepository;
    private final GuestRepository guestRepository;
    private final Clock clock;

    @Autowired
    public GuestDirectory(HouseholdRepository householdRepository, GuestRepository guestRepository) {
        this(householdRepository, guestRepository, Clock.systemUTC());
    }

    // For tests
    GuestDirectory(HouseholdRepository householdRepository, GuestRepository guestRepository, Clock clock) {
        this.householdRepository = householdRepository;
        this.guestRepository = guestRepository;
        this.clock = clock;
    }

    // False for an unknown id and for another couple's household
    public boolean isCouplesHousehold(Long coupleUserId, Long householdId) {
        return householdRepository.existsByIdAndCoupleUserId(householdId, coupleUserId);
    }

    // For the public RSVP page. Guests sorted by name.
    public Optional<RsvpHousehold> findRsvpHousehold(Long householdId) {
        return householdRepository.findById(householdId).map(household -> new RsvpHousehold(
                household.getCoupleUserId(),
                household.getName(),
                guestRepository.findByHouseholdIdOrderByFullNameAsc(householdId).stream()
                        .map(g -> new RsvpHousehold.Guest(g.getId(), g.getFullName(), g.getRsvpStatus()))
                        .toList()));
    }

    /**
     * Saves the household's answers from the RSVP link. The caller has already checked that the
     * ids are exactly this household's guests. Only real changes count as the guest's answer.
     */
    @Transactional
    public void saveGuestAnswers(Long householdId, Map<Long, RsvpStatus> answers) {
        Instant now = Instant.now(clock);
        for (Guest guest : guestRepository.findByHouseholdIdOrderByFullNameAsc(householdId)) {
            RsvpStatus answer = answers.get(guest.getId());
            if (answer == null || answer == guest.getRsvpStatus()) {
                continue;
            }
            guest.setRsvpStatus(answer);
            guest.setRsvpUpdatedBy(RsvpUpdatedBy.GUEST);
            guest.setRsvpUpdatedAt(now);
            // Only accepted guests keep a table (chk_guest_table)
            if (answer != RsvpStatus.ACCEPTED) {
                guest.setTableLabel(null);
            }
        }
    }
}
