package com.startmywedding.modules.invitation.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.invitation.dto.request.RsvpDeadlineRequest;
import com.startmywedding.modules.invitation.dto.response.RsvpLinkResponse;
import com.startmywedding.modules.invitation.service.InvitationService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * A household's RSVP link and deadline (SMW-113). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 * No email is sent: the couple copies the link.
 */
@Tag(name = "Couple: RSVP links", description = "A household's RSVP link and deadline (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/households/{householdId}")
public class InvitationController {

    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @Operation(summary = "Make a new RSVP link",
            description = "The first call creates the link. Later calls replace it: the old link stops working at once. "
                    + "The deadline is kept.")
    @ApiResponse(responseCode = "200", description = "The new link")
    @ApiResponse(responseCode = "404", description = "No such household for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/rsvp-link")
    public RsvpLinkResponse createLink(@PathVariable("householdId") Long householdId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return invitationService.createOrReplaceLink(user.id(), householdId);
    }

    @Operation(summary = "The current RSVP link, to copy again")
    @ApiResponse(responseCode = "200", description = "The link")
    @ApiResponse(responseCode = "404", description = "No such household for this couple, or no link made yet",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/rsvp-link")
    public RsvpLinkResponse getLink(@PathVariable("householdId") Long householdId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return invitationService.getLink(user.id(), householdId);
    }

    @Operation(summary = "Set or remove the RSVP deadline",
            description = "Guests can answer until the end of this day (Asia/Colombo). Null removes it. "
                    + "Make a link first.")
    @ApiResponse(responseCode = "200", description = "The link with the new deadline")
    @ApiResponse(responseCode = "400", description = "code RSVP_DEADLINE_IN_PAST, or a bad date",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No such household for this couple, or no link made yet",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/rsvp-deadline")
    public RsvpLinkResponse setDeadline(@PathVariable("householdId") Long householdId,
            @RequestBody RsvpDeadlineRequest request, @AuthenticationPrincipal AuthenticatedUser user) {
        return invitationService.setDeadline(user.id(), householdId, request.deadline());
    }
}
