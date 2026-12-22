package com.startmywedding.modules.task.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.task.dto.request.WeddingDetailsRequest;
import com.startmywedding.modules.task.dto.response.WeddingDetailsResponse;
import com.startmywedding.modules.task.entity.WeddingDetails;
import com.startmywedding.modules.task.exception.WeddingDetailsFieldException;
import com.startmywedding.modules.task.mapper.WeddingDetailsMapper;
import com.startmywedding.modules.task.repository.WeddingDetailsRepository;
import com.startmywedding.modules.vendor.entity.District;

/**
 * The couple's wedding date and venue (SMW-119). No row = nothing saved yet.
 * Other modules (bookings) read the date through findWeddingDate, never the table.
 */
@Service
public class WeddingDetailsService {

    private static final Logger log = LoggerFactory.getLogger(WeddingDetailsService.class);

    // "Today" for the wedding date is the Sri Lankan date (LP); bookings use the same
    public static final ZoneId SRI_LANKA = ZoneId.of("Asia/Colombo");

    static final String DATE_IN_PAST_MESSAGE = "The wedding date can't be in the past";
    static final String UNKNOWN_DISTRICT_MESSAGE = "Choose a district from the list";

    private final WeddingDetailsRepository repository;
    private final Clock clock;

    @Autowired
    public WeddingDetailsService(WeddingDetailsRepository repository) {
        this(repository, Clock.systemUTC());
    }

    // For tests
    WeddingDetailsService(WeddingDetailsRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public WeddingDetailsResponse get(Long coupleUserId) {
        return WeddingDetailsMapper.toResponse(repository.findByCoupleUserId(coupleUserId).orElse(null));
    }

    // Empty when the couple hasn't set a date. Bookings: no date = can't be COMPLETED (LP).
    @Transactional(readOnly = true)
    public Optional<LocalDate> findWeddingDate(Long coupleUserId) {
        return repository.findByCoupleUserId(coupleUserId).map(WeddingDetails::getWeddingDate);
    }

    // No outer transaction on purpose: after a lost insert race we need a fresh one to update the winner's row
    @Transactional(propagation = Propagation.NEVER)
    public WeddingDetailsResponse save(Long coupleUserId, WeddingDetailsRequest request) {
        District district = toDistrict(request.district());
        String venueName = clean(request.venueName());

        var existing = repository.findByCoupleUserId(coupleUserId);
        if (existing.isPresent()) {
            return update(existing.get(), request.weddingDate(), venueName, district);
        }

        checkDate(request.weddingDate(), null);
        WeddingDetails details = new WeddingDetails();
        details.setCoupleUserId(coupleUserId);
        apply(details, request.weddingDate(), venueName, district);
        try {
            WeddingDetails saved = repository.saveAndFlush(details);
            log.info("Couple {} saved wedding details", coupleUserId);
            return WeddingDetailsMapper.toResponse(saved);
        } catch (DataIntegrityViolationException e) {
            // Another PUT created the row first; any other integrity problem is a real error
            WeddingDetails winner = repository.findByCoupleUserId(coupleUserId).orElseThrow(() -> e);
            log.debug("Wedding details row for couple {} was created by another request, updating it", coupleUserId);
            return update(winner, request.weddingDate(), venueName, district);
        }
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(SRI_LANKA));
    }

    private WeddingDetailsResponse update(WeddingDetails details, LocalDate weddingDate, String venueName,
            District district) {
        checkDate(weddingDate, details.getWeddingDate());
        apply(details, weddingDate, venueName, district);
        WeddingDetails saved = repository.save(details);
        log.info("Couple {} changed wedding details", saved.getCoupleUserId());
        return WeddingDetailsMapper.toResponse(saved);
    }

    // A past date is fine if it's the one already saved, so couples can still edit the venue after the wedding (LP)
    private void checkDate(LocalDate weddingDate, LocalDate savedDate) {
        if (weddingDate != null && !Objects.equals(weddingDate, savedDate) && weddingDate.isBefore(today())) {
            throw new WeddingDetailsFieldException("weddingDate", DATE_IN_PAST_MESSAGE);
        }
    }

    private static void apply(WeddingDetails details, LocalDate weddingDate, String venueName, District district) {
        details.setWeddingDate(weddingDate);
        details.setVenueName(venueName);
        details.setDistrict(district);
    }

    private static District toDistrict(String code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(District.values())
                .filter(district -> district.name().equals(code))
                .findFirst()
                .orElseThrow(() -> new WeddingDetailsFieldException("district", UNKNOWN_DISTRICT_MESSAGE));
    }

    private static String clean(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.strip();
    }
}
