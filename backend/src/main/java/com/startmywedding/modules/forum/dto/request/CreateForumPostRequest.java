package com.startmywedding.modules.forum.dto.request;

import com.startmywedding.modules.forum.document.ForumCategory;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// POST /forum/posts; which categories are allowed is checked in ForumWriteService
public record CreateForumPostRequest(
        @NotNull(message = "Category is required")
        ForumCategory category,

        @NotBlank(message = "Title is required")
        @Size(min = 5, max = 150, message = "Title must be 5 to 150 characters")
        String title,

        @NotBlank(message = "Body is required")
        @Size(min = 10, max = 5000, message = "Body must be 10 to 5000 characters")
        String body) {
}
