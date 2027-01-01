package com.startmywedding.modules.guest.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.guest.dto.request.GuestRequest;
import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.Household;
import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;
import com.startmywedding.modules.guest.repository.GuestRepository;
import com.startmywedding.modules.guest.repository.HouseholdRepository;

@ExtendWith(MockitoExtension.class)
class GuestServiceTest {

    private static final long COUPLE_ID = 7L;
    private static final Instant NOW = Instant.parse("2026-12-19T06:00:00Z");

    @Mock
    private GuestRepository guestRepository;

    @Mock
    private HouseholdRepository householdRepository;

    private GuestService service;

    @BeforeEach
    void setUp() {
        service = new GuestService(guestRepository, householdRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // ---- Search pattern ----

    @Test
    void likePatternEscapesWildcardsAndTheEscapeCharacter() {
        assertThat(GuestService.likePattern(" Perera ")).isEqualTo("%Perera%");
        assertThat(GuestService.likePattern("50%_off!")).isEqualTo("%50!%!_off!!%");
        assertThat(GuestService.likePattern("   ")).isNull();
        assertThat(GuestService.likePattern(null)).isNull();
    }

    // ---- Table rule ----

    @ParameterizedTest
    @EnumSource(value = RsvpStatus.class, names = { "PENDING", "DECLINED", "MAYBE" })
    void tableForAGuestWhoDidNotAcceptIs400AndNothingIsSaved(RsvpStatus status) {
        GuestRequest request = request(status, "Table 7");

        assertThatThrownBy(() -> service.create(COUPLE_ID, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(GuestErrorCodes.TABLE_NEEDS_ACCEPTED_MESSAGE)
                .extracting(e -> ((BadRequestException) e).getCode())
                .isEqualTo(GuestErrorCodes.GUEST_TABLE_NEEDS_ACCEPTED);
        verify(guestRepository, never()).saveAndFlush(any());
    }

    @Test
    void blankTableIsNoTable() {
        givenHousehold();
        whenSavedReturnIt();

        assertThat(service.create(COUPLE_ID, request(RsvpStatus.DECLINED, "  ")).tableLabel()).isNull();
    }

    // ---- Who changed the answer ----

    @Test
    void newPendingGuestHasNoAnswerYet() {
        givenHousehold();
        whenSavedReturnIt();

        var response = service.create(COUPLE_ID, request(RsvpStatus.PENDING, null));

        assertThat(response.rsvpUpdatedBy()).isNull();
        assertThat(response.rsvpUpdatedAt()).isNull();
    }

    @Test
    void newAcceptedGuestIsTheCouplesAnswer() {
        givenHousehold();
        whenSavedReturnIt();

        var response = service.create(COUPLE_ID, request(RsvpStatus.ACCEPTED, "Table 7"));

        assertThat(response.rsvpUpdatedBy()).isEqualTo(RsvpUpdatedBy.COUPLE);
        assertThat(response.rsvpUpdatedAt()).isEqualTo(NOW);
        assertThat(response.tableLabel()).isEqualTo("Table 7");
    }

    @Test
    void sameStatusKeepsTheGuestsOwnAnswer() {
        Household household = givenHousehold();
        Guest guest = existingGuest(household, RsvpStatus.ACCEPTED);
        guest.setRsvpUpdatedBy(RsvpUpdatedBy.GUEST);
        guest.setRsvpUpdatedAt(Instant.parse("2026-12-01T00:00:00Z"));
        whenSavedReturnIt();

        var response = service.update(COUPLE_ID, 3L, request(RsvpStatus.ACCEPTED, null));

        assertThat(response.rsvpUpdatedBy()).isEqualTo(RsvpUpdatedBy.GUEST);
        assertThat(response.rsvpUpdatedAt()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
    }

    @Test
    void changedStatusIsTheCouplesAnswer() {
        Household household = givenHousehold();
        Guest guest = existingGuest(household, RsvpStatus.ACCEPTED);
        guest.setRsvpUpdatedBy(RsvpUpdatedBy.GUEST);
        guest.setRsvpUpdatedAt(Instant.parse("2026-12-01T00:00:00Z"));
        whenSavedReturnIt();

        var response = service.update(COUPLE_ID, 3L, request(RsvpStatus.DECLINED, null));

        assertThat(response.rsvpStatus()).isEqualTo(RsvpStatus.DECLINED);
        assertThat(response.rsvpUpdatedBy()).isEqualTo(RsvpUpdatedBy.COUPLE);
        assertThat(response.rsvpUpdatedAt()).isEqualTo(NOW);
    }

    // ---- Friends and others (SMW-159) ----

    @ParameterizedTest
    @EnumSource(value = HouseholdType.class, names = { "FRIEND", "OTHER" })
    void aFriendsHouseholdNeverGetsAnotherGuest(HouseholdType type) {
        givenHousehold().setType(type);

        assertSingleGuestOnly(() -> service.create(COUPLE_ID, request(RsvpStatus.PENDING, null)));
        verify(guestRepository, never()).saveAndFlush(any());
    }

    @Test
    void aGuestCannotMoveIntoOrOutOfAFriendsHousehold() {
        Household target = givenHousehold();
        Household own = new Household();
        own.setId(6L);
        Guest guest = existingGuest(own, RsvpStatus.PENDING);

        target.setType(HouseholdType.FRIEND);
        assertSingleGuestOnly(() -> service.update(COUPLE_ID, 3L, request(RsvpStatus.PENDING, null)));

        target.setType(HouseholdType.HOUSEHOLD);
        own.setType(HouseholdType.OTHER);
        assertSingleGuestOnly(() -> service.update(COUPLE_ID, 3L, request(RsvpStatus.PENDING, null)));

        assertThat(guest.getHousehold()).isSameAs(own);
        verify(guestRepository, never()).saveAndFlush(any());
    }

    @Test
    void aFriendIsNotDeletedWithoutTheirHousehold() {
        Household own = new Household();
        own.setType(HouseholdType.FRIEND);
        existingGuest(own, RsvpStatus.PENDING);

        assertSingleGuestOnly(() -> service.delete(COUPLE_ID, 3L));
        verify(guestRepository, never()).delete(any());
    }

    // ---- Not found ----

    @Test
    void anotherCouplesGuestIs404AndNothingChanges() {
        when(guestRepository.findByIdAndCoupleUserId(9L, COUPLE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(COUPLE_ID, 9L))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage(GuestErrorCodes.GUEST_NOT_FOUND);
        assertThatThrownBy(() -> service.update(COUPLE_ID, 9L, request(RsvpStatus.PENDING, null)))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage(GuestErrorCodes.GUEST_NOT_FOUND);
        assertThatThrownBy(() -> service.delete(COUPLE_ID, 9L))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(guestRepository, never()).saveAndFlush(any());
        verify(guestRepository, never()).delete(any());
    }

    @Test
    void anotherCouplesHouseholdIs404() {
        when(householdRepository.findByIdAndCoupleUserId(5L, COUPLE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(COUPLE_ID, request(RsvpStatus.PENDING, null)))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage(GuestErrorCodes.HOUSEHOLD_NOT_FOUND);
        assertThatThrownBy(() -> service.list(COUPLE_ID, null, null, null, 5L, 0, 20))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage(GuestErrorCodes.HOUSEHOLD_NOT_FOUND);
        verify(guestRepository, never()).saveAndFlush(any());
    }

    @Test
    void householdForeignKeyErrorIs404() {
        givenHousehold();
        when(guestRepository.saveAndFlush(any(Guest.class))).thenThrow(integrityError("fk_guest_household"));

        assertThatThrownBy(() -> service.create(COUPLE_ID, request(RsvpStatus.PENDING, null)))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage(GuestErrorCodes.HOUSEHOLD_NOT_FOUND);
    }

    @Test
    void otherIntegrityErrorsAreRethrown() {
        givenHousehold();
        when(guestRepository.saveAndFlush(any(Guest.class))).thenThrow(integrityError("chk_guest_table"));

        assertThatThrownBy(() -> service.create(COUPLE_ID, request(RsvpStatus.PENDING, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static void assertSingleGuestOnly(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((BadRequestException) e).getCode())
                .isEqualTo(GuestErrorCodes.SINGLE_GUEST_ONLY);
    }

    private Household givenHousehold() {
        Household household = new Household();
        household.setId(5L);
        household.setCoupleUserId(COUPLE_ID);
        household.setName("Perera family");
        household.setSide(GuestSide.BRIDE);
        when(householdRepository.findByIdAndCoupleUserId(5L, COUPLE_ID)).thenReturn(Optional.of(household));
        return household;
    }

    private Guest existingGuest(Household household, RsvpStatus status) {
        Guest guest = new Guest();
        guest.setId(3L);
        guest.setHousehold(household);
        guest.setFullName("Nimal Perera");
        guest.setSide(GuestSide.BRIDE);
        guest.setRsvpStatus(status);
        when(guestRepository.findByIdAndCoupleUserId(3L, COUPLE_ID)).thenReturn(Optional.of(guest));
        return guest;
    }

    private void whenSavedReturnIt() {
        when(guestRepository.saveAndFlush(any(Guest.class))).thenAnswer(call -> call.getArgument(0));
    }

    private static GuestRequest request(RsvpStatus status, String table) {
        return new GuestRequest(5L, "Nimal Perera", null, null, GuestSide.BRIDE, status, table);
    }

    private static DataIntegrityViolationException integrityError(String constraint) {
        return new DataIntegrityViolationException("could not execute statement",
                new SQLIntegrityConstraintViolationException("Constraint '" + constraint + "' failed"));
    }
}
