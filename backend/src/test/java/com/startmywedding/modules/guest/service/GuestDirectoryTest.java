package com.startmywedding.modules.guest.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.Household;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdRepository;

@ExtendWith(MockitoExtension.class)
class GuestDirectoryTest {

    private static final long HOUSEHOLD_ID = 5L;
    private static final Instant NOW = Instant.parse("2026-12-19T06:00:00Z");
    private static final Instant EARLIER = Instant.parse("2026-12-01T00:00:00Z");

    @Mock
    private HouseholdRepository householdRepository;

    @Mock
    private GuestRepository guestRepository;

    private GuestDirectory directory;

    @BeforeEach
    void setUp() {
        directory = new GuestDirectory(householdRepository, guestRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void changedAnswersAreTheGuestsAndUnchangedOnesKeepTheirHistory() {
        Guest nimal = guest(1L, "Nimal", RsvpStatus.PENDING, null);
        Guest kamala = guest(2L, "Kamala", RsvpStatus.ACCEPTED, "Table 7");
        kamala.setRsvpUpdatedBy(RsvpUpdatedBy.COUPLE);
        kamala.setRsvpUpdatedAt(EARLIER);
        when(guestRepository.findByHouseholdIdOrderByFullNameAsc(HOUSEHOLD_ID)).thenReturn(List.of(kamala, nimal));

        directory.saveGuestAnswers(HOUSEHOLD_ID, Map.of(1L, RsvpStatus.ACCEPTED, 2L, RsvpStatus.ACCEPTED));

        assertThat(nimal.getRsvpStatus()).isEqualTo(RsvpStatus.ACCEPTED);
        assertThat(nimal.getRsvpUpdatedBy()).isEqualTo(RsvpUpdatedBy.GUEST);
        assertThat(nimal.getRsvpUpdatedAt()).isEqualTo(NOW);
        // Same answer: still the couple's, and the table stays
        assertThat(kamala.getRsvpUpdatedBy()).isEqualTo(RsvpUpdatedBy.COUPLE);
        assertThat(kamala.getRsvpUpdatedAt()).isEqualTo(EARLIER);
        assertThat(kamala.getTableLabel()).isEqualTo("Table 7");
    }

    @Test
    void notAcceptedAnymoreClearsTheTable() {
        Guest kamala = guest(2L, "Kamala", RsvpStatus.ACCEPTED, "Table 7");
        when(guestRepository.findByHouseholdIdOrderByFullNameAsc(HOUSEHOLD_ID)).thenReturn(List.of(kamala));

        directory.saveGuestAnswers(HOUSEHOLD_ID, Map.of(2L, RsvpStatus.MAYBE));

        assertThat(kamala.getRsvpStatus()).isEqualTo(RsvpStatus.MAYBE);
        assertThat(kamala.getTableLabel()).isNull();
    }

    @Test
    void rsvpHouseholdHasOnlyNamesAndAnswers() {
        Household household = new Household();
        household.setId(HOUSEHOLD_ID);
        household.setName("Perera family");
        household.setCoupleUserId(7L);
        Guest nimal = guest(1L, "Nimal", RsvpStatus.MAYBE, null);
        nimal.setPhone("+94771234567");
        when(householdRepository.findById(HOUSEHOLD_ID)).thenReturn(Optional.of(household));
        when(guestRepository.findByHouseholdIdOrderByFullNameAsc(HOUSEHOLD_ID)).thenReturn(List.of(nimal));

        assertThat(directory.findRsvpHousehold(HOUSEHOLD_ID)).contains(new RsvpHousehold(7L, "Perera family",
                List.of(new RsvpHousehold.Guest(1L, "Nimal", RsvpStatus.MAYBE))));
    }

    @Test
    void householdRepliesKeepTheOrderAndIncludeHouseholdsWithoutGuests() {
        Household perera = household(5L, "Perera family");
        Household silva = household(6L, "Kasun Silva");
        silva.setType(HouseholdType.FRIEND);
        Guest nimal = guest(1L, "Nimal", RsvpStatus.ACCEPTED, "Table 7");
        nimal.setHousehold(perera);
        nimal.setRsvpUpdatedBy(RsvpUpdatedBy.COUPLE);
        when(guestRepository.findByCoupleUserId(7L)).thenReturn(List.of(nimal));
        when(householdRepository.findByCoupleUserIdOrderByNameAscIdAsc(7L)).thenReturn(List.of(perera, silva));

        assertThat(directory.findHouseholdReplies(7L)).containsExactly(
                new HouseholdReplies(5L, "Perera family", HouseholdType.HOUSEHOLD, List.of(new HouseholdReplies.Guest(1L, "Nimal",
                        RsvpStatus.ACCEPTED, RsvpUpdatedBy.COUPLE))),
                new HouseholdReplies(6L, "Kasun Silva", HouseholdType.FRIEND, List.of()));
    }

    @Test
    void unknownHouseholdIsEmpty() {
        when(householdRepository.findById(HOUSEHOLD_ID)).thenReturn(Optional.empty());

        assertThat(directory.findRsvpHousehold(HOUSEHOLD_ID)).isEmpty();
    }

    private static Household household(Long id, String name) {
        Household household = new Household();
        household.setId(id);
        household.setName(name);
        return household;
    }

    private static Guest guest(Long id, String name, RsvpStatus status, String table) {
        Guest guest = new Guest();
        guest.setId(id);
        guest.setFullName(name);
        guest.setSide(GuestSide.BRIDE);
        guest.setRsvpStatus(status);
        guest.setTableLabel(table);
        return guest;
    }
}
