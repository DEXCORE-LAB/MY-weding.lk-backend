package com.startmywedding.modules.guest.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.guest.dto.request.GuestRequest;
import com.startmywedding.modules.guest.dto.request.TotalChairsRequest;
import com.startmywedding.modules.guest.dto.response.GuestResponse;
import com.startmywedding.modules.guest.dto.response.GuestSummaryResponse;
import com.startmywedding.modules.guest.dto.response.TotalChairsResponse;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.service.GuestService;
import com.startmywedding.modules.guest.service.GuestSettingsService;
import com.startmywedding.modules.guest.service.GuestSummaryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * The couple's guest list (SMW-113). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 */
@Tag(name = "Couple: guests", description = "The couple's guest list (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/guests")
public class GuestController {

    private final GuestService guestService;
    private final GuestSummaryService summaryService;
    private final GuestSettingsService settingsService;

    public GuestController(GuestService guestService, GuestSummaryService summaryService,
            GuestSettingsService settingsService) {
        this.guestService = guestService;
        this.summaryService = summaryService;
        this.settingsService = settingsService;
    }

    @Operation(summary = "The couple's guests, by household name then guest name",
            description = "Filters are optional and combine. search looks in the name, ignoring case.")
    @ApiResponse(responseCode = "200", description = "One page of guests")
    @ApiResponse(responseCode = "400", description = "Bad page, size, side, rsvpStatus or search",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "householdId isn't one of the couple's households",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public PageResponse<GuestResponse> list(
            @Parameter(description = "Part of a name; % and _ are matched as text")
            @RequestParam(name = "search", required = false) @Size(max = 100) String search,
            @Parameter(description = "BRIDE, GROOM or BOTH")
            @RequestParam(name = "side", required = false) GuestSide side,
            @Parameter(description = "PENDING, ACCEPTED, DECLINED or MAYBE")
            @RequestParam(name = "rsvpStatus", required = false) RsvpStatus rsvpStatus,
            @Parameter(description = "Only this household's guests")
            @RequestParam(name = "householdId", required = false) Long householdId,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return guestService.list(user.id(), search, side, rsvpStatus, householdId, page, size);
    }

    // A fixed path wins over /{id}, so "summary" is never read as an id
    @Operation(summary = "Guest counts for the dashboard",
            description = "peopleComing equals accepted while there are no plus-ones. All zero for an empty list. "
                    + "totalChairs is null until the couple saves it.")
    @ApiResponse(responseCode = "200", description = "The counts")
    @GetMapping("/summary")
    public GuestSummaryResponse summary(@AuthenticationPrincipal AuthenticatedUser user) {
        return summaryService.summary(user.id());
    }

    // Also a fixed path, so "chairs" is never read as an id
    @Operation(summary = "Save the number of chairs in the hall", description = "null removes it.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "Not a whole number from 1 to 5000",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/chairs")
    public TotalChairsResponse saveTotalChairs(@Valid @RequestBody TotalChairsRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return settingsService.saveTotalChairs(user.id(), request);
    }

    @Operation(summary = "One of the couple's guests")
    @ApiResponse(responseCode = "200", description = "The guest")
    @ApiResponse(responseCode = "404", description = "No such guest for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public GuestResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return guestService.get(user.id(), id);
    }

    @Operation(summary = "Add a guest to one of the couple's households")
    @ApiResponse(responseCode = "201", description = "Guest added")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code GUEST_TABLE_NEEDS_ACCEPTED or SINGLE_GUEST_ONLY",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Household not found for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GuestResponse create(@Valid @RequestBody GuestRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return guestService.create(user.id(), request);
    }

    @Operation(summary = "Edit a guest",
            description = "Replaces every field: phone, email or tableLabel left out are cleared. "
                    + "A changed rsvpStatus is recorded as the couple's change.")
    @ApiResponse(responseCode = "200", description = "Guest updated")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code GUEST_TABLE_NEEDS_ACCEPTED or SINGLE_GUEST_ONLY",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Guest or household not found for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{id}")
    public GuestResponse update(@PathVariable("id") Long id, @Valid @RequestBody GuestRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return guestService.update(user.id(), id, request);
    }

    @Operation(summary = "Delete a guest")
    @ApiResponse(responseCode = "204", description = "Guest deleted")
    @ApiResponse(responseCode = "400", description = "Code SINGLE_GUEST_ONLY: delete a friend's household instead",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No such guest for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        guestService.delete(user.id(), id);
    }
}
