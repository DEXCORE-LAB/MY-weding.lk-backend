package com.startmywedding.modules.forum.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

import com.startmywedding.common.config.MongoConfig;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.forum.document.ForumAuthorRole;
import com.startmywedding.modules.forum.document.ForumCategory;
import com.startmywedding.modules.forum.document.ForumComment;
import com.startmywedding.modules.forum.document.ForumPost;
import com.startmywedding.modules.forum.repository.ForumCommentRepository;
import com.startmywedding.modules.forum.repository.ForumPostRepository;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// Runs the seeder against a throwaway Mongo; UserService is a mock, so no MySQL is needed
@DataMongoTest
@Import(MongoConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class DevForumSeederTest {

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8.0");

    @Autowired
    private ForumPostRepository postRepository;

    @Autowired
    private ForumCommentRepository commentRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    private UserService userService;
    private VendorQueryService vendorQueryService;
    private DevForumSeeder seeder;

    @BeforeEach
    void setUp() {
        commentRepository.deleteAll();
        postRepository.deleteAll();
        userService = mock(UserService.class);
        vendorQueryService = mock(VendorQueryService.class);
        // Built by hand, so @Profile("dev") and the startup event aren't needed here
        seeder = new DevForumSeeder(userService, new ForumAuthorNames(vendorQueryService), postRepository,
                commentRepository, mongoTemplate);
    }

    @Test
    void seedsFourPostsPerCategoryWithMatchingReplyCounts() {
        demoUsersExist();

        seeder.seed();

        List<ForumPost> posts = postRepository.findAll();
        assertThat(posts).hasSize(DevForumSeeder.POSTS.size()).hasSize(16);
        Map<ForumCategory, Long> perCategory = posts.stream()
                .collect(Collectors.groupingBy(ForumPost::getCategory, Collectors.counting()));
        assertThat(perCategory).containsOnlyKeys(ForumCategory.values()).allSatisfy((category, count) ->
                assertThat(count).isEqualTo(4));

        for (ForumPost post : posts) {
            List<ForumComment> comments = commentsOf(post);
            assertThat(comments).isNotEmpty();
            assertThat(post.getReplyCount()).as(post.getTitle()).isEqualTo(comments.size());
        }
        assertThat(commentRepository.count()).isEqualTo(
                DevForumSeeder.POSTS.stream().mapToInt(p -> p.comments().size()).sum());
        // Some bodies are long enough for the list to show a cut excerpt
        assertThat(posts).anySatisfy(p -> assertThat(p.getBody().length()).isGreaterThan(200));
    }

    @Test
    void authorsComeFromTheDemoUsersAndVendorsShowTheirBusinessName() {
        demoUsersExist();

        seeder.seed();

        for (ForumPost post : postRepository.findAll()) {
            if (post.getCategory() == ForumCategory.VENDOR_DISCUSSIONS) {
                assertThat(post.getAuthorRole()).isEqualTo(ForumAuthorRole.VENDOR);
                assertThat(post.getAuthorName()).isEqualTo(businessName(post.getAuthorId() - 100));
            } else {
                assertThat(post.getAuthorRole()).isEqualTo(ForumAuthorRole.COUPLE);
                assertThat(post.getAuthorName()).isEqualTo("Demo Couple");
                assertThat(post.getAuthorId()).isEqualTo(100L);
            }
        }
        // Caterer, photographer, decorator and band start the vendor discussions
        assertThat(postRepository.findAll().stream()
                .filter(p -> p.getCategory() == ForumCategory.VENDOR_DISCUSSIONS)
                .map(ForumPost::getAuthorId))
                .containsExactlyInAnyOrder(112L, 104L, 109L, 118L);
        assertThat(commentRepository.findAll()).allSatisfy(c -> {
            if (c.getAuthorRole() == ForumAuthorRole.COUPLE) {
                assertThat(c.getAuthorName()).isEqualTo("Demo Couple");
            } else {
                assertThat(c.getAuthorName()).isEqualTo(businessName(c.getAuthorId() - 100));
            }
        });
        // Couples never need a vendor lookup
        verify(vendorQueryService, never()).findBusinessNameByUserId(100L);
    }

    @Test
    void vendorWithoutABusinessProfileKeepsTheUserNameAndIsStillSeeded() {
        demoUsersExist();
        when(vendorQueryService.findBusinessNameByUserId(112L)).thenReturn(Optional.empty());

        seeder.seed();

        assertThat(postRepository.count()).isEqualTo(16);
        assertThat(postRepository.findAll()).filteredOn(p -> p.getAuthorId() == 112L).isNotEmpty()
                .allSatisfy(p -> assertThat(p.getAuthorName()).isEqualTo(vendorName(12)));
        // Everyone else still gets their business name
        assertThat(commentRepository.findAll())
                .filteredOn(c -> c.getAuthorRole() == ForumAuthorRole.VENDOR && c.getAuthorId() != 112L)
                .allSatisfy(c -> assertThat(c.getAuthorName()).isEqualTo(businessName(c.getAuthorId() - 100)));
    }

    @Test
    void onlyApprovedVendorsAreUsedNeverThePendingOnes() {
        assertThat(DevForumSeeder.vendorNumbers()).containsExactly(1, 4, 5, 9, 10, 12, 13, 14, 17, 18, 19, 24);
        demoUsersExist();
        // Even if the pending vendors exist, the seeder must not touch them
        for (int pending : new int[] { 25, 26 }) {
            when(userService.findAccountByEmail(DevForumSeeder.vendorEmail(pending))).thenReturn(Optional.of(
                    account(100L + pending, DevForumSeeder.vendorEmail(pending), Role.VENDOR, vendorName(pending))));
        }

        seeder.seed();

        verify(userService, never()).findAccountByEmail(DevForumSeeder.vendorEmail(25));
        verify(userService, never()).findAccountByEmail(DevForumSeeder.vendorEmail(26));
        Set<Long> pendingIds = Set.of(125L, 126L);
        assertThat(postRepository.findAll()).noneSatisfy(p -> assertThat(pendingIds).contains(p.getAuthorId()));
        assertThat(commentRepository.findAll()).noneSatisfy(c -> assertThat(pendingIds).contains(c.getAuthorId()));
        assertThat(postRepository.count()).isEqualTo(16);
    }

    @Test
    void datesAreSpreadOutAndCommentsComeAfterTheirPost() {
        demoUsersExist();
        Instant start = Instant.now();

        seeder.seed();

        List<ForumPost> posts = postRepository.findAll();
        List<Instant> postDates = posts.stream().map(ForumPost::getCreatedAt).toList();
        assertThat(postDates).doesNotHaveDuplicates().allSatisfy(d -> assertThat(d).isBefore(start));
        Instant oldest = postDates.stream().min(Instant::compareTo).orElseThrow();
        Instant newest = postDates.stream().max(Instant::compareTo).orElseThrow();
        assertThat(Duration.between(oldest, newest)).isGreaterThan(Duration.ofDays(20));

        for (ForumPost post : posts) {
            assertThat(post.getUpdatedAt()).isEqualTo(post.getCreatedAt());
            for (ForumComment comment : commentsOf(post)) {
                assertThat(comment.getCreatedAt()).isAfter(post.getCreatedAt()).isBefore(start);
                assertThat(comment.getUpdatedAt()).isEqualTo(comment.getCreatedAt());
            }
        }
    }

    @Test
    void secondRunSkips() {
        demoUsersExist();
        seeder.seed();
        long posts = postRepository.count();
        long comments = commentRepository.count();

        seeder.seed();

        assertThat(postRepository.count()).isEqualTo(posts);
        assertThat(commentRepository.count()).isEqualTo(comments);
    }

    @Test
    void existingPostsMeanNoSeedAndNoUserLookups() {
        ForumPost existing = new ForumPost();
        existing.setTitle("Real post");
        postRepository.save(existing);

        seeder.seed();

        assertThat(postRepository.count()).isEqualTo(1);
        assertThat(commentRepository.count()).isZero();
        verifyNoInteractions(userService, vendorQueryService);
    }

    @Test
    void missingDemoUsersMeanNoSeed() {
        when(userService.findAccountByEmail(anyString())).thenReturn(Optional.empty());

        seeder.seed();

        assertThat(postRepository.count()).isZero();
        assertThat(commentRepository.count()).isZero();
    }

    @Test
    void oneMissingVendorMeansNoSeed() {
        demoUsersExist();
        when(userService.findAccountByEmail(DevForumSeeder.vendorEmail(24))).thenReturn(Optional.empty());

        seeder.seed();

        assertThat(postRepository.count()).isZero();
    }

    @Test
    void demoEmailWithTheWrongRoleMeansNoSeed() {
        demoUsersExist();
        when(userService.findAccountByEmail(DevForumSeeder.COUPLE_EMAIL))
                .thenReturn(Optional.of(account(100L, DevForumSeeder.COUPLE_EMAIL, Role.VENDOR, "Not A Couple")));

        seeder.seed();

        assertThat(postRepository.count()).isZero();
    }

    // ---- helpers ----

    private void demoUsersExist() {
        when(userService.findAccountByEmail(DevForumSeeder.COUPLE_EMAIL))
                .thenReturn(Optional.of(account(100L, DevForumSeeder.COUPLE_EMAIL, Role.COUPLE, "Demo Couple")));
        // The 12 approved vendors the demo data uses; user id = 100 + vendor number
        for (int number : DevForumSeeder.vendorNumbers()) {
            String email = DevForumSeeder.vendorEmail(number);
            when(userService.findAccountByEmail(email)).thenReturn(Optional.of(
                    account(100L + number, email, Role.VENDOR, vendorName(number))));
            when(vendorQueryService.findBusinessNameByUserId(100L + number))
                    .thenReturn(Optional.of(businessName(number)));
        }
    }

    // User name of a demo vendor
    private static String vendorName(long number) {
        return String.format("Demo Vendor %02d", number);
    }

    // Business name of a demo vendor
    private static String businessName(long number) {
        return String.format("Business %02d", number);
    }

    private static UserAccount account(Long id, String email, Role role, String fullName) {
        return new UserAccount(id, email, "not-a-real-hash", role, fullName, true);
    }

    private List<ForumComment> commentsOf(ForumPost post) {
        return commentRepository.findAll().stream().filter(c -> post.getId().equals(c.getPostId())).toList();
    }
}
