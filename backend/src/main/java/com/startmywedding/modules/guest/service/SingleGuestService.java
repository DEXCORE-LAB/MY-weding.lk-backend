package com.startmywedding.modules.guest.service;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.guest.dto.request.SingleGuestRequest;
import com.startmywedding.modules.guest.dto.response.SingleGuestResponse;
import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.Household;
import com.startmywedding.modules.guest.mapper.SingleGuestMapper;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdRepository;

/**
 * Friends and others without a family (SMW-159): a household of one person. Both rows are saved
 * together, so the name and side always match. Deleting goes through HouseholdService.
 */
@Service
@Transactional
public class SingleGuestService {

    private static final Logger log = LoggerFactory.getLogger(SingleGuestService.class);

    private final HouseholdRepository householdRepository;
    private final GuestRepository guestRepository;
    private final Clock clock;

    @Autowired
    public SingleGuestService(HouseholdRepository householdRepository, GuestRepository guestRepository) {
        this(householdRepository, guestRepository, Clock.systemUTC());
    }

    // For tests
    SingleGuestService(HouseholdRepository householdRepository, GuestRepository guestRepository, Clock clock) {
        this.householdRepository = householdRepository;
        this.guestRepository = guestRepository;
        this.clock = clock;
    }

    public SingleGuestResponse create(Long coupleUserId, SingleGuestRequest request) {
        GuestService.checkTableRule(request.rsvpStatus(), request.tableLabel());
        Household household = new Household();
        household.setCoupleUserId(coupleUserId);
        SingleGuestResponse saved = save(household, new Guest(), request);
        log.info("Couple {} added single guest {} (household {})", coupleUserId, saved.guestId(),
                saved.householdId());
        return saved;
    }

    // Full replace. A real household is "not found" here, so it can never become a friend.
    public SingleGuestResponse update(Long coupleUserId, Long householdId, SingleGuestRequest request) {
        Household household = householdRepository.findByIdAndCoupleUserId(householdId, coupleUserId)
                .filter(h -> h.getType().isSingleGuest())
                .orElseThrow(SingleGuestService::notFound);
        // Always exactly one: the other endpoints can't add, move or delete it
        Guest guest = guestRepository.findByHouseholdIdOrderByFullNameAsc(householdId).stream()
                .findFirst().orElseThrow(SingleGuestService::notFound);
        GuestService.checkTableRule(request.rsvpStatus(), request.tableLabel());
        SingleGuestResponse saved = save(household, guest, request);
        log.info("Couple {} updated single guest {} (household {})", coupleUserId, saved.guestId(), householdId);
        return saved;
    }

    private SingleGuestResponse save(Household household, Guest guest, SingleGuestRequest request) {
        String name = request.fullName().strip();
        household.setName(name);
        household.setType(request.type().toHouseholdType());
        household.setSide(request.side());
        household.setContactEmail(HouseholdService.blankToNull(request.email()));
        household.setContactPhone(HouseholdService.blankToNull(request.phone()));
        household.setNotes(HouseholdService.blankToNull(request.notes()));
        Household savedHousehold = householdRepository.save(household);

        guest.setHousehold(savedHousehold);
        guest.setFullName(name);
        guest.setSide(request.side());
        guest.setTableLabel(HouseholdService.blankToNull(request.tableLabel()));
        GuestService.applyAnswer(guest, request.rsvpStatus(), Instant.now(clock));
        return SingleGuestMapper.toResponse(savedHousehold, guestRepository.saveAndFlush(guest));
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(GuestErrorCodes.GUEST_NOT_FOUND);
    }
}
