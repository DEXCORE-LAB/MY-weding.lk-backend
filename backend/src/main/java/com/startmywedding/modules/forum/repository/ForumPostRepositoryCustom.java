package com.startmywedding.modules.forum.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumPost;

// Queries Spring can't derive from a method name; built in ForumPostRepositoryImpl
public interface ForumPostRepositoryCustom {

    // category and search are optional (null = no filter); search is plain text, not a regex
    Page<ForumPost> search(ForumCategory category, String search, Pageable pageable);
}
