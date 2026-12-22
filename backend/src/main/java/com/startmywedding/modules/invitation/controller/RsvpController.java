package com.startmywedding.modules.invitation.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.modules.invitation.dto.request.RsvpRequest;
import com.startmywedding.modules.invitation.dto.response.RsvpResponse;
import com.startmywedding.modules.invitation.service.RsvpService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * The guest's RSVP page (SMW-113). Public: /api/v1/rsvp/** is in PublicEndpoints, the token is the proof.
 */
@Tag(name = "Public: RSVP", description = "A household answers its invitation through the link (no login)")
@ApiResponse(responseCode = "404", description = "Unknown or replaced link",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/rsvp/{token}")
public class RsvpController {

    private final RsvpService rsvpService;

    public RsvpController(RsvpService rsvpService) {
        this.rsvpService = rsvpService;
    }

    @Operation(summary = "The invitation's guests and their current answers",
            description = "open is false after the deadline: show the answers read-only. "
                    + "Names, wedding date, venue and lastRespondedAt can be null.")
    @ApiResponse(responseCode = "200", description = "The household's guests")
    @GetMapping
    public RsvpResponse view(@Parameter(description = "The token from the RSVP link") @PathVariable("token") String token) {
        return rsvpService.view(token);
    }

    @Operation(summary = "Answer for every guest on the invitation",
            description = "Send one answer per guest. Can be changed until the deadline; the latest answer wins.")
    @ApiResponse(responseCode = "200", description = "The saved answers")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code RSVP_CLOSED, RSVP_UNKNOWN_GUEST "
            + "or RSVP_ANSWERS_INCOMPLETE", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping
    public RsvpResponse answer(@Parameter(description = "The token from the RSVP link") @PathVariable("token") String token,
            @Valid @RequestBody RsvpRequest request) {
        return rsvpService.answer(token, request);
    }
}
