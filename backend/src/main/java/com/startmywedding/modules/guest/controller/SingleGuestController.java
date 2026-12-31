package com.startmywedding.modules.guest.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.guest.dto.request.SingleGuestRequest;
import com.startmywedding.modules.guest.dto.response.SingleGuestResponse;
import com.startmywedding.modules.guest.service.SingleGuestService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * Friends and others without a family (SMW-159). They are in the household, guest and RSVP lists too,
 * and get their RSVP link from /couple/households/{householdId}/rsvp-link like every household.
 * COUPLE only: SecurityConfig guards /api/v1/couple/**.
 */
@Tag(name = "Couple: friends and others", description = "Guests without a household, one person each (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/single-guests")
public class SingleGuestController {

    private final SingleGuestService singleGuestService;

    public SingleGuestController(SingleGuestService singleGuestService) {
        this.singleGuestService = singleGuestService;
    }

    @Operation(summary = "Add a friend or other guest",
            description = "One person with their own phone, email and invitation. Delete with DELETE /couple/households/{householdId}.")
    @ApiResponse(responseCode = "201", description = "Guest added")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code GUEST_TABLE_NEEDS_ACCEPTED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SingleGuestResponse create(@Valid @RequestBody SingleGuestRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return singleGuestService.create(user.id(), request);
    }

    @Operation(summary = "Edit a friend or other guest",
            description = "Replaces every field. FRIEND and OTHER can be swapped, but never become a household.")
    @ApiResponse(responseCode = "200", description = "Guest updated")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code GUEST_TABLE_NEEDS_ACCEPTED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Not this couple's, or it's a real household",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{householdId}")
    public SingleGuestResponse update(@PathVariable("householdId") Long householdId,
            @Valid @RequestBody SingleGuestRequest request, @AuthenticationPrincipal AuthenticatedUser user) {
        return singleGuestService.update(user.id(), householdId, request);
    }
}
