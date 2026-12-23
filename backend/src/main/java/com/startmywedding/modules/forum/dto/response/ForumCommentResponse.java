package com.startmywedding.modules.forum.dto.response;

import java.time.Instant;

import com.startmywedding.modules.forum.document.ForumAuthorRole;

// One comment of GET /forum/posts/{id}/comments
public record ForumCommentResponse(
        String id,
        String body,
        String authorName,
        ForumAuthorRole authorRole,
        Instant createdAt,
        // True when the caller wrote it; false when logged out
        boolean mine) {
}
