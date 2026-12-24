package com.startmywedding.modules.forum.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import com.startmywedding.modules.forum.document.ForumPost;

// search() comes from ForumPostRepositoryCustom
public interface ForumPostRepository extends MongoRepository<ForumPost, String>, ForumPostRepositoryCustom {

    // Sort comes from the Pageable (newest first in the service)
    Page<ForumPost> findByAuthorId(Long authorId, Pageable pageable);
}
