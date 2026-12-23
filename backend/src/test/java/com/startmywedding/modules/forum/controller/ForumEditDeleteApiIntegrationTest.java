package com.startmywedding.modules.forum.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.document.ForumVote;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.forum.repository.ForumVoteRepository;
import com.startmywedding.modules.forum.service.ForumAuthorNames;
import com.startmywedding.modules.forum.service.ForumQueryService;
import com.startmywedding.modules.forum.service.ForumWriteService;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// Editing and deleting your own posts and comments: real HTTP -> security -> services -> throwaway Mongo
@WebMvcTest({ ForumController.class, ForumCommentController.class })
@AutoConfigureDataMongo
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, MongoConfig.class,
        ForumQueryService.class, ForumWriteService.class, ForumAuthorNames.class })
@TestPropertySource(properties = "jwt.secret=" + ForumApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class ForumEditDeleteApiIntegrationTest {

    private static final String POSTS = "/api/v1/forum/posts/";
    private static final String COMMENTS = "/api/v1/forum/comments/";
    private static final String UNKNOWN_ID = "6740a1c2e4b0f1a2b3c4d5ff";
    private static final String GOOD_POST = "{\"title\": \"  New title  \", \"body\": \"  A new body text  \"}";
    private static final String GOOD_COMMENT = "{\"body\": \"  New reply  \"}";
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

    // By the couple, with 2 replies and 1 vote
    private ForumPost post;
    private ForumComment coupleComment;
    private ForumComment vendorComment;

    @BeforeEach
    void setUp() {
        voteRepository.deleteAll();
        commentRepository.deleteAll();
        postRepository.deleteAll();
        post = savePost(2, 1);
        coupleComment = saveComment(post.getId(), COUPLE_ID);
        vendorComment = saveComment(post.getId(), VENDOR_ID);
        saveVote(post.getId(), VENDOR_ID);
    }

    // ---- mine ----

    @Test
    void mineIsTrueOnlyForTheAuthor() throws Exception {
        String url = POSTS + post.getId();

        mockMvc.perform(as(get(url), COUPLE_ID, Role.COUPLE)).andExpect(jsonPath("$.mine").value(true));
        mockMvc.perform(as(get(url), VENDOR_ID, Role.VENDOR)).andExpect(jsonPath("$.mine").value(false));
        mockMvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.mine").value(false));

        mockMvc.perform(as(get(url + "/comments"), COUPLE_ID, Role.COUPLE))
                .andExpect(jsonPath("$.content[0].mine").value(true))
                .andExpect(jsonPath("$.content[1].mine").value(false));
        mockMvc.perform(get(url + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].mine").value(false))
                .andExpect(jsonPath("$.content[1].mine").value(false));
    }

    @Test
    void newPostsAndCommentsAreMine() throws Exception {
        given(userService.findAccountById(COUPLE_ID)).willReturn(Optional.of(couple()));

        mockMvc.perform(json(post("/api/v1/forum/posts"), COUPLE_ID, Role.COUPLE,
                "{\"category\": \"COMMON_QUERIES\", \"title\": \"Hello there\", \"body\": \"A brand new post\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mine").value(true));
        mockMvc.perform(json(post(POSTS + post.getId() + "/comments"), COUPLE_ID, Role.COUPLE, GOOD_COMMENT))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mine").value(true));
    }

    // ---- edit ----

    @Test
    void authorEditsAPostAndTheRestStays() throws Exception {
        saveVote(post.getId(), COUPLE_ID);

        // A category in the body is ignored
        mockMvc.perform(json(put(POSTS + post.getId()), COUPLE_ID, Role.COUPLE,
                "{\"title\": \"  New title  \", \"body\": \"  A new body text  \", \"category\": \"VENDOR_REVIEWS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("New title"))
                .andExpect(jsonPath("$.body").value("A new body text"))
                .andExpect(jsonPath("$.category").value("COMMON_QUERIES"))
                .andExpect(jsonPath("$.replyCount").value(2))
                .andExpect(jsonPath("$.voteScore").value(1))
                .andExpect(jsonPath("$.myVote").value(1))
                .andExpect(jsonPath("$.mine").value(true));

        ForumPost saved = postRepository.findById(post.getId()).orElseThrow();
        assertThat(saved.getTitle()).isEqualTo("New title");
        assertThat(saved.getAuthorId()).isEqualTo(COUPLE_ID);
        assertThat(saved.getCategory()).isEqualTo(ForumCategory.COMMON_QUERIES);
        assertThat(saved.getUpdatedAt()).isAfter(saved.getCreatedAt());
    }

    @Test
    void authorEditsAComment() throws Exception {
        mockMvc.perform(json(put(COMMENTS + vendorComment.getId()), VENDOR_ID, Role.VENDOR, GOOD_COMMENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendorComment.getId()))
                .andExpect(jsonPath("$.body").value("New reply"))
                .andExpect(jsonPath("$.mine").value(true));

        assertThat(commentRepository.findById(vendorComment.getId()).orElseThrow().getBody()).isEqualTo("New reply");
        assertThat(replyCount()).isEqualTo(2);
    }

    @Test
    void badTextGives400AndChangesNothing() throws Exception {
        String[] badPosts = { "{\"title\": \"Hi\", \"body\": \"short\"}", "{}",
                // Long enough only because of the spaces
                "{\"title\": \"  Hi    \", \"body\": \"A new body text\"}",
                "{\"title\": \"New title\", \"body\": \"  short       \"}" };
        for (String body : badPosts) {
            mockMvc.perform(json(put(POSTS + post.getId()), COUPLE_ID, Role.COUPLE, body))
                    .andExpect(status().isBadRequest());
        }
        for (String body : new String[] { "{\"body\": \"   \"}", "{\"body\": \"" + "a".repeat(2001) + "\"}" }) {
            mockMvc.perform(json(put(COMMENTS + coupleComment.getId()), COUPLE_ID, Role.COUPLE, body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("body"));
        }
        assertNothingChanged();
    }

    // ---- delete ----

    @Test
    void deletingAPostRemovesItsCommentsAndVotesOnly() throws Exception {
        ForumPost other = savePost(1, 1);
        saveComment(other.getId(), COUPLE_ID);
        saveVote(other.getId(), VENDOR_ID);

        mockMvc.perform(as(delete(POSTS + post.getId()), COUPLE_ID, Role.COUPLE)).andExpect(status().isNoContent());

        mockMvc.perform(get(POSTS + post.getId())).andExpect(status().isNotFound());
        assertThat(postRepository.findAll()).extracting(ForumPost::getId).containsExactly(other.getId());
        assertThat(commentRepository.findAll()).extracting(ForumComment::getPostId).containsExactly(other.getId());
        assertThat(voteRepository.findAll()).extracting(ForumVote::getPostId).containsExactly(other.getId());

        // Already deleted in another tab
        mockMvc.perform(as(delete(POSTS + post.getId()), COUPLE_ID, Role.COUPLE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(ForumQueryService.POST_NOT_FOUND));
    }

    @Test
    void deletingACommentLowersTheReplyCount() throws Exception {
        mockMvc.perform(as(delete(COMMENTS + vendorComment.getId()), VENDOR_ID, Role.VENDOR))
                .andExpect(status().isNoContent());
        assertThat(replyCount()).isEqualTo(1);
        assertThat(commentRepository.findAll()).extracting(ForumComment::getId).containsExactly(coupleComment.getId());

        mockMvc.perform(as(delete(COMMENTS + vendorComment.getId()), VENDOR_ID, Role.VENDOR))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(ForumQueryService.COMMENT_NOT_FOUND));
        assertThat(replyCount()).isEqualTo(1);
    }

    @Test
    void deletingACommentManyTimesAtOnceCountsOnce() throws Exception {
        int requests = 8;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            for (int i = 0; i < requests; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return mockMvc.perform(as(delete(COMMENTS + vendorComment.getId()), VENDOR_ID, Role.VENDOR))
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
        }

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> result : results) {
            statuses.add(result.get());
        }
        assertThat(statuses).containsOnly(204, 404);
        assertThat(statuses).filteredOn(status -> status == 204).hasSize(1);
        assertThat(replyCount()).isEqualTo(1);
    }

    @Test
    void replyWhileThePostIsDeletedLeavesNoComment() throws Exception {
        // The author lookup runs after the post check and before the save, so the post disappears in between
        given(userService.findAccountById(COUPLE_ID)).willAnswer(call -> {
            postRepository.deleteById(post.getId());
            commentRepository.deleteByPostId(post.getId());
            return Optional.of(couple());
        });

        mockMvc.perform(json(post(POSTS + post.getId() + "/comments"), COUPLE_ID, Role.COUPLE, GOOD_COMMENT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(ForumQueryService.POST_NOT_FOUND));
        assertThat(commentRepository.count()).isZero();
    }

    // ---- who may do it ----

    @Test
    void someoneElseGets403() throws Exception {
        mockMvc.perform(json(put(POSTS + post.getId()), VENDOR_ID, Role.VENDOR, GOOD_POST))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(ForumWriteService.NOT_YOUR_POST));
        mockMvc.perform(as(delete(POSTS + post.getId()), VENDOR_ID, Role.VENDOR)).andExpect(status().isForbidden());

        // The post's author can't touch other people's replies either
        mockMvc.perform(json(put(COMMENTS + vendorComment.getId()), COUPLE_ID, Role.COUPLE, GOOD_COMMENT))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(ForumWriteService.NOT_YOUR_COMMENT));
        mockMvc.perform(as(delete(COMMENTS + vendorComment.getId()), COUPLE_ID, Role.COUPLE))
                .andExpect(status().isForbidden());
        assertNothingChanged();
    }

    @Test
    void adminGets403() throws Exception {
        mockMvc.perform(json(put(POSTS + post.getId()), ADMIN_ID, Role.ADMIN, GOOD_POST))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(delete(POSTS + post.getId()), ADMIN_ID, Role.ADMIN)).andExpect(status().isForbidden());
        mockMvc.perform(json(put(COMMENTS + coupleComment.getId()), ADMIN_ID, Role.ADMIN, GOOD_COMMENT))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(delete(COMMENTS + coupleComment.getId()), ADMIN_ID, Role.ADMIN))
                .andExpect(status().isForbidden());
        assertNothingChanged();
    }

    @Test
    void loggedOutGets401() throws Exception {
        mockMvc.perform(put(POSTS + post.getId()).contentType(MediaType.APPLICATION_JSON).content(GOOD_POST))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(POSTS + post.getId())).andExpect(status().isUnauthorized());
        mockMvc.perform(put(COMMENTS + coupleComment.getId()).contentType(MediaType.APPLICATION_JSON)
                .content(GOOD_COMMENT))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(COMMENTS + coupleComment.getId())).andExpect(status().isUnauthorized());
        assertNothingChanged();
    }

    @Test
    void unknownOrMalformedIdGives404() throws Exception {
        for (String id : new String[] { UNKNOWN_ID, "abc" }) {
            mockMvc.perform(json(put(POSTS + id), COUPLE_ID, Role.COUPLE, GOOD_POST)).andExpect(status().isNotFound());
            mockMvc.perform(as(delete(POSTS + id), COUPLE_ID, Role.COUPLE)).andExpect(status().isNotFound());
            mockMvc.perform(json(put(COMMENTS + id), COUPLE_ID, Role.COUPLE, GOOD_COMMENT))
                    .andExpect(status().isNotFound());
            mockMvc.perform(as(delete(COMMENTS + id), COUPLE_ID, Role.COUPLE)).andExpect(status().isNotFound());
        }
        assertNothingChanged();
    }

    // ---- helpers ----

    private void assertNothingChanged() {
        ForumPost saved = postRepository.findById(post.getId()).orElseThrow();
        assertThat(saved.getTitle()).isEqualTo("A test post");
        assertThat(saved.getBody()).isEqualTo("Body of a test post");
        assertThat(saved.getReplyCount()).isEqualTo(2);
        assertThat(commentRepository.findAll()).hasSize(2).extracting(ForumComment::getBody).containsOnly("A reply");
        assertThat(voteRepository.count()).isEqualTo(1);
    }

    private int replyCount() {
        return postRepository.findById(post.getId()).orElseThrow().getReplyCount();
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId, Role role) {
        return request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, long userId, Role role,
            String body) {
        return as(request, userId, role).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static UserAccount couple() {
        return new UserAccount(COUPLE_ID, "couple@example.com", "hash", Role.COUPLE, "Nimali Perera", true);
    }

    private ForumPost savePost(int replyCount, int voteScore) {
        ForumPost saved = new ForumPost();
        saved.setTitle("A test post");
        saved.setBody("Body of a test post");
        saved.setCategory(ForumCategory.COMMON_QUERIES);
        saved.setAuthorId(COUPLE_ID);
        saved.setAuthorName("Nimali Perera");
        saved.setAuthorRole(ForumAuthorRole.COUPLE);
        saved.setReplyCount(replyCount);
        saved.setVoteScore(voteScore);
        return postRepository.save(saved);
    }

    private ForumComment saveComment(String postId, long authorId) {
        ForumComment comment = new ForumComment();
        comment.setPostId(postId);
        comment.setBody("A reply");
        comment.setAuthorId(authorId);
        comment.setAuthorName("User " + authorId);
        comment.setAuthorRole(authorId == VENDOR_ID ? ForumAuthorRole.VENDOR : ForumAuthorRole.COUPLE);
        return commentRepository.save(comment);
    }

    private void saveVote(String postId, long userId) {
        ForumVote vote = new ForumVote();
        vote.setPostId(postId);
        vote.setUserId(userId);
        vote.setValue(1);
        voteRepository.save(vote);
    }
}
