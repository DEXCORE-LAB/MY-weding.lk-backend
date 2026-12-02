package com.startmywedding.modules.forum.document;

import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import com.startmywedding.common.entity.BaseDocument;

import lombok.Getter;
import lombok.Setter;

// A reply to a post; author name and role are copied in, like on ForumPost
@Getter
@Setter
@Document(collection = "forum_comments")
// A post's comments, oldest first
@CompoundIndex(name = "post_created_idx", def = "{'postId': 1, 'createdAt': 1}")
public class ForumComment extends BaseDocument {

    // ForumPost id
    private String postId;

    // Plain text
    private String body;

    // MySQL user id, not a relation
    private Long authorId;

    private String authorName;

    private ForumAuthorRole authorRole;
}
