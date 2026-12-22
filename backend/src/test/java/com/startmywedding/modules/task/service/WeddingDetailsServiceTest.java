package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import com.startmywedding.modules.task.dto.request.WeddingDetailsRequest;
import com.startmywedding.modules.task.dto.response.WeddingDetailsResponse;
import com.startmywedding.modules.task.entity.WeddingDetails;
import com.startmywedding.modules.task.exception.WeddingDetailsFieldException;
import com.startmywedding.modules.task.repository.WeddingDetailsRepository;
import com.startmywedding.modules.vendor.entity.District;

// Date rules with a fixed clock, and the insert race a real database can't produce on demand
@ExtendWith(MockitoExtension.class)
class WeddingDetailsServiceTest {

    private static final long COUPLE_ID = 7L;
    // 22 Dec 2026 11:30 in Colombo
    private static final Clock NOON = Clock.fixed(Instant.parse("2026-12-22T06:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

    @Mock
    private WeddingDetailsRepository repository;

    private WeddingDetailsService service;

    @BeforeEach
    void setUp() {
        service = new WeddingDetailsService(repository, NOON);
    }

    // ---- Nothing saved yet ----

    @Test
    void getIsAllNullWithoutARow() {
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());

        assertThat(service.get(COUPLE_ID)).isEqualTo(new WeddingDetailsResponse(null, null, null));
    }

    @Test
    void findWeddingDateIsEmptyWithoutARowOrADate() {
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty())
                .thenReturn(Optional.of(details(null)));

        assertThat(service.findWeddingDate(COUPLE_ID)).isEmpty();
        assertThat(service.findWeddingDate(COUPLE_ID)).isEmpty();
    }

    // ---- Date rules (LP) ----

    @Test
    void yesterdayIsRejected() {
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(COUPLE_ID, request(YESTERDAY)))
                .isInstanceOf(WeddingDetailsFieldException.class)
                .hasMessage(WeddingDetailsService.DATE_IN_PAST_MESSAGE)
                .extracting("field").isEqualTo("weddingDate");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void todayIsAllowed() {
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(WeddingDetails.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.save(COUPLE_ID, request(TODAY)).weddingDate()).isEqualTo(TODAY);
    }

    @Test
    void nullDateIsAllowedAndClearsTheSavedOne() {
        WeddingDetails existing = details(TODAY.plusMonths(3));
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        assertThat(service.save(COUPLE_ID, request(null)).weddingDate()).isNull();
        assertThat(existing.getWeddingDate()).isNull();
    }

    @Test
    void unchangedPastDateIsAllowedSoTheVenueCanBeEdited() {
        LocalDate pastWedding = LocalDate.of(2026, 11, 1);
        WeddingDetails existing = details(pastWedding);
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        WeddingDetailsResponse saved = service.save(COUPLE_ID,
                new WeddingDetailsRequest(pastWedding, "New venue", "KANDY"));

        assertThat(saved.weddingDate()).isEqualTo(pastWedding);
        assertThat(saved.venueName()).isEqualTo("New venue");
    }

    @Test
    void changingToAnotherPastDateIsRejected() {
        WeddingDetails existing = details(LocalDate.of(2026, 11, 1));
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.save(COUPLE_ID, request(YESTERDAY)))
                .isInstanceOf(WeddingDetailsFieldException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void todayIsTheSriLankanDateNotUtc() {
        // 01:30 on 22 Dec in Colombo, still 21 Dec in UTC
        service = new WeddingDetailsService(repository,
                Clock.fixed(Instant.parse("2026-12-21T20:00:00Z"), ZoneOffset.UTC));
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(COUPLE_ID, request(LocalDate.of(2026, 12, 21))))
                .isInstanceOf(WeddingDetailsFieldException.class);
    }

    // ---- Other fields ----

    @Test
    void venueIsTrimmedAndBlankBecomesNull() {
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(WeddingDetails.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.save(COUPLE_ID, new WeddingDetailsRequest(null, "  Galle Face  ", null)).venueName())
                .isEqualTo("Galle Face");
        assertThat(service.save(COUPLE_ID, new WeddingDetailsRequest(null, "   ", null)).venueName()).isNull();
    }

    @Test
    void unknownDistrictIsAFieldError() {
        assertThatThrownBy(() -> service.save(COUPLE_ID, new WeddingDetailsRequest(null, null, "colombo")))
                .isInstanceOf(WeddingDetailsFieldException.class)
                .extracting("field").isEqualTo("district");
    }

    // ---- Insert or update ----

    @Test
    void firstSaveInsertsTheRow() {
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(WeddingDetails.class))).thenAnswer(call -> call.getArgument(0));

        WeddingDetailsResponse saved = service.save(COUPLE_ID,
                new WeddingDetailsRequest(TODAY.plusMonths(3), "Cinnamon Grand", "COLOMBO"));

        assertThat(saved).isEqualTo(new WeddingDetailsResponse(TODAY.plusMonths(3), "Cinnamon Grand", District.COLOMBO));
        verify(repository, never()).save(any());
    }

    @Test
    void lostInsertRaceUpdatesTheWinnersRow() {
        WeddingDetails winner = details(null);
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty()).thenReturn(Optional.of(winner));
        when(repository.saveAndFlush(any(WeddingDetails.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uk_wedding_details_couple'"));
        when(repository.save(winner)).thenReturn(winner);

        assertThat(service.save(COUPLE_ID, request(TODAY)).weddingDate()).isEqualTo(TODAY);
        assertThat(winner.getWeddingDate()).isEqualTo(TODAY);
    }

    private static WeddingDetailsRequest request(LocalDate weddingDate) {
        return new WeddingDetailsRequest(weddingDate, null, null);
    }

    private static WeddingDetails details(LocalDate weddingDate) {
        WeddingDetails details = new WeddingDetails();
        details.setCoupleUserId(COUPLE_ID);
        details.setWeddingDate(weddingDate);
        return details;
    }
}
