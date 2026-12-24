package com.startmywedding.modules.forum.controller;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.AutoConfigureDataMongo;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

import com.startmywedding.common.config.MongoConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.forum.service.ForumQueryService;
import com.startmywedding.modules.forum.service.ForumWriteService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// Real HTTP -> real security rules -> controller -> service -> throwaway Mongo. No MySQL, never a token
@WebMvcTest(ForumController.class)
@AutoConfigureDataMongo
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, MongoConfig.class,
        ForumQueryService.class })
@TestPropertySource(properties = "jwt.secret=" + ForumApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class ForumApiIntegrationTest {

    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1kby1ub3QtdXNlLWluLXJlYWwtYXBwcy0wMTIzNDU2Nzg5";

    private static final String POSTS = "/api/v1/forum/posts";
    private static final String UNKNOWN_ID = "6740a1c2e4b0f1a2b3c4d5ff";

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8.0");

    // Writes are covered by ForumWriteApiIntegrationTest
    @MockitoBean
    private ForumWriteService forumWriteService;

    @Autowired
    private MockMvc mockMvc;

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
    void listIsPublicWithDefaultPagingAndTheContractShape() throws Exception {
        for (int i = 1; i <= 12; i++) {
            savePost("Post " + i, ForumCategory.COMMON_QUERIES, Instant.parse("2026-11-01T08:00:00Z").plusSeconds(i * 60L));
        }
        ForumPost newest = savePost("Poruwa timing", ForumCategory.COUPLE_DISCUSSIONS,
                Instant.parse("2026-11-20T08:30:00Z"));

        mockMvc.perform(get(POSTS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(13))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content.length()").value(10))
                // Exactly the 11 contract fields (myVote is null when logged out)
                .andExpect(jsonPath("$.content[0].length()").value(11))
                .andExpect(jsonPath("$.content[0]", hasKey("myVote")))
                .andExpect(jsonPath("$.content[0].hidden").value(false))
                .andExpect(jsonPath("$.content[0].id").value(newest.getId()))
                .andExpect(jsonPath("$.content[0].title").value("Poruwa timing"))
                .andExpect(jsonPath("$.content[0].excerpt").value("Body of Poruwa timing"))
                .andExpect(jsonPath("$.content[0]", not(hasKey("body"))))
                .andExpect(jsonPath("$.content[0].category").value("COUPLE_DISCUSSIONS"))
                .andExpect(jsonPath("$.content[0].authorName").value("Demo Couple"))
                .andExpect(jsonPath("$.content[0].authorRole").value("COUPLE"))
                .andExpect(jsonPath("$.content[0].replyCount").value(2))
                .andExpect(jsonPath("$.content[0].voteScore").value(-1))
                .andExpect(jsonPath("$.content[0].createdAt").value("2026-11-20T08:30:00Z"))
                .andExpect(jsonPath("$.content[1].title").value("Post 12"));
    }

    @Test
    void categoryAndSearchFilterTheList() throws Exception {
        savePost("Kandy photographer review", ForumCategory.VENDOR_REVIEWS, Instant.parse("2026-11-03T08:00:00Z"));
        savePost("Kandy photographers?", ForumCategory.COMMON_QUERIES, Instant.parse("2026-11-02T08:00:00Z"));
        savePost("Galle venue review", ForumCategory.VENDOR_REVIEWS, Instant.parse("2026-11-01T08:00:00Z"));

        mockMvc.perform(get(POSTS).param("category", "VENDOR_REVIEWS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get(POSTS).param("q", "kandy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get(POSTS).param("category", "VENDOR_REVIEWS").param("q", "KANDY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Kandy photographer review"));
        // Empty values mean no filter
        mockMvc.perform(get(POSTS).param("category", "").param("q", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void pagePastTheEndIsEmptyWithRealTotals() throws Exception {
        savePost("Only one", ForumCategory.COMMON_QUERIES, Instant.parse("2026-11-01T08:00:00Z"));

        mockMvc.perform(get(POSTS).param("page", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page").value(3))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.last").value(true));
    }

    @Test
    void badListParamsGive400() throws Exception {
        mockMvc.perform(get(POSTS).param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));
        mockMvc.perform(get(POSTS).param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must be less than or equal to 50"));
        mockMvc.perform(get(POSTS).param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("page"));
        mockMvc.perform(get(POSTS).param("q", "x".repeat(101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("q"));
        mockMvc.perform(get(POSTS).param("category", "NOPE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'category'"));
        mockMvc.perform(get(POSTS).param("size", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'size'"));
    }

    @Test
    void limitValuesAreAccepted() throws Exception {
        mockMvc.perform(get(POSTS).param("size", "50").param("q", "x".repeat(100)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50));
        mockMvc.perform(get(POSTS).param("size", "1"))
                .andExpect(status().isOk());
    }

    @Test
    void forumIsReadOnlyWithoutLogin() throws Exception {
        // Only GET is public; anything else needs a token, and there are no write endpoints anyway
        mockMvc.perform(post(POSTS).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ---- detail ----

    @Test
    void detailHasTheFullBodyAndNoExcerpt() throws Exception {
        ForumPost post = savePost("Detail", ForumCategory.VENDOR_DISCUSSIONS, Instant.parse("2026-11-20T08:30:00Z"));

        mockMvc.perform(get(POSTS + "/" + post.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(12))
                .andExpect(jsonPath("$.mine").value(false))
                .andExpect(jsonPath("$", not(hasKey("authorId"))))
                .andExpect(jsonPath("$.id").value(post.getId()))
                .andExpect(jsonPath("$.body").value("Body of Detail"))
                .andExpect(jsonPath("$", not(hasKey("excerpt"))))
                .andExpect(jsonPath("$.category").value("VENDOR_DISCUSSIONS"))
                .andExpect(jsonPath("$.createdAt").value("2026-11-20T08:30:00Z"));
    }

    @Test
    void unknownOrMalformedPostIdGives404() throws Exception {
        for (String id : new String[] { UNKNOWN_ID, "abc", "6740a1c2e4b0f1a2b3c4d5fz" }) {
            mockMvc.perform(get(POSTS + "/" + id))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.status").value(404))
                    .andExpect(jsonPath("$.message").value("Forum post not found"));
        }
    }

    // ---- comments ----

    @Test
    void commentsAreOldestFirstWithDefaultSize20() throws Exception {
        ForumPost post = savePost("With comments", ForumCategory.COMMON_QUERIES, Instant.parse("2026-11-01T08:00:00Z"));
        for (int i = 1; i <= 22; i++) {
            saveComment(post.getId(), "Comment " + i, Instant.parse("2026-11-02T08:00:00Z").plusSeconds(i * 60L));
        }

        mockMvc.perform(get(POSTS + "/" + post.getId() + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.totalElements").value(22))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].length()").value(6))
                .andExpect(jsonPath("$.content[0].mine").value(false))
                .andExpect(jsonPath("$.content[0]", not(hasKey("authorId"))))
                .andExpect(jsonPath("$.content[0].id").isNotEmpty())
                .andExpect(jsonPath("$.content[0].body").value("Comment 1"))
                .andExpect(jsonPath("$.content[0].authorName").value("Demo Vendor 01"))
                .andExpect(jsonPath("$.content[0].authorRole").value("VENDOR"))
                .andExpect(jsonPath("$.content[0].createdAt").value("2026-11-02T08:01:00Z"));
    }

    @Test
    void commentsOfUnknownOrMalformedPostGive404() throws Exception {
        for (String id : new String[] { UNKNOWN_ID, "abc" }) {
            mockMvc.perform(get(POSTS + "/" + id + "/comments"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Forum post not found"));
        }
    }

    @Test
    void badCommentParamsGive400() throws Exception {
        ForumPost post = savePost("Post", ForumCategory.COMMON_QUERIES, Instant.parse("2026-11-01T08:00:00Z"));

        mockMvc.perform(get(POSTS + "/" + post.getId() + "/comments").param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));
        mockMvc.perform(get(POSTS + "/" + post.getId() + "/comments").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("page"));
    }

    // ---- helpers ----

    // Auditing sets createdAt to now on insert, so set the wanted date afterwards
    private ForumPost savePost(String title, ForumCategory category, Instant createdAt) {
        ForumPost post = new ForumPost();
        post.setTitle(title);
        post.setBody("Body of " + title);
        post.setCategory(category);
        post.setAuthorId(7L);
        post.setAuthorName("Demo Couple");
        post.setAuthorRole(ForumAuthorRole.COUPLE);
        post.setReplyCount(2);
        post.setVoteScore(-1);
        ForumPost saved = postRepository.save(post);
        setCreatedAt(saved.getId(), ForumPost.class, createdAt);
        return saved;
    }

    private void saveComment(String postId, String body, Instant createdAt) {
        ForumComment comment = new ForumComment();
        comment.setPostId(postId);
        comment.setBody(body);
        comment.setAuthorId(9L);
        comment.setAuthorName("Demo Vendor 01");
        comment.setAuthorRole(ForumAuthorRole.VENDOR);
        ForumComment saved = commentRepository.save(comment);
        setCreatedAt(saved.getId(), ForumComment.class, createdAt);
    }

    private void setCreatedAt(String id, Class<?> type, Instant when) {
        mongoTemplate.updateFirst(Query.query(Criteria.where("id").is(id)), Update.update("createdAt", when), type);
    }
}
