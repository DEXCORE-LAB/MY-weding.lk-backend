package com.startmywedding.modules.forum.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumPostVisibility;
import com.startmywedding.modules.forum.dto.request.HideForumPostRequest;
import com.startmywedding.modules.forum.dto.response.AdminForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.AdminForumPostSummaryResponse;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.service.ForumAdminService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

// ADMIN only: SecurityConfig guards /api/v1/admin/** (401 without a login, 403 for other roles)
@Tag(name = "Admin: forum", description = "Hide, show again and remove forum posts and comments (ADMIN only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/v1/admin/forum")
public class ForumAdminController {

    private final ForumAdminService adminService;

    public ForumAdminController(ForumAdminService adminService) {
        this.adminService = adminService;
    }

    @Operation(summary = "All posts, newest first, hidden ones too")
    @GetMapping("/posts")
    public PageResponse<AdminForumPostSummaryResponse> list(
            @Parameter(description = "VISIBLE or HIDDEN; leave it out for all")
            @RequestParam(name = "visibility", required = false) ForumPostVisibility visibility,
            @Parameter(description = "Category code, e.g. COMMON_QUERIES")
            @RequestParam(name = "category", required = false) ForumCategory category,
            @Parameter(description = "Search text, up to 100 characters")
            @RequestParam(name = "q", required = false) @Size(max = 100) String q,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size) {
        return adminService.list(visibility, category, q, page, size);
    }

    @Operation(summary = "One post with its full text, hidden or not")
    @GetMapping("/posts/{id}")
    public AdminForumPostDetailResponse get(@PathVariable("id") String id) {
        return adminService.get(id);
    }

    @Operation(summary = "A post's comments, oldest first, hidden or not")
    @GetMapping("/posts/{id}/comments")
    public PageResponse<ForumCommentResponse> listComments(@PathVariable("id") String id,
            @Parameter(description = "Zero-based page number")
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, 1 to 50")
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(50) int size) {
        return adminService.listComments(id, page, size);
    }

    @Operation(summary = "Hide a post from everyone but its author. 409 FORUM_POST_ALREADY_HIDDEN when already hidden")
    @PostMapping("/posts/{id}/hide")
    public AdminForumPostDetailResponse hide(@PathVariable("id") String id,
            @Valid @RequestBody HideForumPostRequest request, @AuthenticationPrincipal AuthenticatedUser admin) {
        return adminService.hide(admin.id(), id, request.reason());
    }

    @Operation(summary = "Show a hidden post again. Nothing changes if it's already visible")
    @PostMapping("/posts/{id}/show")
    public AdminForumPostDetailResponse show(@PathVariable("id") String id,
            @AuthenticationPrincipal AuthenticatedUser admin) {
        return adminService.show(admin.id(), id);
    }

    @Operation(summary = "Remove a post for good", description = "Its comments and votes go too.")
    @DeleteMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removePost(@PathVariable("id") String id, @AuthenticationPrincipal AuthenticatedUser admin) {
        adminService.removePost(admin.id(), id);
    }

    @Operation(summary = "Remove one comment for good")
    @DeleteMapping("/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeComment(@PathVariable("id") String id, @AuthenticationPrincipal AuthenticatedUser admin) {
        adminService.removeComment(admin.id(), id);
    }
}
