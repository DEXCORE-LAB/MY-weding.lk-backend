package com.startmywedding.modules.invitation.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.invitation.dto.response.HouseholdRsvpResponse;
import com.startmywedding.modules.invitation.service.CoupleRsvpService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Who has replied and who hasn't (SMW-127). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 */
@Tag(name = "Couple: RSVP replies", description = "Each household's answers and message (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/v1/couple/rsvps")
public class CoupleRsvpController {

    private final CoupleRsvpService coupleRsvpService;

    public CoupleRsvpController(CoupleRsvpService coupleRsvpService) {
        this.coupleRsvpService = coupleRsvpService;
    }

    @Operation(summary = "Every household with its guests' answers and message",
            description = "By household name, not paged. Never returns the link itself, emails or phones. "
                    + "A replaced link keeps the earlier reply and message.")
    @ApiResponse(responseCode = "200", description = "The households; an empty list when there are none")
    @ApiResponse(responseCode = "401", description = "Not logged in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Not a couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public List<HouseholdRsvpResponse> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return coupleRsvpService.list(user.id());
    }
}
