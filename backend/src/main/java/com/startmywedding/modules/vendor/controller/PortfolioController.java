package com.startmywedding.modules.vendor.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.modules.vendor.dto.response.PortfolioPhotoResponse;
import com.startmywedding.modules.vendor.service.VendorPortfolioService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Public portfolio of a vendor (SMW-122). Public through the existing GET /api/v1/vendors/** rule.
 */
@Tag(name = "Vendors", description = "Public vendor directory")
@RestController
public class PortfolioController {

    private final VendorPortfolioService portfolioService;

    public PortfolioController(VendorPortfolioService portfolioService) {
        this.portfolioService = portfolioService;
    }

    @Operation(summary = "A vendor's portfolio photos",
            description = "Upload order, at most 12. An empty list when the vendor has no photos. "
                    + "Each url expires (60 min on S3), so don't store it.")
    @ApiResponse(responseCode = "200", description = "The photos, oldest first")
    @ApiResponse(responseCode = "400", description = "The id isn't a number",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Vendor not found or not approved",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/api/v1/vendors/{id}/portfolio")
    public List<PortfolioPhotoResponse> list(@PathVariable("id") Long id) {
        return portfolioService.list(id);
    }
}
