package com.startmywedding.modules.gallery.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.gallery.dto.response.GalleryPostDetailResponse;
import com.startmywedding.modules.gallery.dto.response.GalleryPostSummaryResponse;
import com.startmywedding.modules.gallery.service.GalleryQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * The public gallery (SMW-137). Everyone can GET /api/v1/gallery/**, so only approved content goes here.
 */
@Tag(name = "Gallery", description = "Public wedding gallery, approved posts only")
@RestController
@RequestMapping("/api/v1/gallery/posts")
public class GalleryController {

    private final GalleryQueryService queryService;

    public GalleryController(GalleryQueryService queryService) {
        this.queryService = queryService;
    }

    @Operation(summary = "Approved posts, latest approval first")
    @ApiResponse(responseCode = "200", description = "One page of posts")
    @ApiResponse(responseCode = "400", description = "page or size out of range",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public PageResponse<GalleryPostSummaryResponse> list(
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "12") @Min(1) @Max(50) int size) {
        return queryService.list(page, size);
    }

    @Operation(summary = "One approved post with its story and photos")
    @ApiResponse(responseCode = "200", description = "The post")
    @ApiResponse(responseCode = "404", description = "Unknown, deleted or not approved",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public GalleryPostDetailResponse get(@PathVariable("id") Long id) {
        return queryService.get(id);
    }
}
