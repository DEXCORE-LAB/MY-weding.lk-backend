package com.startmywedding.modules.forum.service;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.document.ForumVote;
import com.startmywedding.modules.forum.dto.request.CreateForumCommentRequest;
import com.startmywedding.modules.forum.dto.request.CreateForumPostRequest;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumVoteResponse;
import com.startmywedding.modules.forum.mapper.ForumMapper;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.service.UserService;

// Posting, replying and voting. Mongo only, so no @Transactional; counters use atomic $inc
@Service
public class ForumWriteService {

    private static final Logger log = LoggerFactory.getLogger(ForumWriteService.class);

    public static final String WRITERS_ONLY = "Only couples and vendors can post in the forum";
    public static final String CATEGORY_NOT_ALLOWED = "You can't start a discussion in this category yet";
    public static final String BAD_VOTE = "Vote value must be 1 or -1";

    // Same for couples and vendors (matches forumPermissions.ts). Vendor reviews need a paid advance,
    // and payments don't exist yet, so nobody can start one for now. Replies are allowed everywhere.
    static final Set<ForumCategory> POSTABLE_CATEGORIES = EnumSet.of(
            ForumCategory.COUPLE_DISCUSSIONS, ForumCategory.VENDOR_DISCUSSIONS, ForumCategory.COMMON_QUERIES);

    private final ForumQueryService queryService;
    private final ForumPostRepository postRepository;
    private final ForumCommentRepository commentRepository;
    private final MongoTemplate mongoTemplate;
    private final UserService userService;
    private final ForumAuthorNames authorNames;

    public ForumWriteService(ForumQueryService queryService, ForumPostRepository postRepository,
            ForumCommentRepository commentRepository, MongoTemplate mongoTemplate, UserService userService,
            ForumAuthorNames authorNames) {
        this.queryService = queryService;
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.mongoTemplate = mongoTemplate;
        this.userService = userService;
        this.authorNames = authorNames;
    }

    public ForumPostDetailResponse createPost(AuthenticatedUser user, CreateForumPostRequest request) {
        ForumAuthorRole role = writerRole(user);
        if (!POSTABLE_CATEGORIES.contains(request.category())) {
            throw new BadRequestException(CATEGORY_NOT_ALLOWED);
        }
        String title = request.title().strip();
        String body = request.body().strip();
        // @Size counts spaces, so check again after trimming
        if (title.length() < 5) {
            throw new BadRequestException("Title must be 5 to 150 characters");
        }
        if (body.length() < 10) {
            throw new BadRequestException("Body must be 10 to 5000 characters");
        }

        ForumPost post = new ForumPost();
        post.setTitle(title);
        post.setBody(body);
        post.setCategory(request.category());
        post.setAuthorId(user.id());
        post.setAuthorName(authorName(user));
        post.setAuthorRole(role);
        ForumPost saved = postRepository.save(post);
        log.info("Forum post {} created by user {}", saved.getId(), user.id());
        return ForumMapper.toDetail(saved, null);
    }

    public ForumCommentResponse addComment(AuthenticatedUser user, String postId, CreateForumCommentRequest request) {
        ForumAuthorRole role = writerRole(user);
        queryService.findPost(postId);

        ForumComment comment = new ForumComment();
        comment.setPostId(postId);
        comment.setBody(request.body().strip());
        comment.setAuthorId(user.id());
        comment.setAuthorName(authorName(user));
        comment.setAuthorRole(role);
        ForumComment saved = commentRepository.save(comment);
        mongoTemplate.updateFirst(byId(postId), new Update().inc("replyCount", 1), ForumPost.class);
        log.info("Forum comment {} added to post {} by user {}", saved.getId(), postId, user.id());
        return ForumMapper.toComment(saved);
    }

    // One vote per user per post; a new value replaces the old one
    public ForumVoteResponse vote(AuthenticatedUser user, String postId, int value) {
        writerRole(user);
        if (value != 1 && value != -1) {
            throw new BadRequestException(BAD_VOTE);
        }
        queryService.findPost(postId);

        int oldValue = upsertVote(postId, user.id(), value);
        int score = addToScore(postId, value - oldValue);
        log.info("Forum vote on post {} by user {}", postId, user.id());
        return new ForumVoteResponse(score, value);
    }

    // No vote is fine (still 204)
    public void removeVote(AuthenticatedUser user, String postId) {
        writerRole(user);
        queryService.findPost(postId);

        ForumVote removed = mongoTemplate.findAndRemove(voteQuery(postId, user.id()), ForumVote.class);
        if (removed != null) {
            addToScore(postId, -removed.getValue());
            log.info("Forum vote on post {} removed by user {}", postId, user.id());
        }
    }

    // Returns the previous value (0 = no vote before), read and written in one step
    private int upsertVote(String postId, Long userId, int value) {
        Instant now = Instant.now();
        Update update = new Update().set("value", value).set("updatedAt", now).setOnInsert("createdAt", now);
        FindAndModifyOptions options = FindAndModifyOptions.options().upsert(true).returnNew(false);
        Query query = voteQuery(postId, userId);
        try {
            return valueOf(mongoTemplate.findAndModify(query, update, options, ForumVote.class));
        } catch (DuplicateKeyException e) {
            // Double click: the other request inserted first, so this one is a replace
            return valueOf(mongoTemplate.findAndModify(query, update, options, ForumVote.class));
        }
    }

    private int addToScore(String postId, int delta) {
        ForumPost post = mongoTemplate.findAndModify(byId(postId), new Update().inc("voteScore", delta),
                FindAndModifyOptions.options().returnNew(true), ForumPost.class);
        if (post == null) {
            throw new ResourceNotFoundException(ForumQueryService.POST_NOT_FOUND);
        }
        return post.getVoteScore();
    }

    // Admins (and any future role) can't write
    private static ForumAuthorRole writerRole(AuthenticatedUser user) {
        return switch (user.role()) {
            case COUPLE -> ForumAuthorRole.COUPLE;
            case VENDOR -> ForumAuthorRole.VENDOR;
            default -> throw new ForbiddenException(WRITERS_ONLY);
        };
    }

    private String authorName(AuthenticatedUser user) {
        UserAccount account = userService.findAccountById(user.id())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return authorNames.resolve(account).name();
    }

    private static int valueOf(ForumVote vote) {
        return vote == null ? 0 : vote.getValue();
    }

    private static Query voteQuery(String postId, Long userId) {
        return Query.query(Criteria.where("postId").is(postId).and("userId").is(userId));
    }

    private static Query byId(String postId) {
        return Query.query(Criteria.where("id").is(postId));
    }
}
