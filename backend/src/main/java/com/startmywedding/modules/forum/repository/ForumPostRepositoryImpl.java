package com.startmywedding.modules.forum.repository;

import java.util.List;
import java.util.regex.Pattern;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.support.PageableExecutionUtils;

import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.document.ForumPostVisibility;

// Spring finds this by its name (repository name + Impl) and adds it to ForumPostRepository
public class ForumPostRepositoryImpl implements ForumPostRepositoryCustom {

    private final MongoTemplate mongoTemplate;

    public ForumPostRepositoryImpl(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public Page<ForumPost> search(ForumCategory category, String search, ForumPostVisibility visibility,
            Pageable pageable) {
        Query query = new Query();
        if (category != null) {
            query.addCriteria(Criteria.where("category").is(category));
        }
        // "is null" also matches older posts that don't have the field
        if (visibility == ForumPostVisibility.VISIBLE) {
            query.addCriteria(Criteria.where("hiddenAt").is(null));
        } else if (visibility == ForumPostVisibility.HIDDEN) {
            query.addCriteria(Criteria.where("hiddenAt").ne(null));
        }
        if (search != null && !search.isBlank()) {
            // Pattern.quote makes every character literal, so user text can't act as a regex
            Pattern contains = Pattern.compile(Pattern.quote(search), Pattern.CASE_INSENSITIVE);
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("title").regex(contains),
                    Criteria.where("body").regex(contains)));
        }

        // Count before paging is added; skipped when the page alone tells the total
        Query countQuery = Query.of(query);
        List<ForumPost> content = mongoTemplate.find(query.with(pageable), ForumPost.class);
        return PageableExecutionUtils.getPage(content, pageable,
                () -> mongoTemplate.count(countQuery, ForumPost.class));
    }
}
