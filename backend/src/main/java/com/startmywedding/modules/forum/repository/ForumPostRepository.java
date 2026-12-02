package com.startmywedding.modules.forum.repository;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.startmywedding.modules.forum.document.ForumPost;

// search() comes from ForumPostRepositoryCustom
public interface ForumPostRepository extends MongoRepository<ForumPost, String>, ForumPostRepositoryCustom {
}
