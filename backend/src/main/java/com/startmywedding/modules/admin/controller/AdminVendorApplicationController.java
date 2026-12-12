package com.startmywedding.modules.admin.controller;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.storage.StoredDocument;
import com.startmywedding.modules.vendor.dto.response.ApplicationDetailResponse;
import com.startmywedding.modules.vendor.dto.response.ApplicationSummaryResponse;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.service.VendorApplicationReviewService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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

    // Spring opens, streams and closes the file. Spring Security adds X-Content-Type-Options: nosniff.
    @Operation(summary = "The proof PDF, shown inline. 404 if the application has none")
    @GetMapping("/{id}/proof")
    public ResponseEntity<Resource> proof(@PathVariable("id") Long id) {
        StoredDocument proof = reviewService.loadProof(id);
        // Our own name: the original file name is user input
        ContentDisposition disposition = ContentDisposition.inline()
                .filename("vendor-application-" + id + "-proof.pdf").build();
        return ResponseEntity.ok()
                // Only PDFs are accepted on upload
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(proof.size())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(proof.content());
    }

    // Always JSON: with Accept: application/pdf (Swagger UI) the global handler can't write it, giving a 500
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body(ErrorResponse.of(HttpStatus.NOT_FOUND, ex.getMessage(), request.getRequestURI()));
    }
}
