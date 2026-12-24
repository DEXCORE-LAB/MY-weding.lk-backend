package com.startmywedding.modules.gallery.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.gallery.dto.request.RejectGalleryPostRequest;
import com.startmywedding.modules.gallery.dto.response.AdminGallerySubmissionResponse;
import com.startmywedding.modules.gallery.dto.response.AdminGallerySubmissionSummaryResponse;
import com.startmywedding.modules.gallery.entity.GalleryVersionStatus;
import com.startmywedding.modules.gallery.service.GalleryReviewService;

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

/**
 * Admin review of gallery posts (SMW-137). ADMIN only: SecurityConfig guards /api/v1/admin/**.
 */
@Tag(name = "Admin: gallery", description = "Approve or reject gallery posts and edits (ADMIN only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not an admin",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/admin/gallery/submissions")
public class GalleryAdminController {

    private final GalleryReviewService reviewService;

    public GalleryAdminController(GalleryReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @Operation(summary = "Submissions, newest first")
    @ApiResponse(responseCode = "200", description = "One page of submissions")
    @ApiResponse(responseCode = "400", description = "Unknown status, or page or size out of range",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public PageResponse<AdminGallerySubmissionSummaryResponse> list(
            @Parameter(description = "PENDING, APPROVED or REJECTED; leave it out for all")
            @RequestParam(name = "status", required = false) GalleryVersionStatus status,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size) {
        return reviewService.list(status, page, size);
    }

    @Operation(summary = "One submission, with the public version to compare")
    @ApiResponse(responseCode = "200", description = "The submission")
    @ApiResponse(responseCode = "404", description = "Unknown, or the couple edited or deleted the post",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public AdminGallerySubmissionResponse get(@PathVariable("id") Long id) {
        return reviewService.get(id);
    }

    @Operation(summary = "Approve: it becomes public and replaces the version that was public")
    @ApiResponse(responseCode = "200", description = "Approved")
    @ApiResponse(responseCode = "404", description = "Unknown, or the couple edited or deleted the post",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "GALLERY_ALREADY_REVIEWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{id}/approve")
    public AdminGallerySubmissionResponse approve(@PathVariable("id") Long id,
            @AuthenticationPrincipal AuthenticatedUser admin) {
        return reviewService.approve(admin.id(), id);
    }

    @Operation(summary = "Reject with a reason for the couple; the public version stays")
    @ApiResponse(responseCode = "200", description = "Rejected")
    @ApiResponse(responseCode = "400", description = "fieldErrors: reason",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Unknown, or the couple edited or deleted the post",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "GALLERY_ALREADY_REVIEWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping("/{id}/reject")
    public AdminGallerySubmissionResponse reject(@PathVariable("id") Long id,
            @Valid @RequestBody RejectGalleryPostRequest request,
            @AuthenticationPrincipal AuthenticatedUser admin) {
        return reviewService.reject(admin.id(), id, request.reason());
    }
}
