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
import com.startmywedding.modules.forum.dto.request.UpdateForumCommentRequest;
import com.startmywedding.modules.forum.dto.request.UpdateForumPostRequest;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumVoteResponse;
import com.startmywedding.modules.forum.mapper.ForumMapper;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.forum.repository.ForumVoteRepository;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.service.UserService;

// Posting, replying, voting, and changing your own posts and comments.
// Mongo only, so no @Transactional; counters use atomic $inc
@Service
public class ForumWriteService {

    private static final Logger log = LoggerFactory.getLogger(ForumWriteService.class);

    public static final String WRITERS_ONLY = "Only couples and vendors can post in the forum";
    public static final String CATEGORY_NOT_ALLOWED = "You can't start a discussion in this category yet";
    public static final String BAD_VOTE = "Vote value must be 1 or -1";
    public static final String NOT_YOUR_POST = "You can only change your own posts";
    public static final String NOT_YOUR_COMMENT = "You can only change your own comments";

    // Same for couples and vendors (matches forumPermissions.ts). Vendor reviews need a paid advance,
    // and payments don't exist yet, so nobody can start one for now. Replies are allowed everywhere.
    static final Set<ForumCategory> POSTABLE_CATEGORIES = EnumSet.of(
            ForumCategory.COUPLE_DISCUSSIONS, ForumCategory.VENDOR_DISCUSSIONS, ForumCategory.COMMON_QUERIES);

    private final ForumQueryService queryService;
    private final ForumPostRepository postRepository;
    private final ForumCommentRepository commentRepository;
    private final ForumVoteRepository voteRepository;
    private final MongoTemplate mongoTemplate;
    private final UserService userService;
    private final ForumAuthorNames authorNames;

    public ForumWriteService(ForumQueryService queryService, ForumPostRepository postRepository,
            ForumCommentRepository commentRepository, ForumVoteRepository voteRepository,
            MongoTemplate mongoTemplate, UserService userService, ForumAuthorNames authorNames) {
        this.queryService = queryService;
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.voteRepository = voteRepository;
        this.mongoTemplate = mongoTemplate;
        this.userService = userService;
        this.authorNames = authorNames;
    }

    public ForumPostDetailResponse createPost(AuthenticatedUser user, CreateForumPostRequest request) {
        ForumAuthorRole role = writerRole(user);
        if (!POSTABLE_CATEGORIES.contains(request.category())) {
            throw new BadRequestException(CATEGORY_NOT_ALLOWED);
        }

        ForumPost post = new ForumPost();
        post.setTitle(cleanTitle(request.title()));
        post.setBody(cleanBody(request.body()));
        post.setCategory(request.category());
        post.setAuthorId(user.id());
        post.setAuthorName(authorName(user));
        post.setAuthorRole(role);
        ForumPost saved = postRepository.save(post);
        log.info("Forum post {} created by user {}", saved.getId(), user.id());
        return ForumMapper.toDetail(saved, null, user.id());
    }

    public ForumPostDetailResponse updatePost(AuthenticatedUser user, String id, UpdateForumPostRequest request) {
        writerRole(user);
        requireAuthor(user, queryService.findPostFor(id, user.id()).getAuthorId(), NOT_YOUR_POST);

        // hiddenAt isn't touched, so a hidden post stays hidden
        Update update = new Update().set("title", cleanTitle(request.title())).set("body", cleanBody(request.body()));
        ForumPost updated = edit(id, update, ForumPost.class);
        if (updated == null) {
            throw new ResourceNotFoundException(ForumQueryService.POST_NOT_FOUND);
        }
        log.info("Forum post {} edited by user {}", id, user.id());
        return queryService.toDetail(updated, user.id());
    }

    public void deletePost(AuthenticatedUser user, String id) {
        writerRole(user);
        requireAuthor(user, queryService.findPostFor(id, user.id()).getAuthorId(), NOT_YOUR_POST);
        removePost(id, user.id());
    }

    // Permanent; also used by ForumAdminService, so the caller checks who may do it.
    // The post goes first: a late reply or vote then finds no post and removes itself
    void removePost(String id, Long userId) {
        ForumPost removed = mongoTemplate.findAndRemove(byId(id), ForumPost.class);
        if (removed == null) {
            throw new ResourceNotFoundException(ForumQueryService.POST_NOT_FOUND);
        }
        long comments = commentRepository.deleteByPostId(id);
        long votes = voteRepository.deleteByPostId(id);
        log.info("Forum post {} deleted by user {} with {} comments and {} votes", id, userId, comments, votes);
    }

