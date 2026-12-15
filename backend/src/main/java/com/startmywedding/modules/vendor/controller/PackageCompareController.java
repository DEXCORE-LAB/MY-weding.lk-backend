package com.startmywedding.modules.vendor.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.vendor.dto.response.PackageWithVendorResponse;
import com.startmywedding.modules.vendor.service.PackageQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Compare packages (SMW-109). Public through GET /api/v1/vendors/**; a couple's token also shows
 * the private packages made for them. "/packages" is an exact path, so it wins over /vendors/{id}.
 */
@Tag(name = "Vendors")
@RestController
@RequestMapping("/api/v1/vendors/packages")
public class PackageCompareController {

    private final PackageQueryService packageQueryService;

    public PackageCompareController(PackageQueryService packageQueryService) {
        this.packageQueryService = packageQueryService;
    }

    @Operation(summary = "Compare 1 to 4 packages",
            description = "No login needed. With a couple's token, private packages made for that couple work too. "
                    + "Returned in the order of ids. If any id can't be shown, the whole request is 404.")
    // Optional: only here so Swagger UI can send a token
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @ApiResponse(responseCode = "200", description = "The packages")
    @ApiResponse(responseCode = "400", description = "No ids, more than 4, or not numbers",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Package not found (any of them)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public List<PackageWithVendorResponse> compare(
            @Parameter(description = "Package ids, e.g. 3,8,12")
            @RequestParam(name = "ids") @Size(min = 1, max = 4) List<@NotNull Long> ids,
            @AuthenticationPrincipal AuthenticatedUser user) {
        // user is null without a valid token
        Long coupleUserId = user != null && user.role() == Role.COUPLE ? user.id() : null;
        return packageQueryService.compare(ids, coupleUserId);
    }
}
