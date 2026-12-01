package com.startmywedding.modules.forum.repository;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.startmywedding.modules.forum.document.ForumPost;

public interface ForumPostRepository extends MongoRepository<ForumPost, String> {
}
