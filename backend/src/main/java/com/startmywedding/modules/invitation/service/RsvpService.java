package com.startmywedding.modules.invitation.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.service.GuestDirectory;
import com.startmywedding.modules.guest.service.RsvpHousehold;
import com.startmywedding.modules.invitation.dto.request.RsvpRequest;
import com.startmywedding.modules.invitation.dto.response.RsvpResponse;
import com.startmywedding.modules.invitation.entity.Invitation;
import com.startmywedding.modules.invitation.repository.InvitationRepository;
import com.startmywedding.modules.task.dto.response.WeddingDetailsResponse;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.service.UserService;

/**
 * The public RSVP page (SMW-113): the token in the link is the only proof, no login.
 * Unknown, replaced and badly shaped tokens all get the same 404. Never log the token.
 */
@Service
@Transactional
public class RsvpService {

    private static final Logger log = LoggerFactory.getLogger(RsvpService.class);

    private final InvitationRepository invitationRepository;
    private final GuestDirectory guestDirectory;
    private final UserService userService;
    private final WeddingDetailsService weddingDetailsService;
    private final Clock clock;

    @Autowired
    public RsvpService(InvitationRepository invitationRepository, GuestDirectory guestDirectory,
            UserService userService, WeddingDetailsService weddingDetailsService) {
        this(invitationRepository, guestDirectory, userService, weddingDetailsService, Clock.systemUTC());
    }

    // For tests
    RsvpService(InvitationRepository invitationRepository, GuestDirectory guestDirectory, UserService userService,
            WeddingDetailsService weddingDetailsService, Clock clock) {
        this.invitationRepository = invitationRepository;
        this.guestDirectory = guestDirectory;
        this.userService = userService;
        this.weddingDetailsService = weddingDetailsService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RsvpResponse view(String token) {
        Invitation invitation = findByToken(token);
        return toResponse(invitation, findHousehold(invitation));
    }

    // Last answer wins if two family members answer at the same time
    public RsvpResponse answer(String token, RsvpRequest request) {
        Invitation invitation = findByToken(token);
        if (!isOpen(invitation)) {
            throw new BadRequestException(InvitationErrorCodes.CLOSED_MESSAGE, InvitationErrorCodes.RSVP_CLOSED);
        }
        RsvpHousehold household = findHousehold(invitation);
        Map<Long, RsvpStatus> answers = checkAnswers(household, request);

        guestDirectory.saveGuestAnswers(invitation.getHouseholdId(), answers);
        // DATETIME(6) keeps microseconds, so PUT and a later GET give the same time
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        if (invitation.getFirstRespondedAt() == null) {
            invitation.setFirstRespondedAt(now);
        }
        invitation.setLastRespondedAt(now);
        invitation.setRsvpMessage(request.message() == null || request.message().isBlank()
                ? null : request.message().strip());
        invitationRepository.save(invitation);
        log.info("RSVP answered for invitation {} (household {})", invitation.getId(), invitation.getHouseholdId());

        return toResponse(invitation, findHousehold(invitation));
    }

    // Unknown ids first, then "every guest exactly once"
    private static Map<Long, RsvpStatus> checkAnswers(RsvpHousehold household, RsvpRequest request) {
        Set<Long> guestIds = household.guests().stream().map(RsvpHousehold.Guest::id).collect(Collectors.toSet());
        Map<Long, RsvpStatus> answers = new HashMap<>();
        boolean duplicate = false;
        for (RsvpRequest.Answer answer : request.answers()) {
            if (!guestIds.contains(answer.guestId())) {
                throw new BadRequestException(InvitationErrorCodes.UNKNOWN_GUEST_MESSAGE,
                        InvitationErrorCodes.RSVP_UNKNOWN_GUEST);
            }
            duplicate |= answers.put(answer.guestId(), answer.rsvpStatus().toGuestStatus()) != null;
        }
        if (duplicate || !answers.keySet().equals(guestIds)) {
            throw new BadRequestException(InvitationErrorCodes.ANSWERS_INCOMPLETE_MESSAGE,
                    InvitationErrorCodes.RSVP_ANSWERS_INCOMPLETE);
        }
        return answers;
    }

    // Open until the end of the deadline day in Sri Lanka, or always without a deadline
    private boolean isOpen(Invitation invitation) {
        LocalDate deadline = invitation.getRsvpDeadline();
        return deadline == null || !LocalDate.now(clock.withZone(InvitationService.SRI_LANKA)).isAfter(deadline);
    }

    private Invitation findByToken(String token) {
        if (!RsvpTokens.hasValidShape(token)) {
            throw linkNotFound();
        }
        return invitationRepository.findByToken(token).orElseThrow(RsvpService::linkNotFound);
    }

    // The household can't be missing (FK cascade); same 404 just in case
    private RsvpHousehold findHousehold(Invitation invitation) {
        return guestDirectory.findRsvpHousehold(invitation.getHouseholdId()).orElseThrow(RsvpService::linkNotFound);
    }

    // The couple comes from the token's household, never from the request
    private RsvpResponse toResponse(Invitation invitation, RsvpHousehold household) {
        CoupleNames names = userService.findCoupleNames(household.coupleUserId())
                .orElseGet(() -> new CoupleNames(null, null));
        WeddingDetailsResponse wedding = weddingDetailsService.get(household.coupleUserId());
        return new RsvpResponse(
                household.name(),
                household.guests().stream()
                        .map(g -> new RsvpResponse.Guest(g.id(), g.fullName(), g.rsvpStatus()))
                        .toList(),
                invitation.getRsvpMessage(),
                invitation.getRsvpDeadline(),
                isOpen(invitation),
                names.brideName(),
                names.groomName(),
                wedding.weddingDate(),
                wedding.venueName(),
                invitation.getLastRespondedAt());
    }

    private static ResourceNotFoundException linkNotFound() {
        return new ResourceNotFoundException(InvitationErrorCodes.RSVP_LINK_NOT_FOUND);
    }
}
