package com.startmywedding.modules.forum.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import com.startmywedding.modules.forum.document.ForumComment;

public interface ForumCommentRepository extends MongoRepository<ForumComment, String> {

    // Sort comes from the Pageable (oldest first in the service)
    Page<ForumComment> findByPostId(String postId, Pageable pageable);

    // When the post is deleted
    long deleteByPostId(String postId);
}
