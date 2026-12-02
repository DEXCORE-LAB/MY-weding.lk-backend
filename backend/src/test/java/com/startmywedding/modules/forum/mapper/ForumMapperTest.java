package com.startmywedding.modules.forum.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostSummaryResponse;

// Plain unit tests, no Spring and no database
class ForumMapperTest {

    private static final Instant CREATED = Instant.parse("2026-11-20T08:30:00Z");

    @Test
    void shortBodyIsKeptOnOneLine() {
        assertThat(ForumMapper.excerpt("  Hello\n\nthere   friends  ")).isEqualTo("Hello there friends");
    }

    @Test
    void nullBodyGivesAnEmptyExcerpt() {
        assertThat(ForumMapper.excerpt(null)).isEmpty();
    }

    @Test
    void bodyOfExactly200CharactersIsNotCut() {
        String text = "a".repeat(200);
        assertThat(ForumMapper.excerpt(text)).isEqualTo(text);
    }

    @Test
    void longBodyIsCutAtAWordWithAnEllipsis() {
        // "word " x 50 = 250 chars; char 200 is inside a word, so the cut goes back to a space
        String body = "word ".repeat(39) + "abcdefghij more text after the limit " + "x ".repeat(20);
        String excerpt = ForumMapper.excerpt(body);

        assertThat(excerpt).endsWith("…").doesNotContain("abcdefghij");
        assertThat(excerpt.length()).isLessThanOrEqualTo(ForumMapper.EXCERPT_LENGTH + 1);
        assertThat(excerpt).isEqualTo("word ".repeat(38) + "word…");
    }

    @Test
    void trailingPunctuationIsDroppedBeforeTheEllipsis() {
        String body = "a".repeat(196) + ", and then more words follow here";
        assertThat(ForumMapper.excerpt(body)).isEqualTo("a".repeat(196) + "…");
    }

    @Test
    void oneHugeWordIsCutHard() {
        String excerpt = ForumMapper.excerpt("x".repeat(300));
        assertThat(excerpt).isEqualTo("x".repeat(200) + "…");
    }

    @Test
    void anEmojiOnTheLimitIsNotSplit() {
        // 199 letters, then an emoji (2 chars) that crosses the 200 limit
        String excerpt = ForumMapper.excerpt("a".repeat(199) + "😀" + "b".repeat(10));
        assertThat(excerpt).isEqualTo("a".repeat(199) + "…");
    }

    @Test
    void summaryHasTheContractFieldsAndAnExcerpt() {
        ForumPostSummaryResponse summary = ForumMapper.toSummary(post("x ".repeat(150)));

        assertThat(summary.id()).isEqualTo("6740a1c2e4b0f1a2b3c4d501");
        assertThat(summary.title()).isEqualTo("Poruwa timing");
        assertThat(summary.excerpt()).endsWith("…");
        assertThat(summary.category()).isEqualTo(ForumCategory.COUPLE_DISCUSSIONS);
        assertThat(summary.authorName()).isEqualTo("Demo Couple");
        assertThat(summary.authorRole()).isEqualTo(ForumAuthorRole.COUPLE);
        assertThat(summary.replyCount()).isEqualTo(3);
        assertThat(summary.voteScore()).isEqualTo(-2);
        assertThat(summary.createdAt()).isEqualTo(CREATED);
    }

    @Test
    void detailHasTheFullBody() {
        String body = "x ".repeat(150);
        ForumPostDetailResponse detail = ForumMapper.toDetail(post(body));

        assertThat(detail.body()).isEqualTo(body);
        assertThat(detail.id()).isEqualTo("6740a1c2e4b0f1a2b3c4d501");
        assertThat(detail.replyCount()).isEqualTo(3);
    }

    @Test
    void commentHasItsFields() {
        ForumComment comment = new ForumComment();
        comment.setId("6740a1c2e4b0f1a2b3c4d601");
        comment.setPostId("6740a1c2e4b0f1a2b3c4d501");
        comment.setBody("Two hours is enough.");
        comment.setAuthorId(9L);
        comment.setAuthorName("Demo Vendor 01");
        comment.setAuthorRole(ForumAuthorRole.VENDOR);
        comment.setCreatedAt(CREATED);

        ForumCommentResponse response = ForumMapper.toComment(comment);

        assertThat(response.id()).isEqualTo("6740a1c2e4b0f1a2b3c4d601");
        assertThat(response.body()).isEqualTo("Two hours is enough.");
        assertThat(response.authorName()).isEqualTo("Demo Vendor 01");
        assertThat(response.authorRole()).isEqualTo(ForumAuthorRole.VENDOR);
        assertThat(response.createdAt()).isEqualTo(CREATED);
    }

    private static ForumPost post(String body) {
        ForumPost post = new ForumPost();
        post.setId("6740a1c2e4b0f1a2b3c4d501");
        post.setTitle("Poruwa timing");
        post.setBody(body);
        post.setCategory(ForumCategory.COUPLE_DISCUSSIONS);
        post.setAuthorId(7L);
        post.setAuthorName("Demo Couple");
        post.setAuthorRole(ForumAuthorRole.COUPLE);
        post.setReplyCount(3);
        post.setVoteScore(-2);
        post.setCreatedAt(CREATED);
        return post;
    }
}
