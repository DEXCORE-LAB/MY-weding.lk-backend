package com.startmywedding.modules.forum.document;

import java.time.Instant;

import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import com.startmywedding.common.entity.BaseDocument;

import lombok.Getter;
import lombok.Setter;

// Author name and role are copied in, so listing posts needs no MySQL lookup
@Getter
@Setter
@Document(collection = "forum_posts")
@CompoundIndexes({
        // List filtered by category, newest first
        @CompoundIndex(name = "category_created_idx", def = "{'category': 1, 'createdAt': -1}"),
        // All categories, newest first (createdAt lives in BaseDocument)
        @CompoundIndex(name = "created_idx", def = "{'createdAt': -1}"),
        // One author's posts, newest first (My posts)
        @CompoundIndex(name = "author_created_idx", def = "{'authorId': 1, 'createdAt': -1}")
})
public class ForumPost extends BaseDocument {

    private String title;

    // Plain text
    private String body;

    private ForumCategory category;

    // MySQL user id, not a relation
    private Long authorId;

    private String authorName;

    private ForumAuthorRole authorRole;

    // Kept in step with forum_comments when comments are added or deleted
    private int replyCount;

    // Upvotes minus downvotes
    private int voteScore;

    // Hidden by an admin (SMW-140). Null = visible, also for older posts without these fields
    private Instant hiddenAt;
    // The admin's MySQL user id
    private Long hiddenById;
    // For admins only, never sent to the author
    private String hiddenReason;

    public boolean isHidden() {
        return hiddenAt != null;
    }
}
