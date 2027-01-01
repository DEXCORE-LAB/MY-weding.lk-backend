package com.startmywedding.modules.guest.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.guest.dto.request.HouseholdRequest;
import com.startmywedding.modules.guest.dto.response.HouseholdResponse;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.Household;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdGuestCount;
import com.startmywedding.modules.guest.repository.HouseholdRepository;

@ExtendWith(MockitoExtension.class)
class HouseholdServiceTest {

    private static final long COUPLE_ID = 7L;

    @Mock
    private HouseholdRepository householdRepository;

    @Mock
    private GuestRepository guestRepository;

    @InjectMocks
    private HouseholdService service;

    @Test
    void createTrimsTextAndSavesBlanksAsNull() {
        when(householdRepository.save(any(Household.class))).thenAnswer(call -> {
            Household saved = call.getArgument(0);
            saved.setId(5L);
            return saved;
        });

        HouseholdResponse response = service.create(COUPLE_ID,
                new HouseholdRequest("  Perera family ", GuestSide.BRIDE, "  ", "", "   "));

        ArgumentCaptor<Household> captor = ArgumentCaptor.forClass(Household.class);
        verify(householdRepository).save(captor.capture());
        Household saved = captor.getValue();
        assertThat(saved.getCoupleUserId()).isEqualTo(COUPLE_ID);
        assertThat(saved.getName()).isEqualTo("Perera family");
        assertThat(saved.getContactEmail()).isNull();
        assertThat(saved.getContactPhone()).isNull();
        assertThat(saved.getNotes()).isNull();
        assertThat(response.id()).isEqualTo(5L);
        assertThat(response.guestCount()).isZero();
    }

    @Test
    void listAddsGuestCountsAndZeroForEmptyHouseholds() {
        when(householdRepository.findByCoupleUserIdOrderByNameAscIdAsc(COUPLE_ID))
                .thenReturn(List.of(household(1L, "Fernando family"), household(2L, "Perera family")));
        when(guestRepository.countPerHousehold(COUPLE_ID)).thenReturn(List.of(count(2L, 4)));

        List<HouseholdResponse> list = service.list(COUPLE_ID);

        assertThat(list).extracting(HouseholdResponse::id).containsExactly(1L, 2L);
        assertThat(list).extracting(HouseholdResponse::guestCount).containsExactly(0L, 4L);
    }

    @Test
    void anotherCouplesHouseholdIs404AndNothingChanges() {
        when(householdRepository.findByIdAndCoupleUserId(9L, COUPLE_ID)).thenReturn(Optional.empty());
        HouseholdRequest request = new HouseholdRequest("Silva family", GuestSide.GROOM, null, null, null);

        assertThatThrownBy(() -> service.get(COUPLE_ID, 9L))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage(GuestErrorCodes.HOUSEHOLD_NOT_FOUND);
        assertThatThrownBy(() -> service.update(COUPLE_ID, 9L, request))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(COUPLE_ID, 9L))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(householdRepository, never()).save(any());
        verify(householdRepository, never()).delete(any());
    }

    @Test
    void aFriendIsNotRenamedHereSoThePersonsNameStaysTheSame() {
        Household friend = household(4L, "Kasun Silva");
        friend.setType(HouseholdType.FRIEND);
        when(householdRepository.findByIdAndCoupleUserId(4L, COUPLE_ID)).thenReturn(Optional.of(friend));

        assertThatThrownBy(() -> service.update(COUPLE_ID, 4L,
                new HouseholdRequest("Silva family", GuestSide.GROOM, null, null, null)))
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((BadRequestException) e).getCode())
                .isEqualTo(GuestErrorCodes.SINGLE_GUEST_ONLY);
        assertThat(friend.getName()).isEqualTo("Kasun Silva");
        verify(householdRepository, never()).save(any());
    }

    private static Household household(Long id, String name) {
        Household household = new Household();
        household.setId(id);
        household.setCoupleUserId(COUPLE_ID);
        household.setName(name);
        household.setSide(GuestSide.BOTH);
        return household;
    }

    private static HouseholdGuestCount count(Long householdId, long guests) {
        return new HouseholdGuestCount() {
            @Override
            public Long getHouseholdId() {
                return householdId;
            }

            @Override
            public long getGuestCount() {
                return guests;
            }
        };
    }
}
