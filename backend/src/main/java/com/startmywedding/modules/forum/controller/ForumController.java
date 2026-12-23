package com.startmywedding.modules.forum.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.dto.request.CreateForumCommentRequest;
import com.startmywedding.modules.forum.dto.request.CreateForumPostRequest;
import com.startmywedding.modules.forum.dto.request.ForumVoteRequest;
import com.startmywedding.modules.forum.dto.request.UpdateForumPostRequest;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostSummaryResponse;
import com.startmywedding.modules.forum.dto.response.ForumVoteResponse;
import com.startmywedding.modules.forum.service.ForumQueryService;
import com.startmywedding.modules.forum.service.ForumWriteService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

// GETs are public (GET /api/v1/forum/** is in PublicEndpoints); writes need a login
@Tag(name = "Forum", description = "Forum posts, comments and votes")
@RestController
@RequestMapping("/api/v1/forum/posts")
public class ForumController {

    private final ForumQueryService forumQueryService;
    private final ForumWriteService forumWriteService;

    public ForumController(ForumQueryService forumQueryService, ForumWriteService forumWriteService) {
        this.forumQueryService = forumQueryService;
        this.forumWriteService = forumWriteService;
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
            @RequestParam(name = "size", defaultValue = "10") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return forumQueryService.listPosts(category, q, page, size, viewerId(user));
    }

    @Operation(summary = "One forum post with its full text")
    @GetMapping("/{id}")
    public ForumPostDetailResponse getPost(@PathVariable("id") String id,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return forumQueryService.getPost(id, viewerId(user));
    }

    @Operation(summary = "Start a discussion (couples and vendors)")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ForumPostDetailResponse createPost(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateForumPostRequest request) {
        return forumWriteService.createPost(user, request);
    }

    @Operation(summary = "Edit your own post", description = "Title and body only; the category stays the same.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @PutMapping("/{id}")
    public ForumPostDetailResponse updatePost(@PathVariable("id") String id,
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody UpdateForumPostRequest request) {
        return forumWriteService.updatePost(user, id, request);
    }

    @Operation(summary = "Delete your own post", description = "Permanent; its comments and votes go too.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePost(@PathVariable("id") String id, @AuthenticationPrincipal AuthenticatedUser user) {
        forumWriteService.deletePost(user, id);
    }

    @Operation(summary = "Reply to a post (couples and vendors)")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ForumCommentResponse addComment(@PathVariable("id") String id,
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateForumCommentRequest request) {
        return forumWriteService.addComment(user, id, request);
    }

    @Operation(summary = "Vote on a post: 1 or -1, replaces your earlier vote")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @PutMapping("/{id}/vote")
    public ForumVoteResponse vote(@PathVariable("id") String id,
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody ForumVoteRequest request) {
        return forumWriteService.vote(user, id, request.value());
    }

    @Operation(summary = "Remove your vote from a post")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @DeleteMapping("/{id}/vote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeVote(@PathVariable("id") String id, @AuthenticationPrincipal AuthenticatedUser user) {
        forumWriteService.removeVote(user, id);
    }

    // Logged out -> no myVote, and mine is false
    private static Long viewerId(AuthenticatedUser user) {
        return user == null ? null : user.id();
    }

    @Operation(summary = "A post's comments, oldest first")
    @GetMapping("/{id}/comments")
    public PageResponse<ForumCommentResponse> listComments(
            @PathVariable("id") String id,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return forumQueryService.listComments(id, page, size, viewerId(user));
    }
}
