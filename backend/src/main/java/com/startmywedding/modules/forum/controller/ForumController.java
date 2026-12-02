package com.startmywedding.modules.forum.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostSummaryResponse;
import com.startmywedding.modules.forum.service.ForumQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

// Public and read only (GET /api/v1/forum/** is in PublicEndpoints)
@Tag(name = "Forum", description = "Public forum posts and comments (read only)")
@RestController
@RequestMapping("/api/v1/forum/posts")
public class ForumController {

    private final ForumQueryService forumQueryService;

    public ForumController(ForumQueryService forumQueryService) {
        this.forumQueryService = forumQueryService;
    }

    // Spring checks the @Min/@Max/@Size params itself; failures become 400 with fieldErrors
    @Operation(summary = "Forum posts, newest first",
            description = "q searches title and body (case-insensitive, plain text, not a pattern).")
    @GetMapping
    public PageResponse<ForumPostSummaryResponse> listPosts(
            @Parameter(description = "Category code, e.g. VENDOR_REVIEWS")
            @RequestParam(name = "category", required = false) ForumCategory category,
            @Parameter(description = "Search text, up to 100 characters")
            @RequestParam(name = "q", required = false) @Size(max = 100) String q,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "10") @Min(1) @Max(50) int size) {
        return forumQueryService.listPosts(category, q, page, size);
    }

    @Operation(summary = "One forum post with its full text")
    @GetMapping("/{id}")
    public ForumPostDetailResponse getPost(@PathVariable("id") String id) {
        return forumQueryService.getPost(id);
    }

    @Operation(summary = "A post's comments, oldest first")
    @GetMapping("/{id}/comments")
    public PageResponse<ForumCommentResponse> listComments(
            @PathVariable("id") String id,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size) {
        return forumQueryService.listComments(id, page, size);
    }
}
