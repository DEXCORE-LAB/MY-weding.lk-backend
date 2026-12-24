package com.startmywedding.modules.gallery.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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
import com.startmywedding.modules.gallery.dto.request.GalleryPostRequest;
import com.startmywedding.modules.gallery.service.CoupleGalleryService;
import com.startmywedding.modules.gallery.service.GalleryFileCleaner;
import com.startmywedding.modules.gallery.service.GalleryPhotoService;
import com.startmywedding.modules.gallery.service.GalleryPhotoWriter;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;

/**
 * SMW-137 on a real MySQL with the real security, services and local file storage (in a temp folder).
 * Every call commits; the created rows are deleted afterwards.
 */
@WebMvcTest(CoupleGalleryController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class, StorageConfig.class,
        CoupleGalleryService.class, GalleryPhotoService.class, GalleryPhotoWriter.class, GalleryFileCleaner.class,
        BookingDirectory.class, WeddingDetailsService.class, UserService.class })
@TestPropertySource(properties = {
        "jwt.secret=" + CoupleGalleryControllerTest.TEST_SECRET,
        "app.storage.type=local" })
@Testcontainers(disabledWithoutDocker = true)
class CoupleGalleryApiIntegrationTest {

    private static final String POST = "/api/v1/couple/gallery/post";
    private static final String PHOTOS = "/api/v1/couple/gallery/photos";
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
    private CoupleGalleryService service;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private BookingTestData data;
    private Long couple;
    private Long vendor;
    private Long booking;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new BookingTestData(jdbc);
        vendor = data.vendor("PHOTOGRAPHER");
        couple = readyCouple();
        booking = jdbc.queryForObject("SELECT id FROM booking WHERE couple_user_id = ?", Long.class, couple);
    }

    @AfterEach
    void cleanUp() throws IOException {
        data.cleanUp();
        for (Path file : storedFiles()) {
            Files.delete(file);
        }
    }

    // ---- Reading ----

    @Test
    void noPostYetIs200WithNulls() throws Exception {
        read(couple)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canPost").value(true))
                .andExpect(jsonPath("$.blockedReason").value(nullValue()))
                .andExpect(jsonPath("$.postId").value(nullValue()))
                .andExpect(jsonPath("$.published").value(nullValue()))
                .andExpect(jsonPath("$.submission").value(nullValue()))
                .andExpect(jsonPath("$.unusedPhotos", hasSize(0)));
    }

    @Test
    void uploadedPhotosAloneAreNotAPost() throws Exception {
        int photo = (int) upload(couple);
        read(couple)
                .andExpect(jsonPath("$.postId").value(nullValue()))
                .andExpect(jsonPath("$.submission").value(nullValue()))
                .andExpect(jsonPath("$.unusedPhotos[*].id", contains(photo)))
                .andExpect(jsonPath("$.unusedPhotos[0].url").value(notNullValue()));
        remove(couple).andExpect(status().isNotFound());
        assertThat(storedFiles()).hasSize(1);
    }

    @Test
    void unusedPhotosAreOnlyTheOnesInNoVersion() throws Exception {
        long approved = upload(couple);
        save(couple, "Approved story", approved).andExpect(status().isOk());
        approve();
        long waiting = upload(couple);
        save(couple, "Edit", waiting).andExpect(status().isOk())
                .andExpect(jsonPath("$.unusedPhotos", hasSize(0)));
        long first = upload(couple);
        long second = upload(couple);
        upload(readyCouple());

        read(couple).andExpect(jsonPath("$.unusedPhotos[*].id", contains((int) first, (int) second)));
        // One is deleted, the other is used in the next save
        removePhoto(couple, first).andExpect(status().isNoContent());
        save(couple, "Edit again", second).andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.photos[*].id", contains((int) second)))
                .andExpect(jsonPath("$.unusedPhotos", hasSize(0)));
    }

    // ---- Saving ----

    @Test
    void firstSaveWaitsForAnAdminWithDetailsFromTheAccount() throws Exception {
        long first = upload(couple);
        long second = upload(couple);

        save(couple, "  Our day\nwas <b>great</b>  ", second, first)
                .andExpect(status().isOk())
                // No public link before an approval
                .andExpect(jsonPath("$.postId").value(nullValue()))
                .andExpect(jsonPath("$.published").value(nullValue()))
                .andExpect(jsonPath("$.submission.status").value("PENDING"))
                .andExpect(jsonPath("$.submission.brideName").value("Nethmi"))
                .andExpect(jsonPath("$.submission.groomName").value("Ravindu"))
                .andExpect(jsonPath("$.submission.weddingDate").value("2027-03-14"))
                .andExpect(jsonPath("$.submission.district").value("KANDY"))
                .andExpect(jsonPath("$.submission.style").value("GARDEN"))
                .andExpect(jsonPath("$.submission.story").value("Our day\nwas <b>great</b>"))
                // The couple's order, not the upload order
                .andExpect(jsonPath("$.submission.photos[*].id", contains((int) second, (int) first)))
                .andExpect(jsonPath("$.submission.photos[0].url").value(notNullValue()))
                .andExpect(jsonPath("$.submission.submittedAt").value(notNullValue()))
                .andExpect(jsonPath("$.submission.rejectReason").value(nullValue()));
    }

    @Test
    void savingAgainReplacesTheWaitingVersionWithANewId() throws Exception {
        long photo = upload(couple);
        save(couple, "First", photo).andExpect(status().isOk());
        long firstId = waitingId();
        save(couple, "Second", photo).andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.story").value("Second"));

        assertThat(versionCount()).isEqualTo(1);
        assertThat(waitingId()).isNotEqualTo(firstId);
    }

    @Test
    void anEditLeavesTheApprovedVersionAndItsPhotosAlone() throws Exception {
        long old = upload(couple);
        save(couple, "Approved story", old).andExpect(status().isOk());
        approve();
        long fresh = upload(couple);

        save(couple, "New story", fresh)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value(notNullValue()))
                .andExpect(jsonPath("$.published.status").value("APPROVED"))
                .andExpect(jsonPath("$.published.story").value("Approved story"))
                .andExpect(jsonPath("$.published.photos[*].id", contains((int) old)))
                .andExpect(jsonPath("$.submission.story").value("New story"))
                .andExpect(jsonPath("$.submission.photos[*].id", contains((int) fresh)));
        assertThat(storedFiles()).hasSize(2);
    }

    @Test
    void aRejectedVersionShowsItsReasonAndCanBeSentAgainWithTheSamePhotos() throws Exception {
        long photo = upload(couple);
        save(couple, "Story", photo).andExpect(status().isOk());
        jdbc.update("UPDATE gallery_post_version SET status = 'REJECTED', reviewed_at = now(6), "
                + "reject_reason = 'Blurry photo' WHERE id = ?", waitingId());

        read(couple)
                .andExpect(jsonPath("$.submission.status").value("REJECTED"))
                .andExpect(jsonPath("$.submission.rejectReason").value("Blurry photo"));
        save(couple, "Better", photo)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submission.status").value("PENDING"))
                .andExpect(jsonPath("$.submission.rejectReason").value(nullValue()));
    }

    @Test
    void laterAccountChangesDoNotChangeASubmittedVersion() throws Exception {
        save(couple, "Story", upload(couple)).andExpect(status().isOk());
        data.setCoupleNames(couple, "Changed", "Names");
        data.setWeddingDate(couple, WEDDING_DATE.plusYears(1));

        read(couple)
                .andExpect(jsonPath("$.submission.brideName").value("Nethmi"))
                .andExpect(jsonPath("$.submission.weddingDate").value("2027-03-14"));
    }

    // ---- Who can post ----

    @ParameterizedTest
    @CsvSource({ "PENDING,true", "ACCEPTED,true", "CONFIRMED,true", "COMPLETED,true", "REJECTED,false",
            "CANCELLED,false" })
    void onlyABookingThatIsNotRejectedOrCancelledCounts(String bookingStatus, boolean allowed) throws Exception {
        setBookingStatus(bookingStatus);
        long photo = upload(couple);

        read(couple).andExpect(jsonPath("$.canPost").value(allowed));
        ResultActions saved = save(couple, "Story", photo);
        if (allowed) {
            saved.andExpect(status().isOk());
        } else {
            saved.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GALLERY_BOOKING_REQUIRED"));
            assertThat(versionCount()).isZero();
        }
    }

    @Test
    void aCancelledBookingKeepsThePublishedPostButBlocksEdits() throws Exception {
        long photo = upload(couple);
        save(couple, "Approved story", photo).andExpect(status().isOk());
        approve();
        setBookingStatus("CANCELLED");

        read(couple)
                .andExpect(jsonPath("$.canPost").value(false))
                .andExpect(jsonPath("$.blockedReason").value("GALLERY_BOOKING_REQUIRED"))
                .andExpect(jsonPath("$.published.story").value("Approved story"));
        save(couple, "Edit", photo).andExpect(status().isConflict());
        read(couple)
                .andExpect(jsonPath("$.published.story").value("Approved story"))
                .andExpect(jsonPath("$.submission").value(nullValue()));
        // Deleting is always possible
        remove(couple).andExpect(status().isNoContent());
    }

    @Test
    void dateDistrictAndNamesAreNeeded() throws Exception {
        long photo = upload(couple);
        jdbc.update("UPDATE wedding_details SET district = NULL WHERE couple_user_id = ?", couple);
        save(couple, "Story", photo).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GALLERY_WEDDING_DETAILS_REQUIRED"));
        jdbc.update("DELETE FROM wedding_details WHERE couple_user_id = ?", couple);
        read(couple).andExpect(jsonPath("$.blockedReason").value("GALLERY_WEDDING_DETAILS_REQUIRED"));

        setWedding(couple);
        data.setCoupleNames(couple, null, null);
        read(couple).andExpect(jsonPath("$.canPost").value(false))
                .andExpect(jsonPath("$.blockedReason").value("GALLERY_NAMES_REQUIRED"));
        save(couple, "Story", photo).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GALLERY_NAMES_REQUIRED"));
    }

    // ---- Photos ----

    @Test
    void anotherCouplesPhotoAnUnknownOneAndADuplicateAreRefused() throws Exception {
        long own = upload(couple);
        long theirs = upload(readyCouple());

        for (long[] ids : new long[][] { { own, theirs }, { own, 999_999 }, { own, own } }) {
            save(couple, "Story", ids).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("GALLERY_PHOTO_INVALID"));
        }
        assertThat(versionCount()).isZero();
        removePhoto(couple, theirs).andExpect(status().isNotFound());
        assertThat(storedFiles()).hasSize(2);
    }

    @Test
    void uploadRefusesOtherFilesAndAMissingFile() throws Exception {
        mockMvc.perform(multipart(PHOTOS)
                        .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", "just text".getBytes()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(couple)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only JPEG, PNG or WebP images are allowed"));
        mockMvc.perform(multipart(PHOTOS).header(HttpHeaders.AUTHORIZATION, bearer(couple)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("File is empty"));
        assertThat(storedFiles()).isEmpty();
    }

    @Test
    void theTwentyFirstPhotoIsRefusedAndLeavesNoFile() throws Exception {
        for (int i = 0; i < 20; i++) {
            upload(couple);
        }
        uploadRaw(couple).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GALLERY_PHOTO_LIMIT"));
        assertThat(storedFiles()).hasSize(20);
    }

    @Test
    void atTheLimitRemovingAPhotoFromTheWaitingEditMakesRoom() throws Exception {
        save(couple, "Approved story", uploadTen()).andExpect(status().isOk());
        approve();
        long[] waiting = uploadTen();
        save(couple, "Edit", waiting).andExpect(status().isOk());

        uploadRaw(couple).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GALLERY_PHOTO_LIMIT"));
        save(couple, "Edit", Arrays.copyOf(waiting, 9)).andExpect(status().isOk());
        uploadRaw(couple).andExpect(status().isCreated());
        assertThat(storedFiles()).hasSize(20);
    }

    @Test
    void anUnusedPhotoCanBeDeletedButNotOneInThePost() throws Exception {
        long used = upload(couple);
        save(couple, "Story", used).andExpect(status().isOk());
        long unused = upload(couple);

        removePhoto(couple, used).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GALLERY_PHOTO_IN_USE"));
        removePhoto(couple, unused).andExpect(status().isNoContent());
        removePhoto(couple, unused).andExpect(status().isNotFound());
        assertThat(storedFiles()).hasSize(1);
    }

    @Test
    void savingDeletesPhotosThatNoVersionUses() throws Exception {
        long kept = upload(couple);
        upload(couple);
        upload(couple);
        save(couple, "Story", kept).andExpect(status().isOk());

        assertThat(storedFiles()).hasSize(1);
        assertThat(photoCount()).isEqualTo(1);
    }

    @Test
    void aFailedSaveNeverDeletesFiles() throws Exception {
        long kept = upload(couple);
        upload(couple);
        // The save runs completely, then its transaction rolls back
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            service.save(couple, new GalleryPostRequest("GARDEN", "Story", List.of(kept)));
            status.setRollbackOnly();
        });

        assertThat(storedFiles()).hasSize(2);
        assertThat(photoCount()).isEqualTo(2);
        assertThat(versionCount()).isZero();
    }

    // ---- Deleting ----

    @Test
    void deleteRemovesBothVersionsEveryPhotoAndTheFiles() throws Exception {
        save(couple, "Approved story", upload(couple)).andExpect(status().isOk());
        approve();
        save(couple, "Edit", upload(couple)).andExpect(status().isOk());
        upload(couple);

        remove(couple).andExpect(status().isNoContent());

        assertThat(storedFiles()).isEmpty();
        assertThat(photoCount()).isZero();
        assertThat(versionCount()).isZero();
        read(couple).andExpect(jsonPath("$.postId").value(nullValue()));
        remove(couple).andExpect(status().isNotFound());
        // And the couple can start again
        save(couple, "New start", upload(couple)).andExpect(status().isOk());
    }

    @Test
    void anotherCouplesPostIsNeverTouched() throws Exception {
        Long other = readyCouple();
        save(other, "Theirs", upload(other)).andExpect(status().isOk());

        remove(couple).andExpect(status().isNotFound());
        read(couple).andExpect(jsonPath("$.submission").value(nullValue()));
        read(other).andExpect(jsonPath("$.submission.story").value("Theirs"));
        assertThat(storedFiles()).hasSize(1);
    }

    // ---- At the same moment ----

    @Test
    void uploadsAndSavesAtTheSameMomentLeaveOnePostAndOneWaitingVersion() throws Exception {
        // No row yet: the first uploads race to create it
        inParallel(8, () -> uploadRaw(couple).andReturn().getResponse().getStatus(), 201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM gallery_post WHERE couple_user_id = ?", Integer.class,
                couple)).isEqualTo(1);
        long photo = jdbc.queryForObject("SELECT min(p.id) FROM gallery_photo p JOIN gallery_post g "
                + "ON g.id = p.post_id WHERE g.couple_user_id = ?", Long.class, couple);

        inParallel(4, () -> save(couple, "Story", photo).andReturn().getResponse().getStatus(), 200);

        assertThat(versionCount()).isEqualTo(1);
        assertThat(storedFiles()).hasSize(1);
    }

    private static void inParallel(int times, Callable<Integer> call, int expectedStatus) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(times);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < times; i++) {
                results.add(pool.submit(call));
            }
            for (Future<Integer> result : results) {
                assertThat(result.get()).isEqualTo(expectedStatus);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- Helpers ----

    // Names, date, district and one PENDING booking
    private Long readyCouple() {
        Long id = data.couple();
        data.setCoupleNames(id, "Nethmi", "Ravindu");
        setWedding(id);
        jdbc.update("""
                INSERT INTO booking (couple_user_id, package_id, vendor_id, status, package_name, price,
                                     booking_fee_percent, booking_fee, vendor_business_name, category_code,
                                     wedding_date, created_at, updated_at)
                VALUES (?, ?, ?, 'PENDING', 'Gold', 1000, 15, 150, 'Test Studio', 'PHOTOGRAPHER', ?, now(6), now(6))
                """, id, data.publishedPackage(vendor), vendor, WEDDING_DATE);
        return id;
    }

    private void setWedding(Long coupleId) {
        data.setWeddingDate(coupleId, WEDDING_DATE);
        jdbc.update("UPDATE wedding_details SET district = 'KANDY' WHERE couple_user_id = ?", coupleId);
    }

    private void setBookingStatus(String bookingStatus) {
        jdbc.update("UPDATE booking SET status = ?, cancelled_by = if(? = 'CANCELLED', 'COUPLE', NULL) WHERE id = ?",
                bookingStatus, bookingStatus, booking);
    }

    // Admin review comes with backend 2
    private void approve() {
        jdbc.update("UPDATE gallery_post_version SET status = 'APPROVED', reviewed_at = now(6) WHERE id = ?",
                waitingId());
    }

    private long waitingId() {
        return jdbc.queryForObject("SELECT v.id FROM gallery_post_version v JOIN gallery_post g ON g.id = v.post_id "
                + "WHERE g.couple_user_id = ? AND v.status <> 'APPROVED'", Long.class, couple);
    }

    private int versionCount() {
        return jdbc.queryForObject("SELECT count(*) FROM gallery_post_version v JOIN gallery_post g "
                + "ON g.id = v.post_id WHERE g.couple_user_id = ?", Integer.class, couple);
    }

    private int photoCount() {
        return jdbc.queryForObject("SELECT count(*) FROM gallery_photo p JOIN gallery_post g "
                + "ON g.id = p.post_id WHERE g.couple_user_id = ?", Integer.class, couple);
    }

    private static List<Path> storedFiles() throws IOException {
        try (Stream<Path> files = Files.walk(uploads)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }

    private long upload(Long coupleId) throws Exception {
        uploadRaw(coupleId).andExpect(status().isCreated());
        return jdbc.queryForObject("SELECT max(p.id) FROM gallery_photo p JOIN gallery_post g ON g.id = p.post_id "
                + "WHERE g.couple_user_id = ?", Long.class, coupleId);
    }

    private long[] uploadTen() throws Exception {
        long[] ids = new long[10];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = upload(couple);
        }
        return ids;
    }

    private ResultActions uploadRaw(Long coupleId) throws Exception {
        // Only the first bytes matter
        byte[] jpeg = Arrays.copyOf(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 }, 64);
        return mockMvc.perform(multipart(PHOTOS).file(new MockMultipartFile("file", "a.jpg", "image/jpeg", jpeg))
                .header(HttpHeaders.AUTHORIZATION, bearer(coupleId)));
    }

    private ResultActions save(Long coupleId, String story, long... photoIds) throws Exception {
        String ids = Arrays.stream(photoIds).mapToObj(String::valueOf).collect(Collectors.joining(",", "[", "]"));
        return mockMvc.perform(put(POST).header(HttpHeaders.AUTHORIZATION, bearer(coupleId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"style\":\"GARDEN\",\"story\":\"" + story.replace("\n", "\\n") + "\",\"photoIds\":" + ids
                        + "}"));
    }

    private ResultActions read(Long coupleId) throws Exception {
        return mockMvc.perform(get(POST).header(HttpHeaders.AUTHORIZATION, bearer(coupleId)));
    }

    private ResultActions remove(Long coupleId) throws Exception {
        return mockMvc.perform(delete(POST).header(HttpHeaders.AUTHORIZATION, bearer(coupleId)));
    }

    private ResultActions removePhoto(Long coupleId, long photoId) throws Exception {
        return mockMvc.perform(delete(PHOTOS + "/" + photoId).header(HttpHeaders.AUTHORIZATION, bearer(coupleId)));
    }

    private String bearer(Long coupleId) {
        return "Bearer " + jwtService.generateAccessToken(coupleId, "couple@example.com", Role.COUPLE);
    }
}
