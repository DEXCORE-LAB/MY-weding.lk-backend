package com.startmywedding.modules.vendor.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.vendor.dto.response.VendorMeResponse;
import com.startmywedding.modules.vendor.service.VendorQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * The logged-in vendor's own short profile (SMW-110). SecurityConfig lets only VENDOR into
 * /api/v1/vendor/**; the service also needs the vendor to be APPROVED.
 */
@Tag(name = "Vendor: profile", description = "The logged-in vendor's own profile (approved VENDOR only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/v1/vendor/me")
public class VendorMeController {

    private final VendorQueryService queryService;

    public VendorMeController(VendorQueryService queryService) {
        this.queryService = queryService;
    }

    @Operation(summary = "My vendor profile with its category",
            description = "Works without any packages. The category is returned even if it was made inactive.")
    @ApiResponse(responseCode = "200", description = "My vendor profile")
    @ApiResponse(responseCode = "401", description = "Not logged in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Not a vendor, or code VENDOR_NOT_APPROVED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public VendorMeResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
        return queryService.getMine(user.id());
    }
}
