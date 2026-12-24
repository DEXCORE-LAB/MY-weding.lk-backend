package com.startmywedding.modules.forum.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.forum.dto.response.ForumPostSummaryResponse;
import com.startmywedding.modules.forum.service.ForumQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// Not under /api/v1/forum: GETs there are public, this one needs a login. Admins can't post, so 403
@Tag(name = "Forum", description = "Forum posts, comments and votes")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@PreAuthorize("hasAnyRole('COUPLE', 'VENDOR')")
@RestController
@RequestMapping("/api/v1/me/forum/posts")
public class MyForumPostController {

    private final ForumQueryService forumQueryService;

    public MyForumPostController(ForumQueryService forumQueryService) {
        this.forumQueryService = forumQueryService;
    }

    // The author is always the logged-in user, never a parameter
    @Operation(summary = "My forum posts, newest first", description = "Couples and vendors only.")
    @GetMapping
    public PageResponse<ForumPostSummaryResponse> listMyPosts(
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "10") @Min(1) @Max(50) int size,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return forumQueryService.listMyPosts(user.id(), page, size);
    }
}
