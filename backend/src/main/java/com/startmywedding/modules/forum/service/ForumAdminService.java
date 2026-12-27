package com.startmywedding.modules.forum.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.document.ForumPostVisibility;
import com.startmywedding.modules.forum.dto.response.AdminForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.AdminForumPostSummaryResponse;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.mapper.ForumMapper;
import com.startmywedding.modules.user.dto.UserSummary;
import com.startmywedding.modules.user.service.UserService;

/**
 * Forum moderation (SMW-140). It has no role check of its own: only call it from /api/v1/admin/** endpoints.
 * Logs have ids only, never the reason.
 */
@Service
public class ForumAdminService {

    private static final Logger log = LoggerFactory.getLogger(ForumAdminService.class);

    private final ForumQueryService queryService;
    private final ForumWriteService writeService;
    private final MongoTemplate mongoTemplate;
    private final UserService userService;

    public ForumAdminService(ForumQueryService queryService, ForumWriteService writeService,
            MongoTemplate mongoTemplate, UserService userService) {
        this.queryService = queryService;
        this.writeService = writeService;
        this.mongoTemplate = mongoTemplate;
        this.userService = userService;
    }

    // A null visibility means visible and hidden
    public PageResponse<AdminForumPostSummaryResponse> list(ForumPostVisibility visibility, ForumCategory category,
            String q, int page, int size) {
        Page<ForumPost> posts = queryService.findPosts(category, q, visibility, page, size);
        Map<Long, UserSummary> admins = admins(posts.getContent());
        return PageResponse.from(posts.map(post -> ForumMapper.toAdminSummary(post, adminName(post, admins))));
    }

    public AdminForumPostDetailResponse get(String id) {
        return detail(queryService.findPost(id));
    }

    public PageResponse<ForumCommentResponse> listComments(String postId, int page, int size) {
        queryService.findPost(postId);
        return queryService.commentPage(postId, page, size, null);
    }

    public AdminForumPostDetailResponse hide(Long adminId, String id, String reason) {
        // Only one admin can hide it, so the first reason is never overwritten
        Update update = new Update().set("hiddenAt", Instant.now()).set("hiddenById", adminId)
                .set("hiddenReason", reason.strip());
        ForumPost hidden = change(visibleById(id), update);
        if (hidden == null) {
            // 404 if it doesn't exist
            queryService.findPost(id);
            throw new DuplicateResourceException(ForumErrorCodes.POST_ALREADY_HIDDEN_MESSAGE,
                    ForumErrorCodes.FORUM_POST_ALREADY_HIDDEN);
        }
        log.info("Forum post {} hidden by admin {}", id, adminId);
        return detail(hidden);
    }

    // Showing a visible post changes nothing
    public AdminForumPostDetailResponse show(Long adminId, String id) {
        queryService.findPost(id);
        ForumPost shown = change(byId(id), new Update().unset("hiddenAt").unset("hiddenById").unset("hiddenReason"));
        if (shown == null) {
            throw new ResourceNotFoundException(ForumQueryService.POST_NOT_FOUND);
        }
        log.info("Forum post {} shown again by admin {}", id, adminId);
        return detail(shown);
    }

    public void removePost(Long adminId, String id) {
        queryService.findPost(id);
        writeService.removePost(id, adminId);
    }

    public void removeComment(Long adminId, String id) {
        queryService.findComment(id);
        writeService.removeComment(id, adminId);
    }

    private ForumPost change(Query query, Update update) {
        return mongoTemplate.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true),
                ForumPost.class);
    }

    private AdminForumPostDetailResponse detail(ForumPost post) {
        return ForumMapper.toAdminDetail(post, adminName(post, admins(List.of(post))));
    }

    // One query for the whole page
    private Map<Long, UserSummary> admins(List<ForumPost> posts) {
        List<Long> ids = posts.stream().map(ForumPost::getHiddenById).filter(Objects::nonNull).distinct().toList();
        return ids.isEmpty() ? Map.of() : userService.findSummaries(ids);
    }

    private static String adminName(ForumPost post, Map<Long, UserSummary> admins) {
        UserSummary admin = post.getHiddenById() == null ? null : admins.get(post.getHiddenById());
        return admin == null ? null : admin.fullName();
    }

    private static Query byId(String id) {
        return Query.query(Criteria.where("id").is(id));
    }

    private static Query visibleById(String id) {
        return byId(id).addCriteria(Criteria.where("hiddenAt").is(null));
    }
}
