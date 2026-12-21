package com.startmywedding.modules.forum.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.AutoConfigureDataMongo;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.forum.repository.ForumVoteRepository;
import com.startmywedding.modules.forum.service.ForumAuthorNames;
import com.startmywedding.modules.forum.service.ForumQueryService;
import com.startmywedding.modules.forum.service.ForumWriteService;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// Posting, replying and voting: real HTTP -> real security -> services -> throwaway Mongo. Users are mocked
@WebMvcTest(ForumController.class)
@AutoConfigureDataMongo
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, MongoConfig.class,
        ForumQueryService.class, ForumWriteService.class, ForumAuthorNames.class })
@TestPropertySource(properties = "jwt.secret=" + ForumApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class ForumWriteApiIntegrationTest {

    private static final String POSTS = "/api/v1/forum/posts";
    private static final String UNKNOWN_ID = "6740a1c2e4b0f1a2b3c4d5ff";
    private static final long COUPLE_ID = 1L;
    private static final long VENDOR_ID = 2L;
    private static final long ADMIN_ID = 3L;

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8.0");

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private VendorQueryService vendorQueryService;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ForumPostRepository postRepository;

    @Autowired
    private ForumCommentRepository commentRepository;

    @Autowired
    private ForumVoteRepository voteRepository;

    @BeforeEach
    void setUp() {
        voteRepository.deleteAll();
        commentRepository.deleteAll();
        postRepository.deleteAll();
        given(userService.findAccountById(COUPLE_ID)).willReturn(Optional.of(
                new UserAccount(COUPLE_ID, "couple@example.com", "hash", Role.COUPLE, "Nimali Perera", true)));
        given(userService.findAccountById(VENDOR_ID)).willReturn(Optional.of(
                new UserAccount(VENDOR_ID, "vendor@example.com", "hash", Role.VENDOR, "Kamal Silva", true)));
        given(vendorQueryService.findBusinessNameByUserId(VENDOR_ID)).willReturn(Optional.of("Moonlight Studio"));
    }

    // ---- create post ----

    @Test
    void coupleCreatesAPost() throws Exception {
        mockMvc.perform(json(post(POSTS), COUPLE_ID, Role.COUPLE, """
                {"category": "COMMON_QUERIES", "title": "  Poruwa timing?  ", "body": "When should the poruwa start?"}
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.title").value("Poruwa timing?"))
                .andExpect(jsonPath("$.authorName").value("Nimali Perera"))
                .andExpect(jsonPath("$.authorRole").value("COUPLE"))
                .andExpect(jsonPath("$.voteScore").value(0))
                .andExpect(jsonPath("$.replyCount").value(0));

        ForumPost saved = postRepository.findAll().getFirst();
        assertThat(saved.getAuthorId()).isEqualTo(COUPLE_ID);
        assertThat(saved.getCategory()).isEqualTo(ForumCategory.COMMON_QUERIES);
    }

    @Test
    void vendorPostsUnderTheBusinessName() throws Exception {
        mockMvc.perform(json(post(POSTS), VENDOR_ID, Role.VENDOR, """
                {"category": "VENDOR_DISCUSSIONS", "title": "Peak season tips", "body": "How do you plan for December?"}
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorName").value("Moonlight Studio"))
                .andExpect(jsonPath("$.authorRole").value("VENDOR"));
    }

    @Test
    void badPostGives400WithFieldErrors() throws Exception {
        mockMvc.perform(json(post(POSTS), COUPLE_ID, Role.COUPLE, """
                {"category": "COMMON_QUERIES", "title": "Hi", "body": "short"}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
        assertThat(postRepository.count()).isZero();
    }

    @Test
    void nobodyCanStartAVendorReviewYet() throws Exception {
        mockMvc.perform(json(post(POSTS), COUPLE_ID, Role.COUPLE, """
                {"category": "VENDOR_REVIEWS", "title": "Great photographer", "body": "They did a lovely job at our wedding."}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(ForumWriteService.CATEGORY_NOT_ALLOWED));
        assertThat(postRepository.count()).isZero();
    }

    @Test
    void adminCantPost() throws Exception {
        mockMvc.perform(json(post(POSTS), ADMIN_ID, Role.ADMIN, """
                {"category": "COMMON_QUERIES", "title": "Admin notice", "body": "Admins should not post here."}
                """))
                .andExpect(status().isForbidden());
        assertThat(postRepository.count()).isZero();
    }

    // ---- comments ----

    @Test
    void replyIsSavedAndCounted() throws Exception {
        ForumPost post = savePost(ForumCategory.VENDOR_REVIEWS);

        // Replies are allowed in Vendor reviews, vendors included
        mockMvc.perform(json(post(POSTS + "/" + post.getId() + "/comments"), VENDOR_ID, Role.VENDOR, """
                {"body": "Thank you for the kind words!"}
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Thank you for the kind words!"))
                .andExpect(jsonPath("$.authorName").value("Moonlight Studio"));

        assertThat(postRepository.findById(post.getId()).orElseThrow().getReplyCount()).isEqualTo(1);
        assertThat(commentRepository.count()).isEqualTo(1);
    }

    @Test
    void replyToUnknownPostIs404() throws Exception {
        mockMvc.perform(json(post(POSTS + "/" + UNKNOWN_ID + "/comments"), COUPLE_ID, Role.COUPLE, """
                {"body": "Hello"}
                """))
                .andExpect(status().isNotFound());
        assertThat(commentRepository.count()).isZero();
    }

    // ---- votes ----

    @Test
    void voteReplaceAndRemove() throws Exception {
        ForumPost post = savePost(ForumCategory.COMMON_QUERIES);
        String vote = POSTS + "/" + post.getId() + "/vote";

        mockMvc.perform(json(put(vote), COUPLE_ID, Role.COUPLE, "{\"value\": 1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(1))
                .andExpect(jsonPath("$.myVote").value(1));

        // Same vote again changes nothing
        mockMvc.perform(json(put(vote), COUPLE_ID, Role.COUPLE, "{\"value\": 1}"))
                .andExpect(jsonPath("$.score").value(1));

        // +1 -> -1 is a change of -2
        mockMvc.perform(json(put(vote), COUPLE_ID, Role.COUPLE, "{\"value\": -1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(-1))
                .andExpect(jsonPath("$.myVote").value(-1));

        // A second user adds to the same score
        mockMvc.perform(json(put(vote), VENDOR_ID, Role.VENDOR, "{\"value\": 1}"))
                .andExpect(jsonPath("$.score").value(0));

        // Reads show my own vote, and null when logged out
        mockMvc.perform(get(POSTS + "/" + post.getId()).header(HttpHeaders.AUTHORIZATION, token(COUPLE_ID, Role.COUPLE)))
                .andExpect(jsonPath("$.myVote").value(-1));
        mockMvc.perform(get(POSTS).header(HttpHeaders.AUTHORIZATION, token(VENDOR_ID, Role.VENDOR)))
                .andExpect(jsonPath("$.content[0].myVote").value(1));
        mockMvc.perform(get(POSTS + "/" + post.getId()))
                .andExpect(jsonPath("$.myVote").isEmpty());

        mockMvc.perform(delete(vote).header(HttpHeaders.AUTHORIZATION, token(COUPLE_ID, Role.COUPLE)))
                .andExpect(status().isNoContent());
        assertThat(postRepository.findById(post.getId()).orElseThrow().getVoteScore()).isEqualTo(1);
        assertThat(voteRepository.count()).isEqualTo(1);

        // Removing a vote that isn't there is still fine
        mockMvc.perform(delete(vote).header(HttpHeaders.AUTHORIZATION, token(COUPLE_ID, Role.COUPLE)))
                .andExpect(status().isNoContent());
        assertThat(postRepository.findById(post.getId()).orElseThrow().getVoteScore()).isEqualTo(1);
    }

    @Test
    void badVotesAreRejected() throws Exception {
        ForumPost post = savePost(ForumCategory.COMMON_QUERIES);

        mockMvc.perform(json(put(POSTS + "/" + post.getId() + "/vote"), COUPLE_ID, Role.COUPLE, "{\"value\": 0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(put(POSTS + "/" + post.getId() + "/vote"), COUPLE_ID, Role.COUPLE, "{\"value\": 5}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(put(POSTS + "/" + UNKNOWN_ID + "/vote"), COUPLE_ID, Role.COUPLE, "{\"value\": 1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(json(put(POSTS + "/" + post.getId() + "/vote"), ADMIN_ID, Role.ADMIN, "{\"value\": 1}"))
                .andExpect(status().isForbidden());
        assertThat(voteRepository.count()).isZero();
    }

    // ---- logged out ----

    @Test
    void writesNeedALogin() throws Exception {
        ForumPost post = savePost(ForumCategory.COMMON_QUERIES);

        mockMvc.perform(post(POSTS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\": \"COMMON_QUERIES\", \"title\": \"Hello there\", \"body\": \"Logged out post\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(POSTS + "/" + post.getId() + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\": \"Hi\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put(POSTS + "/" + post.getId() + "/vote").contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\": 1}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(POSTS + "/" + post.getId() + "/vote"))
                .andExpect(status().isUnauthorized());

        assertThat(postRepository.count()).isEqualTo(1);
        assertThat(commentRepository.count()).isZero();
        assertThat(voteRepository.count()).isZero();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, long userId, Role role,
            String body) {
        return request.header(HttpHeaders.AUTHORIZATION, token(userId, role))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private String token(long userId, Role role) {
        return "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role);
    }

    private ForumPost savePost(ForumCategory category) {
        ForumPost post = new ForumPost();
        post.setTitle("A test post");
        post.setBody("Body of a test post");
        post.setCategory(category);
        post.setAuthorId(99L);
        post.setAuthorName("Someone");
        post.setAuthorRole(ForumAuthorRole.COUPLE);
        return postRepository.save(post);
    }
}
