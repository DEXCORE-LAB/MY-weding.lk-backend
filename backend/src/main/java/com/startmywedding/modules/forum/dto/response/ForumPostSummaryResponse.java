package com.startmywedding.modules.forum.dto.response;

import java.time.Instant;

import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;

// One row of GET /forum/posts; field names are the frontend contract (SMW-78)
public record ForumPostSummaryResponse(
        String id,
        String title,
        String excerpt,
        ForumCategory category,
        String authorName,
        ForumAuthorRole authorRole,
        int replyCount,
        int voteScore,
        Instant createdAt,
        // The caller's vote (1 or -1); null when logged out or not voted
        Integer myVote,
        // Hidden by an admin; only the author ever sees true
        boolean hidden) {
}
