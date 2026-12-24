package com.startmywedding.modules.gallery.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.common.storage.StorageConfig;
import com.startmywedding.modules.booking.service.BookingDirectory;
import com.startmywedding.modules.booking.service.BookingTestData;
import com.startmywedding.modules.gallery.service.CoupleGalleryService;
import com.startmywedding.modules.gallery.service.GalleryCovers;
import com.startmywedding.modules.gallery.service.GalleryFileCleaner;
import com.startmywedding.modules.gallery.service.GalleryPhotoService;
import com.startmywedding.modules.gallery.service.GalleryPhotoWriter;
import com.startmywedding.modules.gallery.service.GalleryQueryService;
import com.startmywedding.modules.gallery.service.GalleryReviewService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;

/**
 * Admin review and the public gallery (SMW-137) on a real MySQL with the real security, services and local
 * file storage. Couples post through the real API. Every call commits; the rows are deleted afterwards.
 */
@WebMvcTest({ GalleryAdminController.class, GalleryController.class, CoupleGalleryController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class, StorageConfig.class,
        CoupleGalleryService.class, GalleryPhotoService.class, GalleryPhotoWriter.class, GalleryFileCleaner.class,
        GalleryReviewService.class, GalleryQueryService.class, GalleryCovers.class, BookingDirectory.class,
        WeddingDetailsService.class, UserService.class })
@TestPropertySource(properties = {
        "jwt.secret=" + CoupleGalleryControllerTest.TEST_SECRET,
        "app.storage.type=local" })
@Testcontainers(disabledWithoutDocker = true)
class GalleryReviewApiIntegrationTest {

