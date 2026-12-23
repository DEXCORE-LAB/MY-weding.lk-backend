package com.startmywedding.modules.forum.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.forum.dto.request.UpdateForumCommentRequest;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.service.ForumWriteService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

// Changes to one comment by its own id; reading and adding comments is in ForumController
@Tag(name = "Forum", description = "Forum posts, comments and votes")
@RestController
@RequestMapping("/api/v1/forum/comments")
public class ForumCommentController {

    private final ForumWriteService forumWriteService;

    public ForumCommentController(ForumWriteService forumWriteService) {
        this.forumWriteService = forumWriteService;
    }

    @Operation(summary = "Edit your own comment")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @PutMapping("/{id}")
    public ForumCommentResponse updateComment(@PathVariable("id") String id,
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody UpdateForumCommentRequest request) {
        return forumWriteService.updateComment(user, id, request);
    }

    @Operation(summary = "Delete your own comment", description = "Permanent.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@PathVariable("id") String id, @AuthenticationPrincipal AuthenticatedUser user) {
        forumWriteService.deleteComment(user, id);
    }
}
