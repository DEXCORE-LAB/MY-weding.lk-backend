package com.startmywedding.modules.forum.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// PUT /forum/posts/{id}; same limits as creating, the category can't be changed
public record UpdateForumPostRequest(
        @NotBlank(message = "Title is required")
        @Size(min = 5, max = 150, message = "Title must be 5 to 150 characters")
        String title,

        @NotBlank(message = "Body is required")
        @Size(min = 10, max = 5000, message = "Body must be 10 to 5000 characters")
        String body) {
}
