package com.startmywedding.modules.forum.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// POST /forum/posts/{id}/comments
public record CreateForumCommentRequest(
        @NotBlank(message = "Reply is required")
        @Size(max = 2000, message = "Reply must be at most 2000 characters")
        String body) {
}
