package com.startmywedding.modules.vendor.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.vendor.dto.response.PortfolioPhotoResponse;
import com.startmywedding.modules.vendor.service.VendorPortfolioService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * The logged-in vendor's portfolio (SMW-122). SecurityConfig lets only VENDOR into /api/v1/vendor/**;
 * the service also needs the vendor to be APPROVED. The vendor's own list is the public GET with its id.
 */
@Tag(name = "Vendor: portfolio", description = "The logged-in vendor's portfolio photos (approved VENDOR only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a vendor, or code VENDOR_NOT_APPROVED",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/vendor/portfolio")
public class VendorPortfolioController {

    private final VendorPortfolioService portfolioService;

    public VendorPortfolioController(VendorPortfolioService portfolioService) {
        this.portfolioService = portfolioService;
    }

    // The parts are optional here, so a missing file gets the storage's "File is empty" after the 403 check
    @Operation(summary = "Add a portfolio photo",
            description = "multipart/form-data with 'file' (JPEG, PNG or WebP, checked by content, up to 5MB) and an "
                    + "optional 'caption' (up to 100 characters; blank = no caption). At most 12 photos.")
    @ApiResponse(responseCode = "201", description = "The new photo")
    @ApiResponse(responseCode = "400", description = "No file, not an allowed image, over 5MB, caption too long "
            + "(fieldErrors), or code PORTFOLIO_LIMIT_REACHED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "413", description = "FILE_TOO_LARGE: over 10MB",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PortfolioPhotoResponse upload(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestPart(name = "file", required = false) MultipartFile file,
            @RequestParam(name = "caption", required = false) String caption) {
        return portfolioService.upload(user.id(), file, caption);
    }

    @Operation(summary = "Delete one of my portfolio photos",
            description = "The file is deleted after the photo is gone from the database.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "Not found, or another vendor's photo",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable("id") Long id) {
        portfolioService.delete(user.id(), id);
    }
}
