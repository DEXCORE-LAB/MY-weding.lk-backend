package com.startmywedding.modules.forum.document;

import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import com.startmywedding.common.entity.BaseDocument;

import lombok.Getter;
import lombok.Setter;

// One user's vote on one post; ForumPost.voteScore is the running total
@Getter
@Setter
@Document(collection = "forum_votes")
// One vote per user per post
@CompoundIndex(name = "post_user_idx", def = "{'postId': 1, 'userId': 1}", unique = true)
public class ForumVote extends BaseDocument {

    // ForumPost id
    private String postId;

    // MySQL user id, not a relation
    private Long userId;

    // +1 or -1
    private int value;
}
