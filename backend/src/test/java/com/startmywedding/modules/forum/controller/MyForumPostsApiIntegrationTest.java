package com.startmywedding.modules.forum.controller;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

import com.startmywedding.common.config.MongoConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.document.ForumVote;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.forum.repository.ForumVoteRepository;
import com.startmywedding.modules.forum.service.ForumQueryService;

// My posts: real HTTP -> security -> service -> throwaway Mongo
@WebMvcTest(MyForumPostController.class)
@AutoConfigureDataMongo
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, MongoConfig.class,
        ForumQueryService.class })
@TestPropertySource(properties = "jwt.secret=" + ForumApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class MyForumPostsApiIntegrationTest {

    private static final String MY_POSTS = "/api/v1/me/forum/posts";
    private static final long COUPLE_ID = 1L;
    private static final long VENDOR_ID = 2L;
    private static final long NEW_USER_ID = 3L;
    private static final long ADMIN_ID = 4L;
    private static final Instant START = Instant.parse("2026-12-01T08:00:00Z");

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8.0");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ForumPostRepository postRepository;

    @Autowired
    private ForumVoteRepository voteRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    private ForumPost newest;

    // Couple: 3 posts in different categories. Vendor: 1 post in between
    @BeforeEach
    void setUp() {
        voteRepository.deleteAll();
        postRepository.deleteAll();
        savePost("Couple 1", COUPLE_ID, ForumCategory.COUPLE_DISCUSSIONS, 1);
        savePost("Couple 2", COUPLE_ID, ForumCategory.COMMON_QUERIES, 2);
        savePost("Vendor 1", VENDOR_ID, ForumCategory.VENDOR_DISCUSSIONS, 3);
        newest = savePost("Couple 3", COUPLE_ID, ForumCategory.COMMON_QUERIES, 4);
    }

    @Test
    void eachUserSeesOnlyTheirOwnPostsNewestFirst() throws Exception {
        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title").value(contains("Couple 3", "Couple 2", "Couple 1")))
                .andExpect(jsonPath("$.totalElements").value(3));
        mockMvc.perform(as(get(MY_POSTS), VENDOR_ID, Role.VENDOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title").value(contains("Vendor 1")))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void userIdsInTheUrlAreIgnored() throws Exception {
        mockMvc.perform(as(get(MY_POSTS), VENDOR_ID, Role.VENDOR)
                .param("userId", "1").param("authorId", "1").param("id", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title").value(contains("Vendor 1")));
    }

    @Test
    void noPostsGivesAnEmptyList() throws Exception {
        mockMvc.perform(as(get(MY_POSTS), NEW_USER_ID, Role.COUPLE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.last").value(true));
    }

    @Test
    void pagesCountOnlyMyPosts() throws Exception {
        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE).param("size", "2"))
                .andExpect(jsonPath("$.content[*].title").value(contains("Couple 3", "Couple 2")))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));
        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE).param("size", "2").param("page", "1"))
                .andExpect(jsonPath("$.content[*].title").value(contains("Couple 1")))
                .andExpect(jsonPath("$.last").value(true));
        // Past the end: empty, with the real total
        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE).param("page", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void rowsHaveTheForumListFieldsAndMyVote() throws Exception {
        ForumVote vote = new ForumVote();
        vote.setPostId(newest.getId());
        vote.setUserId(COUPLE_ID);
        vote.setValue(1);
        voteRepository.save(vote);

        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.content[0].id").value(newest.getId()))
                .andExpect(jsonPath("$.content[0].excerpt").value("Body of Couple 3"))
                .andExpect(jsonPath("$.content[0].category").value("COMMON_QUERIES"))
                .andExpect(jsonPath("$.content[0].myVote").value(1))
                .andExpect(jsonPath("$.content[1].myVote").isEmpty())
                // The author's user id is never sent
                .andExpect(jsonPath("$.content[0].authorId").doesNotExist());
    }

    // Same limits and messages as GET /forum/posts
    @Test
    void badPageOrSizeGives400() throws Exception {
        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE).param("size", "50")).andExpect(status().isOk());
        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE).param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must be less than or equal to 50"));
        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE).param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));
        mockMvc.perform(as(get(MY_POSTS), COUPLE_ID, Role.COUPLE).param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("page"));
    }

    @Test
    void loggedOutGets401AndAdminGets403() throws Exception {
        mockMvc.perform(get(MY_POSTS)).andExpect(status().isUnauthorized());
        mockMvc.perform(as(get(MY_POSTS), ADMIN_ID, Role.ADMIN)).andExpect(status().isForbidden());
    }

    // ---- helpers ----

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId, Role role) {
        return request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role));
    }

    private ForumPost savePost(String title, long authorId, ForumCategory category, int hour) {
        ForumPost post = new ForumPost();
        post.setTitle(title);
        post.setBody("Body of " + title);
        post.setCategory(category);
        post.setAuthorId(authorId);
        post.setAuthorName("User " + authorId);
        post.setAuthorRole(authorId == VENDOR_ID ? ForumAuthorRole.VENDOR : ForumAuthorRole.COUPLE);
        ForumPost saved = postRepository.save(post);
        // Auditing always writes "now", so set clear dates afterwards
        mongoTemplate.updateFirst(Query.query(Criteria.where("id").is(saved.getId())),
                Update.update("createdAt", START.plusSeconds(hour * 3600L)), ForumPost.class);
        return saved;
    }
}
