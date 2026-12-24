package com.startmywedding.modules.forum.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.document.ForumPostVisibility;

// Queries Spring can't derive from a method name; built in ForumPostRepositoryImpl
public interface ForumPostRepositoryCustom {

    // Every filter is optional (null = no filter); search is plain text, not a regex.
    // Public lists must pass VISIBLE
    Page<ForumPost> search(ForumCategory category, String search, ForumPostVisibility visibility, Pageable pageable);
}
