package com.startmywedding.modules.forum.dto.response;

import java.time.Instant;

import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;

// GET /forum/posts/{id}: same as the summary, with the full body instead of the excerpt
public record ForumPostDetailResponse(
        String id,
        String title,
        String body,
        ForumCategory category,
        String authorName,
        ForumAuthorRole authorRole,
        int replyCount,
        int voteScore,
        Instant createdAt,
        // The caller's vote (1 or -1); null when logged out or not voted
        Integer myVote,
        // True when the caller wrote it; false when logged out
        boolean mine,
        // Hidden by an admin; only the author ever sees true
        boolean hidden) {
}
