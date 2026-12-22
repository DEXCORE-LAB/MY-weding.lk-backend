package com.startmywedding.modules.invitation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.guest.service.RsvpHousehold;
import com.startmywedding.modules.invitation.dto.request.RsvpAnswerStatus;
import com.startmywedding.modules.invitation.dto.request.RsvpRequest;
import com.startmywedding.modules.invitation.dto.response.RsvpResponse;
import com.startmywedding.modules.invitation.entity.Invitation;
import com.startmywedding.modules.invitation.repository.InvitationRepository;
import com.startmywedding.modules.task.dto.response.WeddingDetailsResponse;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.entity.District;

@ExtendWith({ MockitoExtension.class, OutputCaptureExtension.class })
class RsvpServiceTest {

    private static final String TOKEN = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde";
    private static final long HOUSEHOLD_ID = 5L;
    private static final long COUPLE_ID = 7L;
    // 19 Dec 23:30 in Colombo, so "today" there is 19 Dec
    private static final Instant NOW = Instant.parse("2026-12-19T18:00:00Z");

    @Mock
    private InvitationRepository invitationRepository;

    @Mock
    private GuestDirectory guestDirectory;

    @Mock
    private UserService userService;

    @Mock
    private WeddingDetailsService weddingDetailsService;

    private RsvpService service;

