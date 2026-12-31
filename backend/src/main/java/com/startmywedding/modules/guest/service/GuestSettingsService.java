package com.startmywedding.modules.guest.service;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.guest.dto.request.TotalChairsRequest;
import com.startmywedding.modules.guest.dto.response.TotalChairsResponse;
import com.startmywedding.modules.guest.repository.GuestSettingsRepository;

/**
 * The couple's guest list settings (SMW-159). GuestSummaryService returns the chairs with the counts.
 */
@Service
@Transactional
public class GuestSettingsService {

    private static final Logger log = LoggerFactory.getLogger(GuestSettingsService.class);

    private final GuestSettingsRepository repository;

    public GuestSettingsService(GuestSettingsRepository repository) {
        this.repository = repository;
    }

    // Null removes the number. The latest save wins.
    public TotalChairsResponse saveTotalChairs(Long coupleUserId, TotalChairsRequest request) {
        repository.saveTotalChairs(coupleUserId, request.totalChairs(), Instant.now());
        log.info("Couple {} {} the number of chairs", coupleUserId,
                request.totalChairs() == null ? "removed" : "saved");
        return new TotalChairsResponse(request.totalChairs());
    }
}
