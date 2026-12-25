package com.startmywedding.modules.forum.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// POST /admin/forum/posts/{id}/hide
public record HideForumPostRequest(
        @Schema(description = "Only admins see it. Up to 200 characters", example = "Advertising")
        @NotBlank(message = "Reason is required")
        @Size(max = 200, message = "Reason must be at most 200 characters")
        String reason) {
}
