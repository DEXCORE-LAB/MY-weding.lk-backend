package com.startmywedding.modules.vendor.controller;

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
import com.startmywedding.modules.vendor.dto.request.PackageCreateRequest;
import com.startmywedding.modules.vendor.dto.request.PackageUpdateRequest;
import com.startmywedding.modules.vendor.dto.response.VendorPackageResponse;
import com.startmywedding.modules.vendor.service.VendorPackageService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * The logged-in vendor's own packages (SMW-109). SecurityConfig lets only VENDOR into /api/v1/vendor/**;
 * the service also needs the vendor to be APPROVED. No @Valid: the service validates after that check.
 */
@Tag(name = "Vendor: packages", description = "The logged-in vendor's own packages (approved VENDOR only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a vendor, or code VENDOR_NOT_APPROVED",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/vendor/packages")
public class VendorPackageController {

    private final VendorPackageService packageService;

    public VendorPackageController(VendorPackageService packageService) {
        this.packageService = packageService;
    }

    @Operation(summary = "My packages, by display order then id",
            description = "Public and private, every status. Deleted packages are not listed.")
    @ApiResponse(responseCode = "200", description = "All my packages")
    @GetMapping
    public List<VendorPackageResponse> list(@AuthenticationPrincipal AuthenticatedUser user) {
        return packageService.list(user.id());
    }

    @Operation(summary = "One of my packages")
    @ApiResponse(responseCode = "200", description = "The package")
    @ApiResponse(responseCode = "404", description = "Package not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public VendorPackageResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        return packageService.get(user.id(), id);
    }

    @Operation(summary = "Create a package (starts as DRAFT)",
            description = "PRIVATE needs coupleUserId (an active couple); PUBLIC must not have one. "
                    + "attributes are the category fields from /categories, values as text. "
                    + "Public packages are limited to 3 (drafts and unpublished count, private ones don't).")
    @ApiResponse(responseCode = "201", description = "Package created")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code PACKAGE_LIMIT_REACHED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VendorPackageResponse create(@RequestBody PackageCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return packageService.create(user.id(), request);
    }

    @Operation(summary = "Edit a package",
            description = "Replaces the fields and all category values; visibility and couple can't change. "
                    + "A published or unpublished public package can be edited 2 times per calendar month "
                    + "(Asia/Colombo); drafts and private packages don't count.")
    @ApiResponse(responseCode = "200", description = "Package updated")
    @ApiResponse(responseCode = "400",
            description = "fieldErrors, or code PACKAGE_LOCKED or PACKAGE_EDIT_LIMIT_REACHED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Package not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{id}")
    public VendorPackageResponse update(@PathVariable("id") Long id, @RequestBody PackageUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return packageService.update(user.id(), id, request);
    }

    @Operation(summary = "Delete a package", description = "Soft delete. Not while it has a confirmed booking.")
    @ApiResponse(responseCode = "204", description = "Package deleted")
    @ApiResponse(responseCode = "400", description = "code PACKAGE_LOCKED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Package not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        packageService.delete(user.id(), id);
    }

    @Operation(summary = "Publish a package", description = "Doesn't count as an edit. Already published: no change.")
    @ApiResponse(responseCode = "200", description = "Package is published")
    @ApiResponse(responseCode = "404", description = "Package not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{id}/publish")
    public VendorPackageResponse publish(@PathVariable("id") Long id,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return packageService.publish(user.id(), id);
    }

    @Operation(summary = "Unpublish a package",
            description = "Doesn't count as an edit. A draft stays a draft; already unpublished: no change.")
    @ApiResponse(responseCode = "200", description = "Package is unpublished (or still a draft)")
    @ApiResponse(responseCode = "404", description = "Package not found (also another vendor's)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{id}/unpublish")
    public VendorPackageResponse unpublish(@PathVariable("id") Long id,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return packageService.unpublish(user.id(), id);
    }
}
