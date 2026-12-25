package com.startmywedding.modules.forum.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.function.Supplier;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.AutoConfigureDataMongo;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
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
import com.startmywedding.modules.forum.service.ForumAdminService;
import com.startmywedding.modules.forum.service.ForumAuthorNames;
import com.startmywedding.modules.forum.service.ForumErrorCodes;
import com.startmywedding.modules.forum.service.ForumQueryService;
import com.startmywedding.modules.forum.service.ForumWriteService;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.dto.UserSummary;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// SMW-140: real HTTP -> security -> services -> throwaway Mongo
@WebMvcTest({ ForumAdminController.class, ForumController.class, ForumCommentController.class,
        MyForumPostController.class })
@AutoConfigureDataMongo
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, MongoConfig.class,
        ForumAdminService.class, ForumQueryService.class, ForumWriteService.class, ForumAuthorNames.class })
@TestPropertySource(properties = "jwt.secret=" + ForumApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class ForumAdminApiIntegrationTest {

    private static final String ADMIN_POSTS = "/api/v1/admin/forum/posts";
    private static final String ADMIN_COMMENTS = "/api/v1/admin/forum/comments/";
    private static final String POSTS = "/api/v1/forum/posts";
    private static final String COMMENTS = "/api/v1/forum/comments/";
    private static final String MY_POSTS = "/api/v1/me/forum/posts";
    private static final String UNKNOWN_ID = "6740a1c2e4b0f1a2b3c4d5ff";
    private static final String REASON = "{\"reason\": \"  Advertising  \"}";
    private static final String GOOD_POST = "{\"title\": \"New title\", \"body\": \"A new body text\"}";
    private static final String GOOD_COMMENT = "{\"body\": \"New reply\"}";
    private static final long AUTHOR = 1L;
    private static final long VENDOR = 2L;
    private static final long ADMIN = 3L;
    private static final long OTHER_ADMIN = 4L;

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
    private MongoTemplate mongoTemplate;

    @Autowired
    private ForumPostRepository postRepository;

    @Autowired
    private ForumCommentRepository commentRepository;

    @Autowired
    private ForumVoteRepository voteRepository;

    // By the author, with a reply and a vote by the vendor; kept stays visible
    private ForumPost post;
    private ForumPost kept;
    private ForumComment reply;

    @BeforeEach
    void setUp() {
        voteRepository.deleteAll();
        commentRepository.deleteAll();
        postRepository.deleteAll();
        kept = savePost("Kept flowers post", 0, 0);
        post = savePost("Spam flowers post", 1, 1);
        reply = new ForumComment();
        reply.setPostId(post.getId());
        reply.setBody("A reply");
        reply.setAuthorId(VENDOR);
        reply.setAuthorName("Silver Studio");
        reply.setAuthorRole(ForumAuthorRole.VENDOR);
        reply = commentRepository.save(reply);
        ForumVote vote = new ForumVote();
        vote.setPostId(post.getId());
        vote.setUserId(VENDOR);
        vote.setValue(1);
        voteRepository.save(vote);
        given(userService.findSummaries(any())).willReturn(Map.of(
                ADMIN, new UserSummary(ADMIN, "Site Admin", Role.ADMIN),
                OTHER_ADMIN, new UserSummary(OTHER_ADMIN, "Second Admin", Role.ADMIN)));
        given(userService.findAccountById(AUTHOR)).willReturn(Optional.of(
                new UserAccount(AUTHOR, "couple@example.com", "hash", Role.COUPLE, "Nimali Perera", true)));
    }

    // ---- who may use it ----

    @Test
    void everyEndpointIsForAdminsOnly() throws Exception {
        String one = ADMIN_POSTS + "/" + post.getId();
        List<Supplier<MockHttpServletRequestBuilder>> calls = List.of(() -> get(ADMIN_POSTS), () -> get(one),
                () -> get(one + "/comments"), () -> body(post(one + "/hide"), REASON), () -> post(one + "/show"),
                () -> delete(one), () -> delete(ADMIN_COMMENTS + reply.getId()));
        for (Supplier<MockHttpServletRequestBuilder> call : calls) {
            mockMvc.perform(call.get()).andExpect(status().isUnauthorized());
            mockMvc.perform(as(call.get(), AUTHOR, Role.COUPLE)).andExpect(status().isForbidden());
            mockMvc.perform(as(call.get(), VENDOR, Role.VENDOR)).andExpect(status().isForbidden());
        }
        assertThat(saved().isHidden()).isFalse();
        assertThat(commentRepository.count()).isEqualTo(1);
    }

    // ---- hide ----

    @Test
    void hidingSavesWhoWhenAndWhy() throws Exception {
        admin(body(post(ADMIN_POSTS + "/" + post.getId() + "/hide"), REASON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Body of Spam flowers post"))
                .andExpect(jsonPath("$.hidden.byName").value("Site Admin"))
                .andExpect(jsonPath("$.hidden.reason").value("Advertising"))
                .andExpect(jsonPath("$.hidden.at").isNotEmpty());
        assertThat(saved().getHiddenById()).isEqualTo(ADMIN);
        assertThat(saved().getHiddenAt()).isNotNull();
    }

    @Test
    void aHiddenPostIsGoneFromPublicListsSearchCategoryAndCounts() throws Exception {
        hide();
        for (String query : new String[] { "", "?q=flowers", "?category=COMMON_QUERIES", "?size=1",
                "?q=flowers&category=COMMON_QUERIES" }) {
            mockMvc.perform(get(POSTS + query))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.totalPages").value(1))
                    .andExpect(jsonPath("$.content[*].id", contains(kept.getId())));
        }
        // The public list is the same for the author and for admins
        mockMvc.perform(as(get(POSTS), AUTHOR, Role.COUPLE)).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(as(get(POSTS), ADMIN, Role.ADMIN)).andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void aHiddenPostIs404ForEveryoneElse() throws Exception {
        hide();
        String url = POSTS + "/" + post.getId();
        mockMvc.perform(get(url)).andExpect(status().isNotFound());
        mockMvc.perform(get(url + "/comments")).andExpect(status().isNotFound());
        mockMvc.perform(as(get(url), ADMIN, Role.ADMIN)).andExpect(status().isNotFound());
        for (MockHttpServletRequestBuilder call : List.of(get(url), get(url + "/comments"),
                body(post(url + "/comments"), GOOD_COMMENT), body(put(url + "/vote"), "{\"value\": -1}"),
                delete(url + "/vote"), body(put(url), GOOD_POST), delete(url),
                body(put(COMMENTS + reply.getId()), GOOD_COMMENT))) {
            mockMvc.perform(as(call, VENDOR, Role.VENDOR)).andExpect(status().isNotFound());
        }
        assertThat(saved().getReplyCount()).isEqualTo(1);
        assertThat(saved().getVoteScore()).isEqualTo(1);
        assertThat(voteRepository.count()).isEqualTo(1);
        assertThat(commentRepository.findAll()).extracting(ForumComment::getBody).containsExactly("A reply");

        // Your own reply can still be deleted
        mockMvc.perform(as(delete(COMMENTS + reply.getId()), VENDOR, Role.VENDOR)).andExpect(status().isNoContent());
        assertThat(saved().getReplyCount()).isZero();
    }

    @Test
    void theAuthorSeesItButNobodyCanReplyOrVote() throws Exception {
        hide();
        String url = POSTS + "/" + post.getId();
        author(get(MY_POSTS))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(post.getId()))
                .andExpect(jsonPath("$.content[0].hidden").value(true))
                .andExpect(jsonPath("$.content[0].hiddenReason").doesNotExist())
                .andExpect(jsonPath("$.content[1].hidden").value(false));
        author(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hidden").value(true))
                // The reason is for admins only
                .andExpect(content().string(not(containsString("Advertising"))));
        author(get(url + "/comments")).andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)));

        for (MockHttpServletRequestBuilder call : List.of(body(post(url + "/comments"), GOOD_COMMENT),
                body(put(url + "/vote"), "{\"value\": 1}"), delete(url + "/vote"))) {
            author(call).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ForumErrorCodes.FORUM_POST_HIDDEN));
        }
        assertThat(commentRepository.count()).isEqualTo(1);
        assertThat(voteRepository.count()).isEqualTo(1);
    }

    @Test
    void editingKeepsItHiddenAndTheAuthorCanDeleteIt() throws Exception {
        hide();
        String url = POSTS + "/" + post.getId();
        author(body(put(url), GOOD_POST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("New title"))
                .andExpect(jsonPath("$.hidden").value(true));
        mockMvc.perform(get(url)).andExpect(status().isNotFound());
        assertThat(saved().getHiddenReason()).isEqualTo("Advertising");

        author(delete(url)).andExpect(status().isNoContent());
        assertThat(postRepository.findAll()).extracting(ForumPost::getId).containsExactly(kept.getId());
    }

    @Test
    void aBadReasonGives400() throws Exception {
        String url = ADMIN_POSTS + "/" + post.getId() + "/hide";
        for (String reason : new String[] { "", "   ", "a".repeat(201) }) {
            admin(body(post(url), "{\"reason\": \"" + reason + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"));
        }
        assertThat(saved().isHidden()).isFalse();
        admin(body(post(url), "{\"reason\": \"" + "a".repeat(200) + "\"}")).andExpect(status().isOk());
    }

    @Test
    void hidingTwiceKeepsTheFirstReason() throws Exception {
        hide();
        mockMvc.perform(as(body(post(ADMIN_POSTS + "/" + post.getId() + "/hide"), "{\"reason\": \"Rude\"}"),
                OTHER_ADMIN, Role.ADMIN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ForumErrorCodes.FORUM_POST_ALREADY_HIDDEN));
        assertThat(saved().getHiddenReason()).isEqualTo("Advertising");
        assertThat(saved().getHiddenById()).isEqualTo(ADMIN);
    }

    @Test
    void adminsHidingAtTheSameMomentOnlyOneWins() throws Exception {
        List<Integer> statuses = atOnce(8, i -> body(post(ADMIN_POSTS + "/" + post.getId() + "/hide"),
                "{\"reason\": \"Reason " + i + "\"}"));
        assertThat(statuses).containsOnly(200, 409);
        assertThat(statuses).filteredOn(status -> status == 200).hasSize(1);
        int winner = statuses.indexOf(200);
        assertThat(saved().getHiddenReason()).isEqualTo("Reason " + winner);
    }

    // ---- show again ----

    @Test
    void showingAgainBringsBackThePostWithItsRepliesAndVotes() throws Exception {
        hide();
        String url = ADMIN_POSTS + "/" + post.getId() + "/show";
        admin(post(url)).andExpect(status().isOk()).andExpect(jsonPath("$.hidden").isEmpty());
        // Again is fine
        admin(post(url)).andExpect(status().isOk());

        mockMvc.perform(get(POSTS)).andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(as(get(POSTS + "/" + post.getId()), VENDOR, Role.VENDOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.replyCount").value(1))
                .andExpect(jsonPath("$.voteScore").value(1))
                .andExpect(jsonPath("$.myVote").value(1))
                .andExpect(jsonPath("$.hidden").value(false));
        author(body(post(POSTS + "/" + post.getId() + "/comments"), GOOD_COMMENT)).andExpect(status().isCreated());
        assertThat(rawPost(post.getId())).doesNotContainKeys("hiddenAt", "hiddenById", "hiddenReason");
    }

    // ---- posts from before SMW-140 ----

    @Test
    void anOldPostWithoutTheNewFieldsIsVisibleAndCanBeHidden() throws Exception {
        ObjectId oldId = new ObjectId();
        mongoTemplate.getCollection("forum_posts").insertOne(new Document("_id", oldId)
                .append("title", "Old flowers post").append("body", "Written before the update")
                .append("category", "COMMON_QUERIES").append("authorId", AUTHOR).append("authorName", "Nimali Perera")
                .append("authorRole", "COUPLE").append("replyCount", 0).append("voteScore", 0)
                .append("createdAt", new Date()).append("updatedAt", new Date()));

        mockMvc.perform(get(POSTS + "?q=old flowers")).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get(POSTS + "/" + oldId)).andExpect(status().isOk());
        admin(get(ADMIN_POSTS + "?visibility=HIDDEN")).andExpect(jsonPath("$.totalElements").value(0));

        admin(body(post(ADMIN_POSTS + "/" + oldId + "/hide"), REASON)).andExpect(status().isOk());
        mockMvc.perform(get(POSTS + "/" + oldId)).andExpect(status().isNotFound());
        // isHidden() is only a check in Java, never a stored field
        assertThat(rawPost(oldId.toHexString())).containsKey("hiddenAt").doesNotContainKey("hidden");
        assertThat(rawPost(kept.getId())).doesNotContainKeys("hidden", "hiddenAt");
    }

    // ---- admin lists ----

    @Test
    void theAdminListFiltersByVisibilitySearchAndCategory() throws Exception {
        hide();
        admin(get(ADMIN_POSTS))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[*].id", contains(post.getId(), kept.getId())))
                .andExpect(jsonPath("$.content[0].hidden.byName").value("Site Admin"))
                .andExpect(jsonPath("$.content[0].hidden.reason").value("Advertising"))
                .andExpect(jsonPath("$.content[1].hidden").isEmpty());
        admin(get(ADMIN_POSTS + "?visibility=HIDDEN&q=flowers&category=COMMON_QUERIES"))
                .andExpect(jsonPath("$.content[*].id", contains(post.getId())));
        admin(get(ADMIN_POSTS + "?visibility=VISIBLE")).andExpect(jsonPath("$.content[*].id", contains(kept.getId())));
        admin(get(ADMIN_POSTS + "?visibility=HIDDEN&q=kept")).andExpect(jsonPath("$.totalElements").value(0));
        admin(get(ADMIN_POSTS + "?category=VENDOR_REVIEWS")).andExpect(jsonPath("$.totalElements").value(0));

        for (String bad : new String[] { "?visibility=GONE", "?category=NOPE", "?page=-1", "?size=51",
                "?q=" + "a".repeat(101) }) {
            admin(get(ADMIN_POSTS + bad)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void adminsReadAHiddenPostAndItsReplies() throws Exception {
        hide();
        admin(get(ADMIN_POSTS + "/" + post.getId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Body of Spam flowers post"));
        admin(get(ADMIN_POSTS + "/" + post.getId() + "/comments")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains(reply.getId())));
    }

    // ---- remove ----

    @Test
    void removingAPostTakesItsRepliesAndVotes() throws Exception {
        hide();
        admin(delete(ADMIN_POSTS + "/" + post.getId())).andExpect(status().isNoContent());
        assertThat(postRepository.findAll()).extracting(ForumPost::getId).containsExactly(kept.getId());
        assertThat(commentRepository.count()).isZero();
        assertThat(voteRepository.count()).isZero();

        admin(delete(ADMIN_POSTS + "/" + post.getId())).andExpect(status().isNotFound());
        admin(body(post(ADMIN_POSTS + "/" + post.getId() + "/hide"), REASON)).andExpect(status().isNotFound());
        admin(post(ADMIN_POSTS + "/" + post.getId() + "/show")).andExpect(status().isNotFound());
    }

    @Test
    void removingAReplyManyTimesAtOnceCountsOnce() throws Exception {
        List<Integer> statuses = atOnce(8, i -> delete(ADMIN_COMMENTS + reply.getId()));
        assertThat(statuses).containsOnly(204, 404);
        assertThat(statuses).filteredOn(status -> status == 204).hasSize(1);
        assertThat(saved().getReplyCount()).isZero();
        assertThat(commentRepository.count()).isZero();
    }

    @Test
    void unknownOrMalformedIdGives404() throws Exception {
        for (String id : new String[] { UNKNOWN_ID, "abc" }) {
            for (MockHttpServletRequestBuilder call : List.of(get(ADMIN_POSTS + "/" + id),
                    get(ADMIN_POSTS + "/" + id + "/comments"), body(post(ADMIN_POSTS + "/" + id + "/hide"), REASON),
                    post(ADMIN_POSTS + "/" + id + "/show"), delete(ADMIN_POSTS + "/" + id),
                    delete(ADMIN_COMMENTS + id))) {
                admin(call).andExpect(status().isNotFound());
            }
        }
    }

    // ---- helpers ----

    private void hide() throws Exception {
        admin(body(post(ADMIN_POSTS + "/" + post.getId() + "/hide"), REASON)).andExpect(status().isOk());
    }

    private ForumPost saved() {
        return postRepository.findById(post.getId()).orElseThrow();
    }

    private Document rawPost(String id) {
        return mongoTemplate.getCollection("forum_posts").find(new Document("_id", new ObjectId(id))).first();
    }

    // Statuses in the order of the requests
    private List<Integer> atOnce(int requests, IntFunction<MockHttpServletRequestBuilder> request) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            for (int i = 0; i < requests; i++) {
                MockHttpServletRequestBuilder call = request.apply(i);
                results.add(pool.submit(() -> {
                    start.await();
                    return admin(call).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
        }
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> result : results) {
            statuses.add(result.get());
        }
        return statuses;
    }

    private ResultActions admin(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(as(request, ADMIN, Role.ADMIN));
    }

    private ResultActions author(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(as(request, AUTHOR, Role.COUPLE));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId, Role role) {
        return request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role));
    }

    private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, String json) {
        return request.contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private ForumPost savePost(String title, int replyCount, int voteScore) {
        ForumPost created = new ForumPost();
        created.setTitle(title);
        created.setBody("Body of " + title);
        created.setCategory(ForumCategory.COMMON_QUERIES);
        created.setAuthorId(AUTHOR);
        created.setAuthorName("Nimali Perera");
        created.setAuthorRole(ForumAuthorRole.COUPLE);
        created.setReplyCount(replyCount);
        created.setVoteScore(voteScore);
        return postRepository.save(created);
    }
}
