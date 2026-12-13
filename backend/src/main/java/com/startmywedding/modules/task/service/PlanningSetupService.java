package com.startmywedding.modules.task.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.task.repository.CouplePlanningSetupRepository;

/**
 * Creates a couple's default tasks and budget categories the first time they're needed.
 * Call it from the controller BEFORE any @Transactional service method, never from inside one:
 * the caller's transaction would miss the new rows (MySQL REPEATABLE READ) or be marked rollback-only
 * by a duplicate. Propagation.NEVER makes Spring throw if someone tries.
 */
@Service
public class PlanningSetupService {

    private static final Logger log = LoggerFactory.getLogger(PlanningSetupService.class);

    private final CouplePlanningSetupRepository setupRepository;
    private final DefaultPlanningCreator creator;

    public PlanningSetupService(CouplePlanningSetupRepository setupRepository, DefaultPlanningCreator creator) {
        this.setupRepository = setupRepository;
        this.creator = creator;
    }

    @Transactional(propagation = Propagation.NEVER)
    public void ensureDefaults(Long coupleUserId) {
        if (setupRepository.existsByCoupleUserId(coupleUserId)) {
            return;
        }
        try {
            createUnlessSomeoneElseDid(coupleUserId);
        } catch (PessimisticLockingFailureException e) {
            // Deadlock or lock timeout (rare, 3+ requests at once): one more try
            if (setupRepository.existsByCoupleUserId(coupleUserId)) {
                return;
            }
            log.debug("Lock conflict creating planning defaults for couple {}, trying once more", coupleUserId);
            createUnlessSomeoneElseDid(coupleUserId);
        }
    }

    // A duplicate marker means another request won the race: that's fine.
    private void createUnlessSomeoneElseDid(Long coupleUserId) {
        try {
            creator.create(coupleUserId);
        } catch (DataIntegrityViolationException e) {
            // Any other integrity problem (e.g. unknown user) is a real error
            if (!setupRepository.existsByCoupleUserId(coupleUserId)) {
                throw e;
            }
            log.debug("Planning defaults for couple {} were created by another request", coupleUserId);
        }
    }
}
