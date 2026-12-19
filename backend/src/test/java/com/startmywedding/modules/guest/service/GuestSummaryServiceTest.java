package com.startmywedding.modules.guest.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.startmywedding.modules.guest.dto.response.GuestSummaryResponse;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdRepository;
import com.startmywedding.modules.guest.repository.RsvpStatusCount;

@ExtendWith(MockitoExtension.class)
class GuestSummaryServiceTest {

    private static final long COUPLE_ID = 7L;

    @Mock
    private GuestRepository guestRepository;

    @Mock
    private HouseholdRepository householdRepository;

    @InjectMocks
    private GuestSummaryService service;

    @Test
    void addsUpTheStatusesAndPeopleComingIsAccepted() {
        when(guestRepository.countPerStatus(COUPLE_ID)).thenReturn(List.of(
                count(RsvpStatus.ACCEPTED, 4), count(RsvpStatus.DECLINED, 2),
                count(RsvpStatus.MAYBE, 1), count(RsvpStatus.PENDING, 3)));
        when(householdRepository.countByCoupleUserId(COUPLE_ID)).thenReturn(5L);

        assertThat(service.summary(COUPLE_ID)).isEqualTo(new GuestSummaryResponse(10, 4, 2, 1, 3, 4, 5));
    }

    @Test
    void missingStatusesAreZero() {
        when(guestRepository.countPerStatus(COUPLE_ID)).thenReturn(List.of(count(RsvpStatus.PENDING, 2)));
        when(householdRepository.countByCoupleUserId(COUPLE_ID)).thenReturn(1L);

        assertThat(service.summary(COUPLE_ID)).isEqualTo(new GuestSummaryResponse(2, 0, 0, 0, 2, 0, 1));
    }

    @Test
    void emptyListIsAllZero() {
        when(guestRepository.countPerStatus(COUPLE_ID)).thenReturn(List.of());
        when(householdRepository.countByCoupleUserId(COUPLE_ID)).thenReturn(0L);

        assertThat(service.summary(COUPLE_ID)).isEqualTo(new GuestSummaryResponse(0, 0, 0, 0, 0, 0, 0));
    }

    private static RsvpStatusCount count(RsvpStatus status, long total) {
        return new RsvpStatusCount() {
            @Override
            public RsvpStatus getStatus() {
                return status;
            }

            @Override
            public long getTotal() {
                return total;
            }
        };
    }
}
