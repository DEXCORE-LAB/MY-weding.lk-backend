package com.startmywedding.modules.guest.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
import com.startmywedding.modules.guest.dto.request.HouseholdRequest;
import com.startmywedding.modules.guest.dto.response.HouseholdResponse;
import com.startmywedding.modules.guest.service.HouseholdService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * The couple's households (SMW-113): a family or group that gets one invitation.
 * COUPLE only: SecurityConfig guards /api/v1/couple/**.
 */
@Tag(name = "Couple: households", description = "The couple's households (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/households")
public class HouseholdController {

    private final HouseholdService householdService;

    public HouseholdController(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @Operation(summary = "The couple's households, by name",
            description = "Each with its number of guests. Friends and others are in the list too, see type.")
    @ApiResponse(responseCode = "200", description = "All households")
    @GetMapping
    public List<HouseholdResponse> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return householdService.list(user.id());
    }

    @Operation(summary = "One of the couple's households")
    @ApiResponse(responseCode = "200", description = "The household")
    @ApiResponse(responseCode = "404", description = "No such household for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public HouseholdResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return householdService.get(user.id(), id);
    }

    @Operation(summary = "Add a household", description = "Text is trimmed; blank optional fields are saved as none.")
    @ApiResponse(responseCode = "201", description = "Household added")
    @ApiResponse(responseCode = "400", description = "fieldErrors",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HouseholdResponse create(@Valid @RequestBody HouseholdRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return householdService.create(user.id(), request);
    }

    @Operation(summary = "Edit a household",
            description = "Replaces every field: contact details or notes left out are cleared. Guests keep their own side.")
    @ApiResponse(responseCode = "200", description = "Household updated")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code SINGLE_GUEST_ONLY for a friend or other guest",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No such household for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{id}")
    public HouseholdResponse update(@PathVariable("id") Long id, @Valid @RequestBody HouseholdRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return householdService.update(user.id(), id, request);
    }

    @Operation(summary = "Delete a household", description = "Also deletes its guests and its RSVP link.")
    @ApiResponse(responseCode = "204", description = "Household deleted")
    @ApiResponse(responseCode = "404", description = "No such household for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        householdService.delete(user.id(), id);
    }
}