    public ForumCommentResponse addComment(AuthenticatedUser user, String postId, CreateForumCommentRequest request) {
        ForumAuthorRole role = writerRole(user);
        queryService.requireOpenPost(postId, user.id());

        ForumComment comment = new ForumComment();
        comment.setPostId(postId);
        comment.setBody(request.body().strip());
        comment.setAuthorId(user.id());
        comment.setAuthorName(authorName(user));
        comment.setAuthorRole(role);
        ForumComment saved = commentRepository.save(comment);
        long counted = mongoTemplate.updateFirst(byId(postId), new Update().inc("replyCount", 1), ForumPost.class)
                .getMatchedCount();
        if (counted == 0) {
            // The post was deleted while we replied, so don't leave the comment behind
            commentRepository.deleteById(saved.getId());
            throw new ResourceNotFoundException(ForumQueryService.POST_NOT_FOUND);
        }
        log.info("Forum comment {} added to post {} by user {}", saved.getId(), postId, user.id());
        return ForumMapper.toComment(saved, user.id());
    }

    public ForumCommentResponse updateComment(AuthenticatedUser user, String id, UpdateForumCommentRequest request) {
        writerRole(user);
        ForumComment comment = queryService.findComment(id);
        queryService.requireOpenPost(comment.getPostId(), user.id());
        requireAuthor(user, comment.getAuthorId(), NOT_YOUR_COMMENT);

        ForumComment updated = edit(id, new Update().set("body", request.body().strip()), ForumComment.class);
        if (updated == null) {
            throw new ResourceNotFoundException(ForumQueryService.COMMENT_NOT_FOUND);
        }
        log.info("Forum comment {} edited by user {}", id, user.id());
        return ForumMapper.toComment(updated, user.id());
    }

    public void deleteComment(AuthenticatedUser user, String id) {
        writerRole(user);
        requireAuthor(user, queryService.findComment(id).getAuthorId(), NOT_YOUR_COMMENT);
        removeComment(id, user.id());
    }

    // Permanent; also used by ForumAdminService, so the caller checks who may do it
    void removeComment(String id, Long userId) {
        // Only one request can remove it, so a double click lowers the count once
        ForumComment removed = mongoTemplate.findAndRemove(byId(id), ForumComment.class);
        if (removed == null) {
            throw new ResourceNotFoundException(ForumQueryService.COMMENT_NOT_FOUND);
        }
        mongoTemplate.updateFirst(byId(removed.getPostId()), new Update().inc("replyCount", -1), ForumPost.class);
        log.info("Forum comment {} deleted by user {}", id, userId);
    }

    // One vote per user per post; a new value replaces the old one
    public ForumVoteResponse vote(AuthenticatedUser user, String postId, int value) {
        writerRole(user);
        if (value != 1 && value != -1) {
            throw new BadRequestException(BAD_VOTE);
        }
        queryService.requireOpenPost(postId, user.id());

        int oldValue = upsertVote(postId, user.id(), value);
        int score = addToScore(postId, value - oldValue);
        log.info("Forum vote on post {} by user {}", postId, user.id());
        return new ForumVoteResponse(score, value);
    }

    // No vote is fine (still 204)
    public void removeVote(AuthenticatedUser user, String postId) {
        writerRole(user);
        queryService.requireOpenPost(postId, user.id());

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

    // By id only, hidden or not: when no post is found, all its votes are deleted
    private int addToScore(String postId, int delta) {
        ForumPost post = mongoTemplate.findAndModify(byId(postId), new Update().inc("voteScore", delta),
                FindAndModifyOptions.options().returnNew(true), ForumPost.class);
        if (post == null) {
            // The post was deleted while we voted, so don't leave the vote behind
            voteRepository.deleteByPostId(postId);
            throw new ResourceNotFoundException(ForumQueryService.POST_NOT_FOUND);
        }
        return post.getVoteScore();
    }

    // $set on the given fields only, so a vote or reply at the same moment isn't lost. Null = deleted meanwhile
    private <T> T edit(String id, Update update, Class<T> type) {
        return mongoTemplate.findAndModify(byId(id), update.set("updatedAt", Instant.now()),
                FindAndModifyOptions.options().returnNew(true), type);
    }

    private static void requireAuthor(AuthenticatedUser user, Long authorId, String message) {
        if (!user.id().equals(authorId)) {
            throw new ForbiddenException(message);
        }
    }

    // @Size counts spaces, so check again after trimming
    private static String cleanTitle(String title) {
        String clean = title.strip();
        if (clean.length() < 5) {
            throw new BadRequestException("Title must be 5 to 150 characters");
        }
        return clean;
    }

    private static String cleanBody(String body) {
        String clean = body.strip();
        if (clean.length() < 10) {
            throw new BadRequestException("Body must be 10 to 5000 characters");
        }
        return clean;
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

    private static Query byId(String id) {
        return Query.query(Criteria.where("id").is(id));
    }
}
