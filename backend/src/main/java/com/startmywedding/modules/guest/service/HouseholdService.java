package com.startmywedding.modules.guest.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.guest.dto.request.HouseholdRequest;
import com.startmywedding.modules.guest.dto.response.HouseholdResponse;
import com.startmywedding.modules.guest.entity.Household;
import com.startmywedding.modules.guest.mapper.HouseholdMapper;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdGuestCount;
import com.startmywedding.modules.guest.repository.HouseholdRepository;

/**
 * The couple's households (SMW-113). Every method takes the logged-in couple's id, so another
 * couple's household is simply "not found".
 */
@Service
@Transactional
public class HouseholdService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdService.class);

    private final HouseholdRepository householdRepository;
    private final GuestRepository guestRepository;

    public HouseholdService(HouseholdRepository householdRepository, GuestRepository guestRepository) {
        this.householdRepository = householdRepository;
        this.guestRepository = guestRepository;
    }

    @Transactional(readOnly = true)
    public List<HouseholdResponse> list(Long coupleUserId) {
        Map<Long, Long> counts = guestRepository.countPerHousehold(coupleUserId).stream()
                .collect(Collectors.toMap(HouseholdGuestCount::getHouseholdId, HouseholdGuestCount::getGuestCount));
        return householdRepository.findByCoupleUserIdOrderByNameAscIdAsc(coupleUserId).stream()
                .map(h -> HouseholdMapper.toResponse(h, counts.getOrDefault(h.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public HouseholdResponse get(Long coupleUserId, Long householdId) {
        Household household = findOwned(coupleUserId, householdId);
        return HouseholdMapper.toResponse(household, guestRepository.countByHouseholdId(householdId));
    }

    public HouseholdResponse create(Long coupleUserId, HouseholdRequest request) {
        Household household = new Household();
        household.setCoupleUserId(coupleUserId);
        applyFields(household, request);

        Household saved = householdRepository.save(household);
        log.info("Couple {} added household {}", coupleUserId, saved.getId());
        return HouseholdMapper.toResponse(saved, 0);
    }

    // Full replace. Guests keep their own side; the UI only uses the household's side as a default.
    public HouseholdResponse update(Long coupleUserId, Long householdId, HouseholdRequest request) {
        Household household = findOwned(coupleUserId, householdId);
        // Its name is also the person's name, so SingleGuestService changes both
        GuestService.checkNotSingleGuest(household);
        applyFields(household, request);

        Household saved = householdRepository.save(household);
        log.info("Couple {} updated household {}", coupleUserId, householdId);
        return HouseholdMapper.toResponse(saved, guestRepository.countByHouseholdId(householdId));
    }

    // Also how a friend is deleted. The database deletes its guests and invitation too (ON DELETE CASCADE).
    public void delete(Long coupleUserId, Long householdId) {
        householdRepository.delete(findOwned(coupleUserId, householdId));
        log.info("Couple {} deleted household {}", coupleUserId, householdId);
    }

    private static void applyFields(Household household, HouseholdRequest request) {
        household.setName(request.name().strip());
        household.setSide(request.side());
        household.setContactEmail(blankToNull(request.contactEmail()));
        household.setContactPhone(blankToNull(request.contactPhone()));
        household.setNotes(blankToNull(request.notes()));
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private Household findOwned(Long coupleUserId, Long householdId) {
        return householdRepository.findByIdAndCoupleUserId(householdId, coupleUserId)
                .orElseThrow(() -> new ResourceNotFoundException(GuestErrorCodes.HOUSEHOLD_NOT_FOUND));
    }
}
