package com.startmywedding.modules.forum.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

import com.startmywedding.common.config.MongoConfig;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.dto.response.ForumCommentResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostDetailResponse;
import com.startmywedding.modules.forum.dto.response.ForumPostSummaryResponse;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;

// Real service against a throwaway Mongo (skipped if Docker isn't running)
@DataMongoTest
@Import({ MongoConfig.class, ForumQueryService.class })
@Testcontainers(disabledWithoutDocker = true)
class ForumQueryServiceTest {

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8.0");

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @Autowired
    private ForumQueryService service;

    @Autowired
    private ForumPostRepository postRepository;

    @Autowired
    private ForumCommentRepository commentRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void clean() {
        commentRepository.deleteAll();
        postRepository.deleteAll();
    }

    // ---- list ----

    @Test
    void listIsNewestFirstWithTheContractFields() {
        savePost("Oldest", ForumCategory.COMMON_QUERIES, "body", 3);
        ForumPost newest = savePost("Newest", ForumCategory.VENDOR_REVIEWS, "Lovely " + "word ".repeat(60), 1);
        savePost("Middle", ForumCategory.COUPLE_DISCUSSIONS, "body", 2);

        PageResponse<ForumPostSummaryResponse> page = service.listPosts(null, null, 0, 10);

        assertThat(page.content()).extracting(ForumPostSummaryResponse::title)
                .containsExactly("Newest", "Middle", "Oldest");
        ForumPostSummaryResponse first = page.content().get(0);
        assertThat(first.id()).isEqualTo(newest.getId());
        assertThat(first.excerpt()).startsWith("Lovely").endsWith("…");
        assertThat(first.category()).isEqualTo(ForumCategory.VENDOR_REVIEWS);
        assertThat(first.authorName()).isEqualTo("Demo Couple");
        assertThat(first.authorRole()).isEqualTo(ForumAuthorRole.COUPLE);
        assertThat(first.createdAt()).isEqualTo(daysAgo(1));
    }

    @Test
    void sameCreatedAtIsOrderedByIdSoPagingIsStable() {
        ForumPost a = savePost("A", ForumCategory.COMMON_QUERIES, "body", 1);
        ForumPost b = savePost("B", ForumCategory.COMMON_QUERIES, "body", 1);
        // ObjectIds grow over time, so b has the bigger id and comes first (id desc)
        assertThat(b.getId()).isGreaterThan(a.getId());

        PageResponse<ForumPostSummaryResponse> page = service.listPosts(null, null, 0, 10);

        assertThat(page.content()).extracting(ForumPostSummaryResponse::id).containsExactly(b.getId(), a.getId());
    }

