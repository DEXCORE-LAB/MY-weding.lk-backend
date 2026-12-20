package com.startmywedding.modules.invitation.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.invitation.dto.response.RsvpLinkResponse;
import com.startmywedding.modules.invitation.entity.Invitation;
import com.startmywedding.modules.invitation.repository.InvitationRepository;

/**
 * The couple's RSVP links (SMW-113): one invitation per household. The token is stored as is
 * (LP, SMW-75) so the couple can copy the link again. Never log it.
 */
@Service
@Transactional
public class InvitationService {

    private static final Logger log = LoggerFactory.getLogger(InvitationService.class);

    static final ZoneId SRI_LANKA = ZoneId.of("Asia/Colombo");

    private final InvitationRepository invitationRepository;
    private final GuestDirectory guestDirectory;
    private final String frontendUrl;
    private final Clock clock;

    @Autowired
    public InvitationService(InvitationRepository invitationRepository, GuestDirectory guestDirectory,
            @Value("${app.frontend-url}") String frontendUrl) {
        this(invitationRepository, guestDirectory, frontendUrl, Clock.systemUTC());
    }

    // For tests
    InvitationService(InvitationRepository invitationRepository, GuestDirectory guestDirectory, String frontendUrl,
            Clock clock) {
        this.invitationRepository = invitationRepository;
        this.guestDirectory = guestDirectory;
        this.frontendUrl = frontendUrl;
        this.clock = clock;
    }

    // First call creates the invitation; later calls replace the token, so the old link stops working
    public RsvpLinkResponse createOrReplaceLink(Long coupleUserId, Long householdId) {
        checkHousehold(coupleUserId, householdId);
        Invitation invitation = invitationRepository.findByHouseholdId(householdId).orElse(null);
        boolean replacing = invitation != null;
        if (!replacing) {
            invitation = new Invitation();
            invitation.setHouseholdId(householdId);
        }
        invitation.setToken(RsvpTokens.newToken());

        Invitation saved = invitationRepository.saveAndFlush(invitation);
        log.info("Couple {} {} RSVP link of invitation {} (household {})", coupleUserId,
                replacing ? "replaced" : "created", saved.getId(), householdId);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public RsvpLinkResponse getLink(Long coupleUserId, Long householdId) {
        checkHousehold(coupleUserId, householdId);
        return toResponse(findInvitation(householdId));
    }

    // Null removes the deadline. Today is fine: the link stays open until the end of the day.
    public RsvpLinkResponse setDeadline(Long coupleUserId, Long householdId, LocalDate deadline) {
        checkHousehold(coupleUserId, householdId);
        Invitation invitation = findInvitation(householdId);
        if (deadline != null && deadline.isBefore(today())) {
            throw new BadRequestException(InvitationErrorCodes.DEADLINE_IN_PAST_MESSAGE,
                    InvitationErrorCodes.RSVP_DEADLINE_IN_PAST);
        }
        invitation.setRsvpDeadline(deadline);

        Invitation saved = invitationRepository.save(invitation);
        log.info("Couple {} {} the RSVP deadline of invitation {}", coupleUserId,
                deadline == null ? "removed" : "set", saved.getId());
        return toResponse(saved);
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(SRI_LANKA));
    }

    private void checkHousehold(Long coupleUserId, Long householdId) {
        if (!guestDirectory.isCouplesHousehold(coupleUserId, householdId)) {
            throw new ResourceNotFoundException(InvitationErrorCodes.HOUSEHOLD_NOT_FOUND);
        }
    }

    private Invitation findInvitation(Long householdId) {
        return invitationRepository.findByHouseholdId(householdId)
                .orElseThrow(() -> new ResourceNotFoundException(InvitationErrorCodes.RSVP_LINK_NOT_FOUND));
    }

    private RsvpLinkResponse toResponse(Invitation invitation) {
        return new RsvpLinkResponse(link(invitation.getToken()), invitation.getRsvpDeadline());
    }

    // e.g. http://localhost:5173/rsvp/<token>
    private String link(String token) {
        return UriComponentsBuilder.fromUriString(frontendUrl).pathSegment("rsvp", token).build().toUriString();
    }
}
