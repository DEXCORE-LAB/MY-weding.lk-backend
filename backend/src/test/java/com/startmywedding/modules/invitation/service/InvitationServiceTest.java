package com.startmywedding.modules.invitation.service;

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
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.invitation.dto.response.RsvpLinkResponse;
import com.startmywedding.modules.invitation.entity.Invitation;
import com.startmywedding.modules.invitation.entity.InvitationStatus;
import com.startmywedding.modules.invitation.repository.InvitationRepository;

@ExtendWith({ MockitoExtension.class, OutputCaptureExtension.class })
class InvitationServiceTest {

    private static final long COUPLE_ID = 7L;
    private static final long HOUSEHOLD_ID = 5L;
    private static final String FRONTEND = "http://localhost:5173";
    // 19 Dec 23:30 in Colombo (UTC+5:30), so "today" there is 19 Dec
    private static final Instant NOW = Instant.parse("2026-12-19T18:00:00Z");

    @Mock
    private InvitationRepository invitationRepository;

    @Mock
    private GuestDirectory guestDirectory;

    private InvitationService service;

    @BeforeEach
    void setUp() {
        service = new InvitationService(invitationRepository, guestDirectory, FRONTEND,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // ---- Tokens ----

    @Test
    void tokensAre43UrlSafeCharactersAndDifferentEachTime() {
        String first = RsvpTokens.newToken();
        String second = RsvpTokens.newToken();

        assertThat(first).matches("[A-Za-z0-9_-]{43}");
        assertThat(RsvpTokens.hasValidShape(first)).isTrue();
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void shapeCheckRejectsJunk() {
        assertThat(RsvpTokens.hasValidShape(null)).isFalse();
        assertThat(RsvpTokens.hasValidShape("short")).isFalse();
        assertThat(RsvpTokens.hasValidShape("a".repeat(44))).isFalse();
        assertThat(RsvpTokens.hasValidShape("a".repeat(42) + "=")).isFalse();
        assertThat(RsvpTokens.hasValidShape("a".repeat(42) + "/")).isFalse();
    }

    // ---- Make a link ----

    @Test
    void firstLinkCreatesADraftInvitationAndNeverLogsTheToken(CapturedOutput output) {
        givenCouplesHousehold();
        when(invitationRepository.findByHouseholdId(HOUSEHOLD_ID)).thenReturn(Optional.empty());
        whenSavedReturnIt();

        RsvpLinkResponse response = service.createOrReplaceLink(COUPLE_ID, HOUSEHOLD_ID);

        String token = response.url().substring((FRONTEND + "/rsvp/").length());
        assertThat(response.url()).startsWith(FRONTEND + "/rsvp/");
        assertThat(token).matches("[A-Za-z0-9_-]{43}");
        assertThat(response.deadline()).isNull();
        assertThat(output).contains("created RSVP link").doesNotContain(token);
    }

    @Test
    void newLinkReplacesTheTokenInTheSameRowAndKeepsTheDeadline(CapturedOutput output) {
        givenCouplesHousehold();
        Invitation invitation = existingInvitation("OLDTOKEN0000000000000000000000000000000000A");
        invitation.setRsvpDeadline(LocalDate.of(2027, 2, 1));
        whenSavedReturnIt();

        RsvpLinkResponse response = service.createOrReplaceLink(COUPLE_ID, HOUSEHOLD_ID);

        assertThat(invitation.getToken()).isNotEqualTo("OLDTOKEN0000000000000000000000000000000000A");
        assertThat(response.url()).isEqualTo(FRONTEND + "/rsvp/" + invitation.getToken());
        assertThat(response.deadline()).isEqualTo(LocalDate.of(2027, 2, 1));
        assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.DRAFT);
        assertThat(output).contains("replaced RSVP link").doesNotContain(invitation.getToken());
    }

    @Test
    void getReturnsTheStoredLink() {
        givenCouplesHousehold();
        existingInvitation("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde");

        assertThat(service.getLink(COUPLE_ID, HOUSEHOLD_ID).url())
                .isEqualTo(FRONTEND + "/rsvp/AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde");
    }

    // ---- Not found ----

    @Test
    void anotherCouplesHouseholdIs404EverywhereAndNothingIsRead() {
        when(guestDirectory.isCouplesHousehold(COUPLE_ID, HOUSEHOLD_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.createOrReplaceLink(COUPLE_ID, HOUSEHOLD_ID))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Household not found");
        assertThatThrownBy(() -> service.getLink(COUPLE_ID, HOUSEHOLD_ID))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Household not found");
        assertThatThrownBy(() -> service.setDeadline(COUPLE_ID, HOUSEHOLD_ID, null))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Household not found");
        verify(invitationRepository, never()).findByHouseholdId(any());
        verify(invitationRepository, never()).saveAndFlush(any());
    }

    @Test
    void noLinkYetIs404ForGetAndDeadline() {
        givenCouplesHousehold();
        when(invitationRepository.findByHouseholdId(HOUSEHOLD_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getLink(COUPLE_ID, HOUSEHOLD_ID))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("RSVP link not found");
        assertThatThrownBy(() -> service.setDeadline(COUPLE_ID, HOUSEHOLD_ID, LocalDate.of(2027, 2, 1)))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("RSVP link not found");
    }

    // ---- Deadline ----

    @Test
    void deadlineTodayInColomboIsFine() {
        givenCouplesHousehold();
        existingInvitation("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde");
        when(invitationRepository.save(any(Invitation.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.setDeadline(COUPLE_ID, HOUSEHOLD_ID, LocalDate.of(2026, 12, 19)).deadline())
                .isEqualTo(LocalDate.of(2026, 12, 19));
    }

    @Test
    void deadlineBeforeTodayIs400() {
        givenCouplesHousehold();
        existingInvitation("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde");

        assertThatThrownBy(() -> service.setDeadline(COUPLE_ID, HOUSEHOLD_ID, LocalDate.of(2026, 12, 18)))
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((BadRequestException) e).getCode())
                .isEqualTo(InvitationErrorCodes.RSVP_DEADLINE_IN_PAST);
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void todayUsesColomboTimeNotUtc() {
        // 20 Dec 00:30 in Colombo, still 19 Dec in UTC
        InvitationService lateNight = new InvitationService(invitationRepository, guestDirectory, FRONTEND,
                Clock.fixed(Instant.parse("2026-12-19T19:00:00Z"), ZoneOffset.UTC));

        assertThat(lateNight.today()).isEqualTo(LocalDate.of(2026, 12, 20));
    }

    @Test
    void nullRemovesTheDeadline() {
        givenCouplesHousehold();
        Invitation invitation = existingInvitation("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde");
        invitation.setRsvpDeadline(LocalDate.of(2027, 2, 1));
        when(invitationRepository.save(any(Invitation.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.setDeadline(COUPLE_ID, HOUSEHOLD_ID, null).deadline()).isNull();
        assertThat(invitation.getRsvpDeadline()).isNull();
    }

    private void givenCouplesHousehold() {
        when(guestDirectory.isCouplesHousehold(COUPLE_ID, HOUSEHOLD_ID)).thenReturn(true);
    }

    private Invitation existingInvitation(String token) {
        Invitation invitation = new Invitation();
        invitation.setId(11L);
        invitation.setHouseholdId(HOUSEHOLD_ID);
        invitation.setToken(token);
        when(invitationRepository.findByHouseholdId(HOUSEHOLD_ID)).thenReturn(Optional.of(invitation));
        return invitation;
    }

    private void whenSavedReturnIt() {
        when(invitationRepository.saveAndFlush(any(Invitation.class))).thenAnswer(call -> {
            Invitation saved = call.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(11L);
            }
            return saved;
        });
    }
}
