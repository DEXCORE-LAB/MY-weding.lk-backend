package com.startmywedding.modules.guest.service;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.guest.dto.request.GuestRequest;
import com.startmywedding.modules.guest.dto.response.GuestResponse;
import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.Household;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;
import com.startmywedding.modules.guest.mapper.GuestMapper;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdRepository;

/**
 * The couple's guest list (SMW-113). Every method takes the logged-in couple's id, so another
 * couple's guest or household is simply "not found".
 */
@Service
@Transactional
public class GuestService {

    private static final Logger log = LoggerFactory.getLogger(GuestService.class);

    // The FK from guest to household
    static final String HOUSEHOLD_FOREIGN_KEY = "fk_guest_household";

    // Escape character for LIKE; '!' avoids MySQL's special handling of backslashes
    static final char LIKE_ESCAPE = '!';

    private final GuestRepository guestRepository;
    private final HouseholdRepository householdRepository;
    private final Clock clock;

    @Autowired
    public GuestService(GuestRepository guestRepository, HouseholdRepository householdRepository) {
        this(guestRepository, householdRepository, Clock.systemUTC());
    }

    // For tests
    GuestService(GuestRepository guestRepository, HouseholdRepository householdRepository, Clock clock) {
        this.guestRepository = guestRepository;
        this.householdRepository = householdRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<GuestResponse> list(Long coupleUserId, String search, GuestSide side, RsvpStatus status,
            Long householdId, int page, int size) {
        // A wrong household id is a 404, not an empty page
        if (householdId != null) {
            findOwnedHousehold(coupleUserId, householdId);
        }
        return PageResponse.from(guestRepository
                .search(coupleUserId, householdId, side, status, likePattern(search), PageRequest.of(page, size))
                .map(GuestMapper::toResponse));
    }

    @Transactional(readOnly = true)
    public GuestResponse get(Long coupleUserId, Long guestId) {
        return GuestMapper.toResponse(findOwned(coupleUserId, guestId));
    }

    public GuestResponse create(Long coupleUserId, GuestRequest request) {
        checkTableRule(request.rsvpStatus(), request.tableLabel());
        Household household = findOwnedHousehold(coupleUserId, request.householdId());
        checkNotSingleGuest(household);
        Guest guest = new Guest();
        applyFields(guest, household, request);

        Guest saved = saveCheckingHousehold(guest);
        log.info("Couple {} added guest {} to household {}", coupleUserId, saved.getId(), request.householdId());
        return GuestMapper.toResponse(saved);
    }

    // Full replace, like task PUT
    public GuestResponse update(Long coupleUserId, Long guestId, GuestRequest request) {
        Guest guest = findOwned(coupleUserId, guestId);
        checkTableRule(request.rsvpStatus(), request.tableLabel());
        Household household = findOwnedHousehold(coupleUserId, request.householdId());
        // Neither out of a friend's household nor into one
        checkNotSingleGuest(guest.getHousehold());
        checkNotSingleGuest(household);
        applyFields(guest, household, request);

        Guest saved = saveCheckingHousehold(guest);
        log.info("Couple {} updated guest {}", coupleUserId, guestId);
        return GuestMapper.toResponse(saved);
    }

    public void delete(Long coupleUserId, Long guestId) {
        Guest guest = findOwned(coupleUserId, guestId);
        // DELETE /couple/households/{id} deletes a friend, so no empty household stays behind
        checkNotSingleGuest(guest.getHousehold());
        guestRepository.delete(guest);
        log.info("Couple {} deleted guest {}", coupleUserId, guestId);
    }

    // "50%_off" must match those characters, not act as wildcards
    static String likePattern(String search) {
        if (search == null || search.isBlank()) {
            return null;
        }
        StringBuilder pattern = new StringBuilder("%");
        for (char c : search.strip().toCharArray()) {
            if (c == '%' || c == '_' || c == LIKE_ESCAPE) {
                pattern.append(LIKE_ESCAPE);
            }
            pattern.append(c);
        }
        return pattern.append('%').toString();
    }

    // A friend or other guest is changed through SingleGuestService only (SMW-159)
    static void checkNotSingleGuest(Household household) {
        if (household.getType().isSingleGuest()) {
            throw new BadRequestException(GuestErrorCodes.SINGLE_GUEST_ONLY_MESSAGE,
                    GuestErrorCodes.SINGLE_GUEST_ONLY);
        }
    }

    static void checkTableRule(RsvpStatus status, String tableLabel) {
        boolean hasTable = tableLabel != null && !tableLabel.isBlank();
        if (hasTable && status != RsvpStatus.ACCEPTED) {
            throw new BadRequestException(GuestErrorCodes.TABLE_NEEDS_ACCEPTED_MESSAGE,
                    GuestErrorCodes.GUEST_TABLE_NEEDS_ACCEPTED);
        }
    }

    private void applyFields(Guest guest, Household household, GuestRequest request) {
        guest.setHousehold(household);
        guest.setFullName(request.fullName().strip());
        guest.setPhone(HouseholdService.blankToNull(request.phone()));
        guest.setEmail(HouseholdService.blankToNull(request.email()));
        guest.setSide(request.side());
        guest.setTableLabel(HouseholdService.blankToNull(request.tableLabel()));
        applyAnswer(guest, request.rsvpStatus(), Instant.now(clock));
    }

    // Only a real change counts as the couple's answer (a new guest starts as PENDING)
    static void applyAnswer(Guest guest, RsvpStatus status, Instant now) {
        if (guest.getRsvpStatus() != status) {
            guest.setRsvpStatus(status);
            guest.setRsvpUpdatedBy(RsvpUpdatedBy.COUPLE);
            guest.setRsvpUpdatedAt(now);
        }
    }

    // Safety net: the household was deleted between the check and the insert
    private Guest saveCheckingHousehold(Guest guest) {
        try {
            return guestRepository.saveAndFlush(guest);
        } catch (DataIntegrityViolationException e) {
            String message = e.getMostSpecificCause().getMessage();
            if (message != null && message.contains(HOUSEHOLD_FOREIGN_KEY)) {
                throw householdNotFound();
            }
            throw e;
        }
    }

    private Guest findOwned(Long coupleUserId, Long guestId) {
        return guestRepository.findByIdAndCoupleUserId(guestId, coupleUserId)
                .orElseThrow(() -> new ResourceNotFoundException(GuestErrorCodes.GUEST_NOT_FOUND));
    }

    private Household findOwnedHousehold(Long coupleUserId, Long householdId) {
        return householdRepository.findByIdAndCoupleUserId(householdId, coupleUserId)
                .orElseThrow(GuestService::householdNotFound);
    }

    private static ResourceNotFoundException householdNotFound() {
        return new ResourceNotFoundException(GuestErrorCodes.HOUSEHOLD_NOT_FOUND);
    }
}
