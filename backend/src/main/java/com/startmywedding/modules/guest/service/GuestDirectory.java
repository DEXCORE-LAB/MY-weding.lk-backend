package com.startmywedding.modules.guest.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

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

    // Every household of the couple by name, also those without guests. Two queries, however many there are.
    public List<HouseholdReplies> findHouseholdReplies(Long coupleUserId) {
        Map<Long, List<HouseholdReplies.Guest>> guests = guestRepository.findByCoupleUserId(coupleUserId).stream()
                .collect(Collectors.groupingBy(g -> g.getHousehold().getId(), Collectors.mapping(
                        g -> new HouseholdReplies.Guest(g.getId(), g.getFullName(), g.getRsvpStatus(),
                                g.getRsvpUpdatedBy()),
                        Collectors.toList())));
        return householdRepository.findByCoupleUserIdOrderByNameAscIdAsc(coupleUserId).stream()
                .map(h -> new HouseholdReplies(h.getId(), h.getName(), h.getType(),
                        guests.getOrDefault(h.getId(), List.of())))
                .toList();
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
