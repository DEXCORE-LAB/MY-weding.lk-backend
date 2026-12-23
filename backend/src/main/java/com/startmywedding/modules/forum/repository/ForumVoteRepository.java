package com.startmywedding.modules.forum.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.startmywedding.modules.forum.document.ForumVote;

public interface ForumVoteRepository extends MongoRepository<ForumVote, String> {

    Optional<ForumVote> findByPostIdAndUserId(String postId, Long userId);

    // The viewer's votes for one page of posts
    List<ForumVote> findByUserIdAndPostIdIn(Long userId, Collection<String> postIds);

    // When the post is deleted
    long deleteByPostId(String postId);
}
