package com.startmywedding.modules.forum.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// PUT /forum/comments/{id}
public record UpdateForumCommentRequest(
        @NotBlank(message = "Reply is required")
        @Size(max = 2000, message = "Reply must be at most 2000 characters")
        String body) {
}
