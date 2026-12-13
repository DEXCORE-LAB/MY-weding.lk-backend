package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;

import com.startmywedding.modules.task.repository.CouplePlanningSetupRepository;

// The retry and race paths, made deterministic with mocks (a real deadlock can't be forced reliably).
class PlanningSetupServiceRetryTest {

    private static final Long COUPLE = 7L;

    private CouplePlanningSetupRepository setupRepository;
    private DefaultPlanningCreator creator;
    private PlanningSetupService service;

    @BeforeEach
    void setUp() {
        setupRepository = mock(CouplePlanningSetupRepository.class);
        creator = mock(DefaultPlanningCreator.class);
        service = new PlanningSetupService(setupRepository, creator);
    }

    @Test
    void existingMarkerSkipsEverything() {
        when(setupRepository.existsByCoupleUserId(COUPLE)).thenReturn(true);

        service.ensureDefaults(COUPLE);

        verify(creator, never()).create(COUPLE);
    }

    @Test
    void lockConflictIsRetriedOnce() {
        when(setupRepository.existsByCoupleUserId(COUPLE)).thenReturn(false);
        doThrow(new CannotAcquireLockException("deadlock")).doNothing().when(creator).create(COUPLE);

        assertThatCode(() -> service.ensureDefaults(COUPLE)).doesNotThrowAnyException();

        verify(creator, times(2)).create(COUPLE);
    }

    @Test
    void lockConflictWithMarkerNowPresentIsNotRetried() {
        // Before: no marker. After the lock error: someone else created it
        when(setupRepository.existsByCoupleUserId(COUPLE)).thenReturn(false, true);
        doThrow(new PessimisticLockingFailureException("lock wait timeout")).when(creator).create(COUPLE);

        assertThatCode(() -> service.ensureDefaults(COUPLE)).doesNotThrowAnyException();

        verify(creator, times(1)).create(COUPLE);
    }

    @Test
    void secondLockConflictIsRethrown() {
        when(setupRepository.existsByCoupleUserId(COUPLE)).thenReturn(false);
        doThrow(new CannotAcquireLockException("deadlock")).when(creator).create(COUPLE);

        assertThatThrownBy(() -> service.ensureDefaults(COUPLE)).isInstanceOf(CannotAcquireLockException.class);

        verify(creator, times(2)).create(COUPLE);
    }

    @Test
    void duplicateMarkerMeansAnotherRequestWon() {
        when(setupRepository.existsByCoupleUserId(COUPLE)).thenReturn(false, true);
        doThrow(new DataIntegrityViolationException("duplicate")).when(creator).create(COUPLE);

        assertThatCode(() -> service.ensureDefaults(COUPLE)).doesNotThrowAnyException();
    }

    @Test
    void otherIntegrityErrorsAreRethrown() {
        // e.g. the user doesn't exist: no marker afterwards either
        when(setupRepository.existsByCoupleUserId(COUPLE)).thenReturn(false);
        doThrow(new DataIntegrityViolationException("fk")).when(creator).create(COUPLE);

        assertThatThrownBy(() -> service.ensureDefaults(COUPLE))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void retryThatLosesTheRaceIsFine() {
        // Lock error, still no marker, retry hits the other request's marker
        when(setupRepository.existsByCoupleUserId(COUPLE)).thenReturn(false, false, true);
        doThrow(new CannotAcquireLockException("deadlock"))
                .doThrow(new DataIntegrityViolationException("duplicate"))
                .when(creator).create(COUPLE);

        assertThatCode(() -> service.ensureDefaults(COUPLE)).doesNotThrowAnyException();

        verify(creator, times(2)).create(COUPLE);
    }

    @Test
    void happyPathCreatesOnce() {
        when(setupRepository.existsByCoupleUserId(COUPLE)).thenReturn(false);
        doNothing().when(creator).create(COUPLE);

        service.ensureDefaults(COUPLE);

        verify(creator, times(1)).create(COUPLE);
    }
}
