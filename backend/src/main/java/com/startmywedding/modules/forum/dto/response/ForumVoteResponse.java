package com.startmywedding.modules.forum.dto.response;

// PUT /forum/posts/{id}/vote: the post's new score and the caller's vote
public record ForumVoteResponse(int score, Integer myVote) {
}
