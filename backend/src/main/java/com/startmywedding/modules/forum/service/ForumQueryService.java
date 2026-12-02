package com.startmywedding.modules.forum.service;

import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostSummaryResponse;
import com.startmywedding.modules.forum.mapper.ForumMapper;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;

// Public read side of the forum. Mongo only, so no @Transactional
@Service
public class ForumQueryService {

    public static final String POST_NOT_FOUND = "Forum post not found";

    // id breaks ties so paging is stable
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");
    private static final Sort OLDEST_FIRST = Sort.by(Sort.Direction.ASC, "createdAt", "id");

    private final ForumPostRepository postRepository;
    private final ForumCommentRepository commentRepository;

    public ForumQueryService(ForumPostRepository postRepository, ForumCommentRepository commentRepository) {
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
    }

    // page/size limits and the q length are checked by the controller
    public PageResponse<ForumPostSummaryResponse> listPosts(ForumCategory category, String q, int page, int size) {
        // ?q= with nothing (or only spaces) means no search
        String search = q == null || q.isBlank() ? null : q.strip();
        Page<ForumPost> posts = postRepository.search(category, search, PageRequest.of(page, size, NEWEST_FIRST));
        return PageResponse.from(posts.map(ForumMapper::toSummary));
    }

    public ForumPostDetailResponse getPost(String id) {
        return ForumMapper.toDetail(findPost(id));
    }

    public PageResponse<ForumCommentResponse> listComments(String postId, int page, int size) {
        if (!isObjectId(postId) || !postRepository.existsById(postId)) {
            throw new ResourceNotFoundException(POST_NOT_FOUND);
        }
        Page<ForumComment> comments = commentRepository.findByPostId(postId, PageRequest.of(page, size, OLDEST_FIRST));
        return PageResponse.from(comments.map(ForumMapper::toComment));
    }

    // A malformed id can't exist, so it's a 404 too (and no database call)
    private ForumPost findPost(String id) {
        if (!isObjectId(id)) {
            throw new ResourceNotFoundException(POST_NOT_FOUND);
        }
        return postRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException(POST_NOT_FOUND));
    }

    private static boolean isObjectId(String id) {
        return id != null && ObjectId.isValid(id);
    }
}
