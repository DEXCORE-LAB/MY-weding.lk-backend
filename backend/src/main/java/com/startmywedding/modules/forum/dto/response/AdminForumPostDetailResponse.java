package com.startmywedding.modules.forum.dto.response;

import java.time.Instant;

import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;

import io.swagger.v3.oas.annotations.media.Schema;

// GET /admin/forum/posts/{id}: the summary, with the full body instead of the excerpt
public record AdminForumPostDetailResponse(
        String id,
        String title,
        String body,
        ForumCategory category,
        String authorName,
        ForumAuthorRole authorRole,
        int replyCount,
        int voteScore,
        Instant createdAt,
        @Schema(description = "Null when the post is visible", nullable = true)
        ForumHiddenInfo hidden) {
}
