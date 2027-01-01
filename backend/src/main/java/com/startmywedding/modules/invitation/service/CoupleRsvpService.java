package com.startmywedding.modules.invitation.service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.guest.service.HouseholdReplies;
import com.startmywedding.modules.invitation.dto.response.HouseholdRsvpResponse;
import com.startmywedding.modules.invitation.entity.Invitation;
import com.startmywedding.modules.invitation.repository.InvitationRepository;

/**
 * Every household's replies for the couple (SMW-127). Three queries in total, however many
 * households there are: households, guests and invitations.
 */
@Service
@Transactional(readOnly = true)
public class CoupleRsvpService {

    private final InvitationRepository invitationRepository;
    private final GuestDirectory guestDirectory;

    public CoupleRsvpService(InvitationRepository invitationRepository, GuestDirectory guestDirectory) {
        this.invitationRepository = invitationRepository;
        this.guestDirectory = guestDirectory;
    }

    public List<HouseholdRsvpResponse> list(Long coupleUserId) {
        List<HouseholdReplies> households = guestDirectory.findHouseholdReplies(coupleUserId);
        if (households.isEmpty()) {
            return List.of();
        }
        List<Long> ids = households.stream().map(HouseholdReplies::householdId).toList();
        Map<Long, Invitation> invitations = invitationRepository.findByHouseholdIdIn(ids).stream()
                .collect(Collectors.toMap(Invitation::getHouseholdId, Function.identity()));
        return households.stream()
                .map(household -> toResponse(household, invitations.get(household.householdId())))
                .toList();
    }

    // invitation is null when the couple hasn't made a link yet
    private static HouseholdRsvpResponse toResponse(HouseholdReplies household, Invitation invitation) {
        return new HouseholdRsvpResponse(
                household.householdId(),
                household.name(),
                household.type(),
                invitation != null,
                invitation == null ? null : invitation.getRsvpDeadline(),
                invitation == null ? null : invitation.getLastRespondedAt(),
                invitation == null ? null : invitation.getRsvpMessage(),
                household.guests().stream()
                        .map(g -> new HouseholdRsvpResponse.Guest(g.id(), g.fullName(), g.rsvpStatus(),
                                g.rsvpUpdatedBy()))
                        .toList());
    }
}