    private static final String COUPLE = "/api/v1/couple/gallery";
    private static final String ADMIN = "/api/v1/admin/gallery/submissions";
    private static final String PUBLIC = "/api/v1/gallery/posts";
    private static final LocalDate WEDDING_DATE = LocalDate.of(2027, 3, 14);

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TempDir
    static Path uploads;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.local.root-dir", () -> uploads.toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private BookingTestData data;
    private Long vendor;
    private Long couple;
    private Long admin;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new BookingTestData(jdbc);
        vendor = data.vendor("PHOTOGRAPHER");
        couple = readyCouple("Nethmi", "Ravindu");
        // Any user row works as the reviewer; the token decides the role
        admin = data.couple();
    }

    @AfterEach
    void cleanUp() throws IOException {
        data.cleanUp();
        for (Path file : storedFiles()) {
            Files.delete(file);
        }
    }

    // ---- Who can do what ----

    @Test
    void adminEndpointsNeedAnAdmin() throws Exception {
        for (String path : List.of(ADMIN, ADMIN + "/1")) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post(ADMIN + "/1/approve")).andExpect(status().isUnauthorized());
        mockMvc.perform(post(ADMIN + "/1/reject")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "COUPLE", "VENDOR" })
    void otherRolesCannotReview(Role role) throws Exception {
        long submission = submit(couple, "Story", upload(couple));
        mockMvc.perform(get(ADMIN).header(HttpHeaders.AUTHORIZATION, bearer(couple, role)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(ADMIN + "/" + submission + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, bearer(couple, role)))
                .andExpect(status().isForbidden());
        assertThat(statusOf(submission)).isEqualTo("PENDING");
    }

    // ---- Public ----

    @Test
    void waitingAndRejectedPostsAreNeverPublic() throws Exception {
        long submission = submit(couple, "Secret story", upload(couple));
        long postId = postId(couple);
        assertNothingPublic(postId);

        reject(submission, "Blurry").andExpect(status().isOk());
        assertNothingPublic(postId);
    }

    @Test
    void anApprovedPostIsPublicWithoutALogin() throws Exception {
        long first = upload(couple);
        long second = upload(couple);
        long submission = submit(couple, "Our story", second, first);
        approve(submission).andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedAt").value(notNullValue()))
                .andExpect(jsonPath("$.published").value(nullValue()));
        assertThat(jdbc.queryForObject("SELECT reviewed_by_user_id FROM gallery_post_version WHERE id = ?",
                Long.class, submission)).isEqualTo(admin);

        long postId = postId(couple);
        mockMvc.perform(get(PUBLIC)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(postId))
                .andExpect(jsonPath("$.content[0].brideName").value("Nethmi"))
                .andExpect(jsonPath("$.content[0].groomName").value("Ravindu"))
                .andExpect(jsonPath("$.content[0].weddingDate").value("2027-03-14"))
                .andExpect(jsonPath("$.content[0].district").value("KANDY"))
                .andExpect(jsonPath("$.content[0].style").value("GARDEN"))
                // The cover is the couple's first photo, not the first upload
                .andExpect(jsonPath("$.content[0].coverUrl", containsString(key(second))));
        mockMvc.perform(get(PUBLIC + "/" + postId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(postId))
                .andExpect(jsonPath("$.story").value("Our story"))
                .andExpect(jsonPath("$.photoUrls", contains(containsString(key(second)), containsString(key(first)))))
                .andExpect(jsonPath("$.status").doesNotExist())
                .andExpect(jsonPath("$.reviewedAt").doesNotExist());
        // The couple gets the same id for the public link
        mockMvc.perform(get(COUPLE + "/post").header(HttpHeaders.AUTHORIZATION, bearer(couple, Role.COUPLE)))
                .andExpect(jsonPath("$.postId").value(postId));
    }

    @Test
    void aWaitingEditStaysOutOfThePublicPages() throws Exception {
        approve(submit(couple, "Old story", upload(couple))).andExpect(status().isOk());
        long newPhoto = upload(couple);
        submit(couple, "New story", newPhoto);

        String detail = body(get(PUBLIC + "/" + postId(couple)));
        String list = body(get(PUBLIC));
        assertThat(detail).contains("Old story").doesNotContain("New story").doesNotContain(key(newPhoto));
        assertThat(list).doesNotContain(key(newPhoto));
    }

    @Test
    void publicListIsPagedWithTheLatestApprovalFirst() throws Exception {
        Long other = readyCouple("Amaya", "Kasun");
        long firstSubmitted = submit(couple, "One", upload(couple));
        long secondSubmitted = submit(other, "Two", upload(other));
        approve(secondSubmitted).andExpect(status().isOk());
        approve(firstSubmitted).andExpect(status().isOk());

        mockMvc.perform(get(PUBLIC).param("size", "1"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].brideName").value("Nethmi"))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.last").value(false));
        mockMvc.perform(get(PUBLIC).param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.content[0].brideName").value("Amaya"))
                .andExpect(jsonPath("$.last").value(true));
        mockMvc.perform(get(PUBLIC).param("size", "51")).andExpect(status().isBadRequest());
        mockMvc.perform(get(PUBLIC).param("page", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void anEmptyGalleryIs200AndADeletedPostIsGone() throws Exception {
        mockMvc.perform(get(PUBLIC)).andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));
        approve(submit(couple, "Story", upload(couple))).andExpect(status().isOk());
        long postId = postId(couple);
        mockMvc.perform(delete(COUPLE + "/post").header(HttpHeaders.AUTHORIZATION, bearer(couple, Role.COUPLE)))
                .andExpect(status().isNoContent());
        assertNothingPublic(postId);
    }

    @Test
    void aPublishedPostStaysPublicWhenTheBookingIsCancelled() throws Exception {
        approve(submit(couple, "Story", upload(couple))).andExpect(status().isOk());
        jdbc.update("UPDATE booking SET status = 'CANCELLED', cancelled_by = 'COUPLE' WHERE couple_user_id = ?",
                couple);
        mockMvc.perform(get(PUBLIC + "/" + postId(couple))).andExpect(status().isOk());
    }

    // ---- Admin ----

    @Test
    void listFiltersByStatusWithTheNewestFirst() throws Exception {
        Long other = readyCouple("Amaya", "Kasun");
        long approved = submit(couple, "One", upload(couple));
        approve(approved).andExpect(status().isOk());
        long cover = upload(couple);
        long edit = submit(couple, "Edit", cover);
        long rejected = submit(other, "Two", upload(other));
        reject(rejected, "Blurry").andExpect(status().isOk());

        adminGet(ADMIN).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) rejected, (int) edit, (int) approved)));
        adminGet(ADMIN + "?status=PENDING")
                .andExpect(jsonPath("$.content[*].id", contains((int) edit)))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].coverUrl", containsString(key(cover))))
                .andExpect(jsonPath("$.content[0].submittedAt").value(notNullValue()));
        adminGet(ADMIN + "?status=REJECTED").andExpect(jsonPath("$.content[*].id", contains((int) rejected)));
        adminGet(ADMIN + "?status=OTHER").andExpect(status().isBadRequest());
        adminGet(ADMIN + "?size=51").andExpect(status().isBadRequest());
    }

    @Test
    void detailShowsTheEditNextToThePublicVersion() throws Exception {
        approve(submit(couple, "Old story", upload(couple))).andExpect(status().isOk());
        long edit = submit(couple, "New story", upload(couple));

        adminGet(ADMIN + "/" + edit).andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.story").value("New story"))
                .andExpect(jsonPath("$.reviewedAt").value(nullValue()))
                .andExpect(jsonPath("$.published.story").value("Old story"))
                .andExpect(jsonPath("$.published.photos", hasSize(1)));
        adminGet(ADMIN + "/999999").andExpect(status().isNotFound());
    }

    @Test
    void approvingAnEditReplacesThePublicVersionAndItsUnusedPhotos() throws Exception {
        long kept = upload(couple);
        long dropped = upload(couple);
        long old = submit(couple, "Old story", kept, dropped);
        approve(old).andExpect(status().isOk());
        long postId = postId(couple);
        String droppedKey = key(dropped);
        long added = upload(couple);
        long edit = submit(couple, "New story", added, kept);
        // Uploaded for a later edit: approving must not delete it
        long unused = upload(couple);

        approve(edit).andExpect(status().isOk());

        mockMvc.perform(get(PUBLIC + "/" + postId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.story").value("New story"))
                .andExpect(jsonPath("$.photoUrls",
                        contains(containsString(key(added)), containsString(key(kept)))));
        assertThat(jdbc.queryForList("SELECT id FROM gallery_photo ORDER BY id", Long.class))
                .containsExactly(kept, added, unused);
        assertThat(storedFiles()).hasSize(3).noneMatch(file -> droppedKey.endsWith(file.getFileName().toString()));
        adminGet(ADMIN + "/" + old).andExpect(status().isNotFound());
    }

    @Test
    void rejectingAnEditKeepsThePublicVersionAndTellsTheCoupleWhy() throws Exception {
        approve(submit(couple, "Old story", upload(couple))).andExpect(status().isOk());
        long edit = submit(couple, "New story", upload(couple));

        reject(edit, "  Blurry photo ").andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.status").value("REJECTED"))
                .andExpect(jsonPath("$.submission.rejectReason").value("Blurry photo"));

        mockMvc.perform(get(PUBLIC + "/" + postId(couple))).andExpect(jsonPath("$.story").value("Old story"));
        mockMvc.perform(get(COUPLE + "/post").header(HttpHeaders.AUTHORIZATION, bearer(couple, Role.COUPLE)))
                .andExpect(jsonPath("$.published.story").value("Old story"))
                .andExpect(jsonPath("$.submission.rejectReason").value("Blurry photo"));
        assertThat(storedFiles()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"reason\":null}", "{\"reason\":\"   \"}" })
    void rejectingNeedsAReason(String json) throws Exception {
        long submission = submit(couple, "Story", upload(couple));
        rejectRaw(submission, json).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.code").doesNotExist());
        assertThat(statusOf(submission)).isEqualTo("PENDING");
    }

    @Test
    void theReasonCanHave500CharactersButNotMore() throws Exception {
        long submission = submit(couple, "Story", upload(couple));
        reject(submission, "a".repeat(501)).andExpect(status().isBadRequest());
        reject(submission, "a".repeat(500)).andExpect(status().isOk());
    }

    @Test
    void aReviewedSubmissionCannotBeReviewedAgain() throws Exception {
        long approved = submit(couple, "Story", upload(couple));
        approve(approved).andExpect(status().isOk());
        for (ResultActions again : List.of(approve(approved), reject(approved, "No"))) {
            again.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GALLERY_ALREADY_REVIEWED"));
        }
        long rejected = submit(couple, "Edit", upload(couple));
        reject(rejected, "No").andExpect(status().isOk());
        approve(rejected).andExpect(status().isConflict());
        assertThat(statusOf(rejected)).isEqualTo("REJECTED");
    }

    @Test
    void anAdminCannotReviewAVersionTheCoupleHasReplaced() throws Exception {
        long photo = upload(couple);
        long seen = submit(couple, "Seen by the admin", photo);
        long replacement = submit(couple, "Never seen", photo);

        approve(seen).andExpect(status().isNotFound());
        reject(seen, "No").andExpect(status().isNotFound());
        assertThat(statusOf(replacement)).isEqualTo("PENDING");
        assertNothingPublic(postId(couple));
    }

    // ---- At the same moment ----

    @RepeatedTest(5)
    void ofTwoAdminsAtTheSameMomentOnlyOneSucceeds() throws Exception {
        approve(submit(couple, "Old story", upload(couple))).andExpect(status().isOk());
        long edit = submit(couple, "New story", upload(couple));

        List<Integer> statuses = together(() -> statusCode(approve(edit)), () -> statusCode(reject(edit, "No")));

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        boolean approved = statuses.get(0) == 200;
        assertThat(statusOf(edit)).isEqualTo(approved ? "APPROVED" : "REJECTED");
        mockMvc.perform(get(PUBLIC + "/" + postId(couple)))
                .andExpect(jsonPath("$.story").value(approved ? "New story" : "Old story"));
        assertThat(storedFiles()).hasSize(approved ? 1 : 2);
    }

    @RepeatedTest(3)
    void twoApprovalsAtTheSameMomentGiveOneConflict() throws Exception {
        long submission = submit(couple, "Story", upload(couple));
        assertThat(together(() -> statusCode(approve(submission)), () -> statusCode(approve(submission))))
                .containsExactlyInAnyOrder(200, 409);
    }

    @RepeatedTest(3)
    void anApprovalNeverPublishesAnEditMadeAtTheSameMoment() throws Exception {
        long photo = upload(couple);
        long seen = submit(couple, "Seen", photo);

        List<Integer> statuses = together(() -> statusCode(approve(seen)),
                () -> statusCode(save(couple, "Not seen", photo)));

        assertThat(statuses.get(0)).isIn(200, 404);
        assertThat(statuses.get(1)).isEqualTo(200);
        if (statuses.get(0) == 200) {
            mockMvc.perform(get(PUBLIC + "/" + postId(couple))).andExpect(jsonPath("$.story").value("Seen"));
        } else {
            assertNothingPublic(postId(couple));
        }
    }

    @SafeVarargs
    private static List<Integer> together(Callable<Integer>... calls) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(calls.length);
        CyclicBarrier start = new CyclicBarrier(calls.length);
        try {
            List<Future<Integer>> results = Arrays.stream(calls).map(call -> pool.submit(() -> {
                start.await();
                return call.call();
            })).toList();
            return List.of(results.get(0).get(), results.get(1).get());
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- Helpers ----

    private void assertNothingPublic(long postId) throws Exception {
        mockMvc.perform(get(PUBLIC)).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Nethmi"))))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get(PUBLIC + "/" + postId)).andExpect(status().isNotFound());
    }

    // Names, date, district and one PENDING booking
    private Long readyCouple(String bride, String groom) {
        Long id = data.coupleWithDate(WEDDING_DATE);
        data.setCoupleNames(id, bride, groom);
        jdbc.update("UPDATE wedding_details SET district = 'KANDY' WHERE couple_user_id = ?", id);
        jdbc.update("""
                INSERT INTO booking (couple_user_id, package_id, vendor_id, status, package_name, price,
                                     booking_fee_percent, booking_fee, vendor_business_name, category_code,
                                     wedding_date, created_at, updated_at)
                VALUES (?, ?, ?, 'PENDING', 'Gold', 1000, 15, 150, 'Test Studio', 'PHOTOGRAPHER', ?, now(6), now(6))
                """, id, data.publishedPackage(vendor), vendor, WEDDING_DATE);
        return id;
    }

    private long upload(Long coupleId) throws Exception {
        // Only the first bytes matter
        byte[] jpeg = Arrays.copyOf(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 }, 64);
        mockMvc.perform(multipart(COUPLE + "/photos").file(new MockMultipartFile("file", "a.jpg", "image/jpeg", jpeg))
                .header(HttpHeaders.AUTHORIZATION, bearer(coupleId, Role.COUPLE))).andExpect(status().isCreated());
        return jdbc.queryForObject("SELECT max(id) FROM gallery_photo WHERE post_id = ?", Long.class,
                postId(coupleId));
    }

    // Returns the id of the waiting version
    private long submit(Long coupleId, String story, long... photoIds) throws Exception {
        save(coupleId, story, photoIds).andExpect(status().isOk());
        return jdbc.queryForObject("SELECT id FROM gallery_post_version WHERE post_id = ? AND status = 'PENDING'",
                Long.class, postId(coupleId));
    }

    private ResultActions save(Long coupleId, String story, long... photoIds) throws Exception {
        String ids = Arrays.stream(photoIds).mapToObj(String::valueOf).collect(Collectors.joining(",", "[", "]"));
        return mockMvc.perform(put(COUPLE + "/post")
                .header(HttpHeaders.AUTHORIZATION, bearer(coupleId, Role.COUPLE))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"style\":\"GARDEN\",\"story\":\"" + story + "\",\"photoIds\":" + ids + "}"));
    }

    private ResultActions approve(long submission) throws Exception {
        return mockMvc.perform(post(ADMIN + "/" + submission + "/approve")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin, Role.ADMIN)));
    }

    private ResultActions reject(long submission, String reason) throws Exception {
        return rejectRaw(submission, "{\"reason\":\"" + reason + "\"}");
    }

    private ResultActions rejectRaw(long submission, String json) throws Exception {
        return mockMvc.perform(post(ADMIN + "/" + submission + "/reject")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions adminGet(String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(admin, Role.ADMIN)));
    }

    private String body(RequestBuilder request) throws Exception {
        return mockMvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static int statusCode(ResultActions result) {
        return result.andReturn().getResponse().getStatus();
    }

    private long postId(Long coupleId) {
        return jdbc.queryForObject("SELECT id FROM gallery_post WHERE couple_user_id = ?", Long.class, coupleId);
    }

    private String statusOf(long submission) {
        return jdbc.queryForObject("SELECT status FROM gallery_post_version WHERE id = ?", String.class, submission);
    }

    private String key(long photoId) {
        return jdbc.queryForObject("SELECT storage_key FROM gallery_photo WHERE id = ?", String.class, photoId);
    }

    private static List<Path> storedFiles() throws IOException {
        try (Stream<Path> files = Files.walk(uploads)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }

    private String bearer(Long userId, Role role) {
        return "Bearer " + jwtService.generateAccessToken(userId, "user@example.com", role);
    }
}
