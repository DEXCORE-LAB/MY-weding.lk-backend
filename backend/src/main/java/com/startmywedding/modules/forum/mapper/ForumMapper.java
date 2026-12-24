package com.startmywedding.modules.forum.mapper;

import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.dto.response.AdminForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.AdminForumPostSummaryResponse;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumHiddenInfo;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostSummaryResponse;

// Document to DTO mapping for the forum module
public final class ForumMapper {

    static final int EXCERPT_LENGTH = 200;
    private static final String ELLIPSIS = "…";

    private ForumMapper() {
    }

    public static ForumPostSummaryResponse toSummary(ForumPost post) {
        return toSummary(post, null);
    }

    public static ForumPostSummaryResponse toSummary(ForumPost post, Integer myVote) {
        return new ForumPostSummaryResponse(
                post.getId(),
                post.getTitle(),
                excerpt(post.getBody()),
                post.getCategory(),
                post.getAuthorName(),
                post.getAuthorRole(),
                post.getReplyCount(),
                post.getVoteScore(),
                post.getCreatedAt(),
                myVote,
                post.isHidden());
    }

    public static ForumPostDetailResponse toDetail(ForumPost post) {
        return toDetail(post, null, null);
    }

    // viewerId null = logged out
    public static ForumPostDetailResponse toDetail(ForumPost post, Integer myVote, Long viewerId) {
        return new ForumPostDetailResponse(
                post.getId(),
                post.getTitle(),
                post.getBody(),
                post.getCategory(),
                post.getAuthorName(),
                post.getAuthorRole(),
                post.getReplyCount(),
                post.getVoteScore(),
                post.getCreatedAt(),
                myVote,
                isMine(post.getAuthorId(), viewerId),
                post.isHidden());
    }

    // adminName: who hid it, null for a visible post
    public static AdminForumPostSummaryResponse toAdminSummary(ForumPost post, String adminName) {
        return new AdminForumPostSummaryResponse(
                post.getId(),
                post.getTitle(),
                excerpt(post.getBody()),
                post.getCategory(),
                post.getAuthorName(),
                post.getAuthorRole(),
                post.getReplyCount(),
                post.getVoteScore(),
                post.getCreatedAt(),
                toHiddenInfo(post, adminName));
    }

    public static AdminForumPostDetailResponse toAdminDetail(ForumPost post, String adminName) {
        return new AdminForumPostDetailResponse(
                post.getId(),
                post.getTitle(),
                post.getBody(),
                post.getCategory(),
                post.getAuthorName(),
                post.getAuthorRole(),
                post.getReplyCount(),
                post.getVoteScore(),
                post.getCreatedAt(),
                toHiddenInfo(post, adminName));
    }

    private static ForumHiddenInfo toHiddenInfo(ForumPost post, String adminName) {
        return post.isHidden() ? new ForumHiddenInfo(post.getHiddenAt(), adminName, post.getHiddenReason()) : null;
    }

    public static ForumCommentResponse toComment(ForumComment comment) {
        return toComment(comment, null);
    }

    public static ForumCommentResponse toComment(ForumComment comment, Long viewerId) {
        return new ForumCommentResponse(
                comment.getId(),
                comment.getBody(),
                comment.getAuthorName(),
                comment.getAuthorRole(),
                comment.getCreatedAt(),
                isMine(comment.getAuthorId(), viewerId));
    }

    // Logged out is never the author, even if a document has no authorId
    private static boolean isMine(Long authorId, Long viewerId) {
        return viewerId != null && viewerId.equals(authorId);
    }

    // About 200 characters on one line, cut at a word, with "…" when shortened
    public static String excerpt(String body) {
        if (body == null) {
            return "";
        }
        String text = body.strip().replaceAll("\\s+", " ");
        if (text.length() <= EXCERPT_LENGTH) {
            return text;
        }
        String cut = text.substring(0, EXCERPT_LENGTH);
        int lastSpace = cut.lastIndexOf(' ');
        // Don't leave half a word, unless the first word alone is too long
        if (text.charAt(EXCERPT_LENGTH) != ' ' && lastSpace > 0) {
            cut = cut.substring(0, lastSpace);
        }
        // Never split an emoji in half
        if (Character.isHighSurrogate(cut.charAt(cut.length() - 1))) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut.replaceAll("[\\s,.;:!?-]+$", "") + ELLIPSIS;
    }
}
