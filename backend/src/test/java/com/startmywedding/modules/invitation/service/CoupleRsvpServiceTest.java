package com.startmywedding.modules.invitation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.startmywedding.modules.guest.entity.HouseholdType;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.guest.service.HouseholdReplies;
import com.startmywedding.modules.invitation.dto.response.HouseholdRsvpResponse;
import com.startmywedding.modules.invitation.entity.Invitation;
import com.startmywedding.modules.invitation.repository.InvitationRepository;

@ExtendWith(MockitoExtension.class)
class CoupleRsvpServiceTest {

    private static final long COUPLE_ID = 7L;
    private static final Instant REPLIED_AT = Instant.parse("2026-12-22T09:30:00Z");

    @Mock
    private InvitationRepository invitationRepository;

    @Mock
    private GuestDirectory guestDirectory;

    private CoupleRsvpService service;

    @BeforeEach
    void setUp() {
        service = new CoupleRsvpService(invitationRepository, guestDirectory);
    }

    @Test
    void noHouseholdsIsAnEmptyListWithoutAskingForInvitations() {
        when(guestDirectory.findHouseholdReplies(COUPLE_ID)).thenReturn(List.of());

        assertThat(service.list(COUPLE_ID)).isEmpty();
        verifyNoInteractions(invitationRepository);
    }

    @Test
    void eachHouseholdGetsItsOwnInvitationAndTheOrderStays() {
        when(guestDirectory.findHouseholdReplies(COUPLE_ID)).thenReturn(List.of(
                new HouseholdReplies(5L, "Perera family", HouseholdType.HOUSEHOLD, List.of(
                        new HouseholdReplies.Guest(1L, "Nimal", RsvpStatus.DECLINED, RsvpUpdatedBy.GUEST))),
                new HouseholdReplies(6L, "Kasun Silva", HouseholdType.FRIEND, List.of())));
        Invitation invitation = new Invitation();
        invitation.setHouseholdId(5L);
        invitation.setToken("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde");
        invitation.setRsvpDeadline(LocalDate.of(2027, 2, 1));
        invitation.setLastRespondedAt(REPLIED_AT);
        invitation.setRsvpMessage("Sorry, we are abroad");
        when(invitationRepository.findByHouseholdIdIn(List.of(5L, 6L))).thenReturn(List.of(invitation));

        assertThat(service.list(COUPLE_ID)).containsExactly(
                new HouseholdRsvpResponse(5L, "Perera family", HouseholdType.HOUSEHOLD, true,
                        LocalDate.of(2027, 2, 1), REPLIED_AT,
                        "Sorry, we are abroad", List.of(new HouseholdRsvpResponse.Guest(1L, "Nimal",
                                RsvpStatus.DECLINED, RsvpUpdatedBy.GUEST))),
                new HouseholdRsvpResponse(6L, "Kasun Silva", HouseholdType.FRIEND, false, null, null, null, List.of()));
    }
}
