package com.startmywedding.modules.task.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.task.dto.request.WeddingDetailsRequest;
import com.startmywedding.modules.task.dto.response.WeddingDetailsResponse;
import com.startmywedding.modules.task.service.WeddingDetailsService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * The couple's wedding date and venue (SMW-119). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 */
@Tag(name = "Couple: wedding", description = "The couple's wedding date and venue (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/wedding")
public class WeddingDetailsController {

    private final WeddingDetailsService weddingDetailsService;

    public WeddingDetailsController(WeddingDetailsService weddingDetailsService) {
        this.weddingDetailsService = weddingDetailsService;
    }

    @Operation(summary = "The couple's wedding details", description = "Every field is null until the couple sets it.")
    @ApiResponse(responseCode = "200", description = "The wedding details")
    @GetMapping
    public WeddingDetailsResponse get(@AuthenticationPrincipal AuthenticatedUser user) {
        return weddingDetailsService.get(user.id());
    }

    @Operation(summary = "Save the wedding details",
            description = "Replaces all three fields; null clears one. The date can't be before today in Sri Lanka "
                    + "(Asia/Colombo), unless it's the date already saved.")
    @ApiResponse(responseCode = "200", description = "The saved wedding details")
    @ApiResponse(responseCode = "400", description = "fieldErrors: weddingDate in the past, venueName over 100 "
            + "characters, or an unknown district",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "code WEDDING_DATE_HAS_OPEN_REQUESTS: clearing the date while "
            + "booking requests are pending or accepted (SMW-133). Nothing is saved.",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping
    public WeddingDetailsResponse save(@Valid @RequestBody WeddingDetailsRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return weddingDetailsService.save(user.id(), request);
    }
}
