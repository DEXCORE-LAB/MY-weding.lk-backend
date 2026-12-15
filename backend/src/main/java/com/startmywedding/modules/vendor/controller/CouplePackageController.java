package com.startmywedding.modules.vendor.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.vendor.dto.response.PackageWithVendorResponse;
import com.startmywedding.modules.vendor.service.PackageQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Private packages made for the logged-in couple (SMW-109). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 */
@Tag(name = "Couple: packages", description = "Private packages made for the logged-in couple (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/v1/couple/packages")
public class CouplePackageController {

    private final PackageQueryService packageQueryService;

    public CouplePackageController(PackageQueryService packageQueryService) {
        this.packageQueryService = packageQueryService;
    }

    @Operation(summary = "My private packages",
            description = "Only published ones from approved vendors, oldest first.")
    @ApiResponse(responseCode = "200", description = "My private packages, can be empty")
    @ApiResponse(responseCode = "401", description = "Not logged in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Not a couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public List<PackageWithVendorResponse> listPrivate(@AuthenticationPrincipal AuthenticatedUser user) {
        return packageQueryService.listPrivate(user.id());
    }
}