    @Test
    void categoryFiltersTheList() {
        savePost("Review one", ForumCategory.VENDOR_REVIEWS, "body", 1);
        savePost("Question", ForumCategory.COMMON_QUERIES, "body", 2);
        savePost("Review two", ForumCategory.VENDOR_REVIEWS, "body", 3);

        PageResponse<ForumPostSummaryResponse> page = service.listPosts(ForumCategory.VENDOR_REVIEWS, null, 0, 10);

        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.content()).extracting(ForumPostSummaryResponse::title).containsExactly("Review one", "Review two");
    }

    @Test
    void searchIsCaseInsensitiveInTitleAndBody() {
        savePost("Photographers in Kandy", ForumCategory.COMMON_QUERIES, "December wedding", 1);
        savePost("Venue question", ForumCategory.COMMON_QUERIES, "Our hotel is in kandy town", 2);
        savePost("Galle homecoming", ForumCategory.COUPLE_DISCUSSIONS, "Beach or ballroom", 3);

        PageResponse<ForumPostSummaryResponse> page = service.listPosts(null, "  KANDY ", 0, 10);

        assertThat(page.content()).extracting(ForumPostSummaryResponse::title)
                .containsExactly("Photographers in Kandy", "Venue question");
    }

    @Test
    void searchAndCategoryWorkTogether() {
        savePost("Kandy photographer review", ForumCategory.VENDOR_REVIEWS, "body", 1);
        savePost("Kandy photographers?", ForumCategory.COMMON_QUERIES, "body", 2);

        PageResponse<ForumPostSummaryResponse> page = service.listPosts(ForumCategory.VENDOR_REVIEWS, "kandy", 0, 10);

        assertThat(page.content()).extracting(ForumPostSummaryResponse::title)
                .containsExactly("Kandy photographer review");
    }

    @Test
    void blankSearchMeansNoSearch() {
        savePost("One", ForumCategory.COMMON_QUERIES, "body", 1);
        savePost("Two", ForumCategory.COMMON_QUERIES, "body", 2);

        assertThat(service.listPosts(null, "   ", 0, 10).totalElements()).isEqualTo(2);
        assertThat(service.listPosts(null, "", 0, 10).totalElements()).isEqualTo(2);
    }

    @Test
    void regexCharactersInTheSearchAreTreatedAsPlainText() {
        savePost("Price (LKR) 50% off?", ForumCategory.COMMON_QUERIES, "body", 1);
        savePost("Plain title", ForumCategory.COMMON_QUERIES, "a path with \\E inside", 2);
        savePost("aaa", ForumCategory.COMMON_QUERIES, "body", 3);

        assertThat(titles("(LKR) 50% off?")).containsExactly("Price (LKR) 50% off?");
        assertThat(titles("\\E inside")).containsExactly("Plain title");
        // As a regex these would match everything or "aaa"; as text they match nothing
        assertThat(titles(".*")).isEmpty();
        assertThat(titles("a+")).isEmpty();
        assertThat(titles("[a]")).isEmpty();
        assertThat(titles("^aaa$")).isEmpty();
    }

    @Test
    void pagingFollowsSpringRules() {
        savePost("P1", ForumCategory.COMMON_QUERIES, "body", 1);
        savePost("P2", ForumCategory.COMMON_QUERIES, "body", 2);
        savePost("P3", ForumCategory.COMMON_QUERIES, "body", 3);

        PageResponse<ForumPostSummaryResponse> second = service.listPosts(null, null, 1, 2);
        assertThat(second.content()).extracting(ForumPostSummaryResponse::title).containsExactly("P3");
        assertThat(second.page()).isEqualTo(1);
        assertThat(second.size()).isEqualTo(2);
        assertThat(second.totalElements()).isEqualTo(3);
        assertThat(second.totalPages()).isEqualTo(2);
        assertThat(second.last()).isTrue();

        // Past the end: empty content, real totals
        PageResponse<ForumPostSummaryResponse> pastEnd = service.listPosts(null, null, 5, 2);
        assertThat(pastEnd.content()).isEmpty();
        assertThat(pastEnd.page()).isEqualTo(5);
        assertThat(pastEnd.totalElements()).isEqualTo(3);
        assertThat(pastEnd.totalPages()).isEqualTo(2);
        assertThat(pastEnd.last()).isTrue();
    }

    @Test
    void noResultsGiveZeroPages() {
        savePost("Something", ForumCategory.COMMON_QUERIES, "body", 1);

        PageResponse<ForumPostSummaryResponse> page = service.listPosts(null, "nothing like this", 0, 10);

        assertThat(page.content()).isEmpty();
        assertThat(page.totalElements()).isZero();
        assertThat(page.totalPages()).isZero();
        assertThat(page.last()).isTrue();
    }

    // ---- detail ----

    @Test
    void detailHasTheFullBody() {
        String body = "Full text " + "word ".repeat(80);
        ForumPost post = savePost("Detail", ForumCategory.COUPLE_DISCUSSIONS, body, 1);

        ForumPostDetailResponse detail = service.getPost(post.getId());

        assertThat(detail.id()).isEqualTo(post.getId());
        assertThat(detail.body()).isEqualTo(body);
        assertThat(detail.title()).isEqualTo("Detail");
        assertThat(detail.createdAt()).isEqualTo(daysAgo(1));
    }

    @Test
    void unknownOrMalformedIdIsNotFound() {
        assertThatThrownBy(() -> service.getPost("6740a1c2e4b0f1a2b3c4d5ff"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(ForumQueryService.POST_NOT_FOUND);
        assertThatThrownBy(() -> service.getPost("not-an-id"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(ForumQueryService.POST_NOT_FOUND);
        assertThatThrownBy(() -> service.getPost(null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- comments ----

    @Test
    void commentsAreOldestFirstAndPaged() {
        ForumPost post = savePost("With comments", ForumCategory.COMMON_QUERIES, "body", 5);
        ForumPost other = savePost("Other", ForumCategory.COMMON_QUERIES, "body", 5);
        saveComment(post.getId(), "third", 1);
        saveComment(post.getId(), "first", 3);
        saveComment(post.getId(), "second", 2);
        saveComment(other.getId(), "not mine", 4);

        PageResponse<ForumCommentResponse> page = service.listComments(post.getId(), 0, 2);

        assertThat(page.content()).extracting(ForumCommentResponse::body).containsExactly("first", "second");
        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(page.totalPages()).isEqualTo(2);
        assertThat(page.last()).isFalse();
        ForumCommentResponse first = page.content().get(0);
        assertThat(first.authorName()).isEqualTo("Demo Vendor 01");
        assertThat(first.authorRole()).isEqualTo(ForumAuthorRole.VENDOR);
        assertThat(first.createdAt()).isEqualTo(daysAgo(3));
    }

    @Test
    void postWithoutCommentsGivesAnEmptyPage() {
        ForumPost post = savePost("Quiet", ForumCategory.COMMON_QUERIES, "body", 1);

        PageResponse<ForumCommentResponse> page = service.listComments(post.getId(), 0, 20);

        assertThat(page.content()).isEmpty();
        assertThat(page.totalPages()).isZero();
        assertThat(page.last()).isTrue();
    }

    @Test
    void commentsOfAnUnknownOrMalformedPostAreNotFound() {
        assertThatThrownBy(() -> service.listComments("6740a1c2e4b0f1a2b3c4d5ff", 0, 20))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(ForumQueryService.POST_NOT_FOUND);
        assertThatThrownBy(() -> service.listComments("abc", 0, 20))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(ForumQueryService.POST_NOT_FOUND);
    }

    // ---- helpers ----

    private java.util.List<String> titles(String q) {
        return service.listPosts(null, q, 0, 10).content().stream().map(ForumPostSummaryResponse::title).toList();
    }

    private static Instant daysAgo(int days) {
        return NOW.minus(days, ChronoUnit.DAYS);
    }

    // Auditing always sets createdAt to now on insert, so set the wanted date afterwards
    private ForumPost savePost(String title, ForumCategory category, String body, int days) {
        ForumPost post = new ForumPost();
        post.setTitle(title);
        post.setBody(body);
        post.setCategory(category);
        post.setAuthorId(7L);
        post.setAuthorName("Demo Couple");
        post.setAuthorRole(ForumAuthorRole.COUPLE);
        ForumPost saved = postRepository.save(post);
        setCreatedAt(saved.getId(), ForumPost.class, daysAgo(days));
        return saved;
    }

    private void saveComment(String postId, String body, int days) {
        ForumComment comment = new ForumComment();
        comment.setPostId(postId);
        comment.setBody(body);
        comment.setAuthorId(9L);
        comment.setAuthorName("Demo Vendor 01");
        comment.setAuthorRole(ForumAuthorRole.VENDOR);
        ForumComment saved = commentRepository.save(comment);
        setCreatedAt(saved.getId(), ForumComment.class, daysAgo(days));
    }

    private void setCreatedAt(String id, Class<?> type, Instant when) {
        mongoTemplate.updateFirst(Query.query(Criteria.where("id").is(id)), Update.update("createdAt", when), type);
    }
}
