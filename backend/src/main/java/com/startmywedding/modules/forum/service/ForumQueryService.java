package com.startmywedding.modules.forum.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.document.ForumPostVisibility;
import com.startmywedding.modules.forum.document.ForumVote;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostSummaryResponse;
import com.startmywedding.modules.forum.mapper.ForumMapper;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.forum.repository.ForumVoteRepository;

// Public read side of the forum. Mongo only, so no @Transactional
@Service
public class ForumQueryService {

    public static final String POST_NOT_FOUND = "Forum post not found";
    public static final String COMMENT_NOT_FOUND = "Forum comment not found";

    // id breaks ties so paging is stable
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");
    private static final Sort OLDEST_FIRST = Sort.by(Sort.Direction.ASC, "createdAt", "id");

    private final ForumPostRepository postRepository;
    private final ForumCommentRepository commentRepository;
    private final ForumVoteRepository voteRepository;

    public ForumQueryService(ForumPostRepository postRepository, ForumCommentRepository commentRepository,
            ForumVoteRepository voteRepository) {
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.voteRepository = voteRepository;
    }

    public PageResponse<ForumPostSummaryResponse> listPosts(ForumCategory category, String q, int page, int size) {
        return listPosts(category, q, page, size, null);
    }

    // page/size limits and the q length are checked by the controller; viewerId null = logged out
    public PageResponse<ForumPostSummaryResponse> listPosts(ForumCategory category, String q, int page, int size,
            Long viewerId) {
        return toSummaries(findPosts(category, q, ForumPostVisibility.VISIBLE, page, size), viewerId);
    }

    // Newest first; null visibility = hidden posts too, so only for ForumAdminService
    Page<ForumPost> findPosts(ForumCategory category, String q, ForumPostVisibility visibility, int page, int size) {
        // ?q= with nothing (or only spaces) means no search
        String search = q == null || q.isBlank() ? null : q.strip();
        return postRepository.search(category, search, visibility, PageRequest.of(page, size, NEWEST_FIRST));
    }

    // The user's own posts only, every category, hidden ones too; no posts = an empty page
    public PageResponse<ForumPostSummaryResponse> listMyPosts(Long userId, int page, int size) {
        return toSummaries(postRepository.findByAuthorId(userId, PageRequest.of(page, size, NEWEST_FIRST)), userId);
    }

    private PageResponse<ForumPostSummaryResponse> toSummaries(Page<ForumPost> posts, Long viewerId) {
        Map<String, Integer> myVotes = myVotes(viewerId, posts.getContent());
        return PageResponse.from(posts.map(post -> ForumMapper.toSummary(post, myVotes.get(post.getId()))));
    }

    public ForumPostDetailResponse getPost(String id) {
        return getPost(id, null);
    }

    public ForumPostDetailResponse getPost(String id, Long viewerId) {
        return toDetail(findPostFor(id, viewerId), viewerId);
    }

    // Also used by ForumWriteService after an edit
    ForumPostDetailResponse toDetail(ForumPost post, Long viewerId) {
        Integer myVote = viewerId == null ? null
                : voteRepository.findByPostIdAndUserId(post.getId(), viewerId).map(ForumVote::getValue).orElse(null);
        return ForumMapper.toDetail(post, myVote, viewerId);
    }

    // One query for the whole page, not one per post
    private Map<String, Integer> myVotes(Long viewerId, List<ForumPost> posts) {
        if (viewerId == null || posts.isEmpty()) {
            return Map.of();
        }
        List<String> ids = posts.stream().map(ForumPost::getId).toList();
        return voteRepository.findByUserIdAndPostIdIn(viewerId, ids).stream()
                .collect(Collectors.toMap(ForumVote::getPostId, ForumVote::getValue, (a, b) -> a));
    }

    public PageResponse<ForumCommentResponse> listComments(String postId, int page, int size) {
        return listComments(postId, page, size, null);
    }

    // viewerId null = logged out
    public PageResponse<ForumCommentResponse> listComments(String postId, int page, int size, Long viewerId) {
        findPostFor(postId, viewerId);
        return commentPage(postId, page, size, viewerId);
    }

    // No check of the post: the caller does that
    PageResponse<ForumCommentResponse> commentPage(String postId, int page, int size, Long viewerId) {
        Page<ForumComment> comments = commentRepository.findByPostId(postId, PageRequest.of(page, size, OLDEST_FIRST));
        return PageResponse.from(comments.map(comment -> ForumMapper.toComment(comment, viewerId)));
    }

    // Same 404 rule as findPost; used by ForumWriteService
    ForumComment findComment(String id) {
        if (!isObjectId(id)) {
            throw new ResourceNotFoundException(COMMENT_NOT_FOUND);
        }
        return commentRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException(COMMENT_NOT_FOUND));
    }

    // A hidden post is a 404 for everyone but its author; viewerId null = logged out
    ForumPost findPostFor(String id, Long viewerId) {
        ForumPost post = findPost(id);
        if (post.isHidden() && (viewerId == null || !viewerId.equals(post.getAuthorId()))) {
            throw new ResourceNotFoundException(POST_NOT_FOUND);
        }
        return post;
    }

    // For replies and votes: nobody can add them to a hidden post, not even its author
    void requireOpenPost(String id, Long userId) {
        if (findPostFor(id, userId).isHidden()) {
            throw new DuplicateResourceException(ForumErrorCodes.POST_HIDDEN_MESSAGE,
                    ForumErrorCodes.FORUM_POST_HIDDEN);
        }
    }

    // Hidden or not. A malformed id can't exist, so it's a 404 too (and no database call)
    ForumPost findPost(String id) {
        if (!isObjectId(id)) {
            throw new ResourceNotFoundException(POST_NOT_FOUND);
        }
        return postRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException(POST_NOT_FOUND));
    }

    private static boolean isObjectId(String id) {
        return id != null && ObjectId.isValid(id);
    }
}