    @BeforeEach
    void setUp() {
        service = new RsvpService(invitationRepository, guestDirectory, userService, weddingDetailsService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // ---- Token ----

    @ParameterizedTest
    @ValueSource(strings = { "short", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcdef", "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abc=e" })
    void badlyShapedTokenIs404WithoutADatabaseLookup(String token) {
        assertThatThrownBy(() -> service.view(token))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("RSVP link not found");
        verifyNoInteractions(invitationRepository, guestDirectory, userService, weddingDetailsService);
    }

    @Test
    void unknownTokenIs404ForViewAndAnswer() {
        when(invitationRepository.findByToken(TOKEN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.view(TOKEN))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("RSVP link not found");
        assertThatThrownBy(() -> service.answer(TOKEN, request(answer(1L, RsvpAnswerStatus.ACCEPTED))))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("RSVP link not found");
        verifyNoInteractions(guestDirectory, userService, weddingDetailsService);
    }

    // ---- View ----

    @Test
    void viewShowsTheGuestsAndIsOpenWithoutADeadline() {
        givenInvitation(null);
        givenGuests(guest(1L, "Kamala", RsvpStatus.PENDING), guest(2L, "Nimal", RsvpStatus.ACCEPTED));

        RsvpResponse response = service.view(TOKEN);

        assertThat(response.householdName()).isEqualTo("Perera family");
        assertThat(response.guests()).containsExactly(
                new RsvpResponse.Guest(1L, "Kamala", RsvpStatus.PENDING),
                new RsvpResponse.Guest(2L, "Nimal", RsvpStatus.ACCEPTED));
        assertThat(response.open()).isTrue();
    }

    @Test
    void viewShowsTheCouplesNamesDateVenueAndLastReply() {
        Invitation invitation = givenInvitation(null);
        Instant replied = Instant.parse("2026-12-10T08:00:00Z");
        invitation.setLastRespondedAt(replied);
        givenGuests(guest(1L, "Kamala", RsvpStatus.ACCEPTED));
        when(userService.findCoupleNames(COUPLE_ID)).thenReturn(Optional.of(new CoupleNames("Nimali", "Kasun")));
        when(weddingDetailsService.get(COUPLE_ID)).thenReturn(
                new WeddingDetailsResponse(LocalDate.of(2027, 3, 14), "Cinnamon Grand", District.COLOMBO));

        RsvpResponse response = service.view(TOKEN);

        assertThat(response.brideName()).isEqualTo("Nimali");
        assertThat(response.groomName()).isEqualTo("Kasun");
        assertThat(response.weddingDate()).isEqualTo(LocalDate.of(2027, 3, 14));
        assertThat(response.venueName()).isEqualTo("Cinnamon Grand");
        assertThat(response.lastRespondedAt()).isEqualTo(replied);
    }

    @Test
    void nothingStoredYetGivesNulls() {
        givenInvitation(null);
        givenGuests(guest(1L, "Kamala", RsvpStatus.PENDING));

        RsvpResponse response = service.view(TOKEN);

        assertThat(response.brideName()).isNull();
        assertThat(response.groomName()).isNull();
        assertThat(response.weddingDate()).isNull();
        assertThat(response.venueName()).isNull();
        assertThat(response.lastRespondedAt()).isNull();
    }

    @Test
    void deadlineTodayInColomboIsStillOpen() {
        givenInvitation(LocalDate.of(2026, 12, 19));
        givenGuests(guest(1L, "Kamala", RsvpStatus.PENDING));

        assertThat(service.view(TOKEN).open()).isTrue();
    }

    @Test
    void afterTheDeadlineViewIsReadOnlyAndAnswerIs400() {
        Invitation invitation = givenInvitation(LocalDate.of(2026, 12, 18));
        givenGuests(guest(1L, "Kamala", RsvpStatus.PENDING));

        assertThat(service.view(TOKEN).open()).isFalse();
        assertThatThrownBy(() -> service.answer(TOKEN, request(answer(1L, RsvpAnswerStatus.ACCEPTED))))
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((BadRequestException) e).getCode())
                .isEqualTo(InvitationErrorCodes.RSVP_CLOSED);
        verify(guestDirectory, never()).saveGuestAnswers(any(), anyMap());
        assertThat(invitation.getLastRespondedAt()).isNull();
    }

    // ---- Answer rules ----

    @Test
    void guestFromAnotherHouseholdIs400UnknownGuest() {
        givenInvitation(null);
        givenGuests(guest(1L, "Kamala", RsvpStatus.PENDING));

        assertThatThrownBy(() -> service.answer(TOKEN,
                request(answer(1L, RsvpAnswerStatus.ACCEPTED), answer(99L, RsvpAnswerStatus.ACCEPTED))))
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((BadRequestException) e).getCode())
                .isEqualTo(InvitationErrorCodes.RSVP_UNKNOWN_GUEST);
        verify(guestDirectory, never()).saveGuestAnswers(any(), anyMap());
    }

    @Test
    void missingGuestIs400Incomplete() {
        givenInvitation(null);
        givenGuests(guest(1L, "Kamala", RsvpStatus.PENDING), guest(2L, "Nimal", RsvpStatus.PENDING));

        assertIncomplete(request(answer(1L, RsvpAnswerStatus.ACCEPTED)));
    }

    @Test
    void sameGuestTwiceIs400Incomplete() {
        givenInvitation(null);
        givenGuests(guest(1L, "Kamala", RsvpStatus.PENDING), guest(2L, "Nimal", RsvpStatus.PENDING));

        assertIncomplete(request(answer(1L, RsvpAnswerStatus.ACCEPTED), answer(1L, RsvpAnswerStatus.DECLINED)));
    }

    @Test
    void answerSavesEveryGuestTheMessageAndTheTimesAndNeverLogsTheToken(CapturedOutput output) {
        Invitation invitation = givenInvitation(null);
        givenGuests(guest(1L, "Kamala", RsvpStatus.PENDING), guest(2L, "Nimal", RsvpStatus.PENDING));

        RsvpResponse response = service.answer(TOKEN, new RsvpRequest(List.of(answer(1L, RsvpAnswerStatus.ACCEPTED),
                answer(2L, RsvpAnswerStatus.MAYBE)), "  See you there!  "));

        verify(guestDirectory).saveGuestAnswers(HOUSEHOLD_ID, Map.of(1L, RsvpStatus.ACCEPTED, 2L, RsvpStatus.MAYBE));
        verify(invitationRepository).save(invitation);
        assertThat(response.lastRespondedAt()).isEqualTo(NOW);
        assertThat(invitation.getFirstRespondedAt()).isEqualTo(NOW);
        assertThat(invitation.getLastRespondedAt()).isEqualTo(NOW);
        assertThat(invitation.getRsvpMessage()).isEqualTo("See you there!");
        assertThat(output).contains("RSVP answered for invitation 11").doesNotContain(TOKEN);
    }

    @Test
    void laterAnswerKeepsTheFirstTimeAndBlankMessageClearsIt() {
        Invitation invitation = givenInvitation(null);
        Instant first = Instant.parse("2026-12-10T08:00:00Z");
        invitation.setFirstRespondedAt(first);
        invitation.setLastRespondedAt(first);
        invitation.setRsvpMessage("Old note");
        givenGuests(guest(1L, "Kamala", RsvpStatus.ACCEPTED));

        service.answer(TOKEN, new RsvpRequest(List.of(answer(1L, RsvpAnswerStatus.DECLINED)), "   "));

        assertThat(invitation.getFirstRespondedAt()).isEqualTo(first);
        assertThat(invitation.getLastRespondedAt()).isEqualTo(NOW);
        assertThat(invitation.getRsvpMessage()).isNull();
    }

    private void assertIncomplete(RsvpRequest request) {
        assertThatThrownBy(() -> service.answer(TOKEN, request))
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((BadRequestException) e).getCode())
                .isEqualTo(InvitationErrorCodes.RSVP_ANSWERS_INCOMPLETE);
        verify(guestDirectory, never()).saveGuestAnswers(any(), anyMap());
    }

    private Invitation givenInvitation(LocalDate deadline) {
        Invitation invitation = new Invitation();
        invitation.setId(11L);
        invitation.setHouseholdId(HOUSEHOLD_ID);
        invitation.setToken(TOKEN);
        invitation.setRsvpDeadline(deadline);
        when(invitationRepository.findByToken(TOKEN)).thenReturn(Optional.of(invitation));
        return invitation;
    }

    private void givenGuests(RsvpHousehold.Guest... guests) {
        when(guestDirectory.findRsvpHousehold(HOUSEHOLD_ID))
                .thenReturn(Optional.of(new RsvpHousehold(COUPLE_ID, "Perera family", List.of(guests))));
        // Default: nothing stored. Lenient, because refused answers never get this far
        lenient().when(userService.findCoupleNames(COUPLE_ID)).thenReturn(Optional.of(new CoupleNames(null, null)));
        lenient().when(weddingDetailsService.get(COUPLE_ID)).thenReturn(new WeddingDetailsResponse(null, null, null));
    }

    private static RsvpHousehold.Guest guest(Long id, String name, RsvpStatus status) {
        return new RsvpHousehold.Guest(id, name, status);
    }

    private static RsvpRequest.Answer answer(Long guestId, RsvpAnswerStatus status) {
        return new RsvpRequest.Answer(guestId, status);
    }

    private static RsvpRequest request(RsvpRequest.Answer... answers) {
        return new RsvpRequest(List.of(answers), null);
    }
}
