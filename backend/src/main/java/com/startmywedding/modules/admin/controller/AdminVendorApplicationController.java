package com.startmywedding.modules.admin.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.vendor.dto.response.ApplicationDetailResponse;
import com.startmywedding.modules.vendor.dto.response.ApplicationSummaryResponse;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.service.VendorApplicationReviewService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// ADMIN only: SecurityConfig guards /api/v1/admin/** (401 without a login, 403 for other roles)
@Tag(name = "Admin: vendor applications", description = "Review vendor applications (ADMIN only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/v1/admin/vendor-applications")
public class AdminVendorApplicationController {

    private final VendorApplicationReviewService reviewService;

    public AdminVendorApplicationController(VendorApplicationReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @Operation(summary = "Vendor applications, newest first")
    @GetMapping
    public PageResponse<ApplicationSummaryResponse> list(
            @Parameter(description = "PENDING, APPROVED or REJECTED; leave it out for all")
            @RequestParam(name = "status", required = false) VendorApplicationStatus status,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size) {
        return reviewService.list(status, page, size);
    }

    @Operation(summary = "One application with the vendor's details and earlier applications")
    @GetMapping("/{id}")
    public ApplicationDetailResponse get(@PathVariable("id") Long id) {
        return reviewService.getDetail(id);
    }
}
