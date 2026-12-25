package com.startmywedding.modules.vendor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.common.storage.StorageConfig;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.service.PortfolioFileCleaner;
import com.startmywedding.modules.vendor.service.VendorPortfolioService;
import com.startmywedding.modules.vendor.service.VendorPortfolioWriter;

/**
 * SMW-122 on a real MySQL with the real security, services and local file storage (in a temp folder).
 * No test transaction: every call commits, so the file delete after the commit really runs. Rows are deleted
 * afterwards.
 */
@WebMvcTest({ PortfolioController.class, VendorPortfolioController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class, StorageConfig.class,
        VendorPortfolioService.class, VendorPortfolioWriter.class, PortfolioFileCleaner.class })
@TestPropertySource(properties = {
        "jwt.secret=" + VendorApiIntegrationTest.TEST_SECRET,
        "app.storage.type=local" })
@Testcontainers(disabledWithoutDocker = true)
class VendorPortfolioApiIntegrationTest {

    private static final String MINE = "/api/v1/vendor/portfolio";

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
    private final List<Long> users = new ArrayList<>();
    private Long vendorUser;
    private Long vendor;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        vendorUser = insertUser("VENDOR");
        vendor = insertVendor(vendorUser, VendorStatus.APPROVED);
    }

    @AfterEach
    void cleanUp() throws Exception {
        for (Long user : users) {
            jdbc.update("""
                    delete p from vendor_portfolio_photo p join vendor v on v.id = p.vendor_id where v.user_id = ?
                    """, user);
            jdbc.update("delete from vendor where user_id = ?", user);
            jdbc.update("delete from users where id = ?", user);
        }
        // The temp folder is shared by all tests, so each test starts with no files
        Path dir = uploads.resolve("portfolio");
        if (Files.exists(dir)) {
            try (var files = Files.list(dir)) {
                for (Path file : files.toList()) {
                    Files.delete(file);
                }
            }
        }
    }

    // ---- upload ----

    @Test
    void uploadStoresTheFileAndReturnsThePhoto() throws Exception {
        upload(vendorUser, jpeg(), "  Kandy wedding  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.containsString("/api/v1/dev-files/portfolio/")))
                .andExpect(jsonPath("$.caption").value("Kandy wedding"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.length()").value(4));

        String key = onlyKey();
        assertThat(key).startsWith("portfolio/").endsWith(".jpg");
        assertThat(Files.exists(uploads.resolve(key))).isTrue();
        assertThat(jdbc.queryForObject("select caption from vendor_portfolio_photo where storage_key = ?",
                String.class, key)).isEqualTo("Kandy wedding");
    }

    @Test
    void blankOrMissingCaptionIsSavedAsNull() throws Exception {
        upload(vendorUser, jpeg(), "   ").andExpect(status().isCreated()).andExpect(jsonPath("$.caption").isEmpty());
        upload(vendorUser, jpeg(), null).andExpect(status().isCreated()).andExpect(jsonPath("$.caption").isEmpty());

        assertThat(jdbc.queryForObject("select count(*) from vendor_portfolio_photo where vendor_id = ? "
                + "and caption is null", Integer.class, vendor)).isEqualTo(2);
    }

    @Test
    void captionOver100IsRejectedBeforeAnythingIsStored() throws Exception {
        upload(vendorUser, jpeg(), "x".repeat(101))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("caption"));

        assertNothingStored();
    }

    @Test
    void captionOfExactly100IsFine() throws Exception {
        upload(vendorUser, jpeg(), "x".repeat(100)).andExpect(status().isCreated());
    }

    @Test
    void fileThatIsNotAnImageIsRejected() throws Exception {
        upload(vendorUser, "just text".getBytes(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only JPEG, PNG or WebP images are allowed"));

        assertNothingStored();
    }

    @Test
    void missingFileIsRejected() throws Exception {
        mockMvc.perform(multipart(MINE).param("caption", "No file").header(HttpHeaders.AUTHORIZATION, bearer(vendorUser)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("File is empty"));

        assertNothingStored();
    }

    @Test
    void thirteenthPhotoGetsTheLimitAndNoFileIsKept() throws Exception {
        insertPhotos(vendor, 12);

        upload(vendorUser, jpeg(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PORTFOLIO_LIMIT_REACHED"));

        assertThat(countPhotos(vendor)).isEqualTo(12);
        assertThat(filesIn("portfolio")).isZero();
    }

    @Test
    void twelfthPhotoIsStillAllowed() throws Exception {
        insertPhotos(vendor, 11);

        upload(vendorUser, jpeg(), null).andExpect(status().isCreated());
        assertThat(countPhotos(vendor)).isEqualTo(12);
    }

    // ---- public list ----

    @Test
    void publicListWorksLoggedOutAndIsSortedByCreatedAtThenId() throws Exception {
        String laterKey = newKey();
        Long later = insertPhoto(vendor, laterKey, "Later", "2026-12-20 10:00:00");
        Long tieA = insertPhoto(vendor, newKey(), null, "2026-12-01 09:00:00");
        Long tieB = insertPhoto(vendor, newKey(), "Second of the tie", "2026-12-01 09:00:00");

        mockMvc.perform(get(publicUrl(vendor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(tieA))
                .andExpect(jsonPath("$[0].caption").isEmpty())
                .andExpect(jsonPath("$[1].id").value(tieB))
                .andExpect(jsonPath("$[1].caption").value("Second of the tie"))
                .andExpect(jsonPath("$[2].id").value(later))
                .andExpect(jsonPath("$[2].url").value(org.hamcrest.Matchers.endsWith("/" + laterKey)));
    }

    @Test
    void vendorWithoutPhotosGetsAnEmptyList() throws Exception {
        mockMvc.perform(get(publicUrl(vendor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = { "PENDING", "REJECTED", "SUSPENDED" })
    void notApprovedVendorsPortfolioIsNotFound(VendorStatus status) throws Exception {
        Long other = insertVendor(insertUser("VENDOR"), status);
        insertPhotos(other, 1);

        mockMvc.perform(get(publicUrl(other)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Vendor not found"));
    }

    @Test
    void unknownVendorIsNotFound() throws Exception {
        mockMvc.perform(get(publicUrl(999_999L))).andExpect(status().isNotFound());
    }

    // ---- delete ----

    @Test
    void deleteRemovesTheRowAndThenTheFile() throws Exception {
        upload(vendorUser, jpeg(), null).andExpect(status().isCreated());
        String key = onlyKey();
        Long id = jdbc.queryForObject("select id from vendor_portfolio_photo where storage_key = ?", Long.class, key);

        remove(vendorUser, id).andExpect(status().isNoContent());

        assertThat(countPhotos(vendor)).isZero();
        assertThat(Files.exists(uploads.resolve(key))).isFalse();
        // Already gone
        remove(vendorUser, id).andExpect(status().isNotFound());
    }

    @Test
    void anotherVendorsPhotoIsNotFoundAndStays() throws Exception {
        Long otherUser = insertUser("VENDOR");
        Long other = insertVendor(otherUser, VendorStatus.APPROVED);
        upload(otherUser, jpeg(), null).andExpect(status().isCreated());
        String key = onlyKey();
        Long id = jdbc.queryForObject("select id from vendor_portfolio_photo where storage_key = ?", Long.class, key);

        remove(vendorUser, id)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Photo not found"));

        assertThat(countPhotos(other)).isEqualTo(1);
        assertThat(Files.exists(uploads.resolve(key))).isTrue();
    }

    @Test
    void unknownPhotoIsNotFound() throws Exception {
        remove(vendorUser, 999_999L).andExpect(status().isNotFound());
    }

    // ---- roles ----

    @Test
    void loggedOutUploadAndDeleteAreUnauthorized() throws Exception {
        mockMvc.perform(multipart(MINE).file(new MockMultipartFile("file", "a.jpg", "image/jpeg", jpeg())))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(MINE + "/1")).andExpect(status().isUnauthorized());

        assertNothingStored();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "COUPLE", "ADMIN" })
    void couplesAndAdminsAreForbiddenWithoutACode(Role role) throws Exception {
        Long user = insertUser(role.name());
        String token = "Bearer " + jwtService.generateAccessToken(user, "user@example.com", role);

        mockMvc.perform(multipart(MINE).file(new MockMultipartFile("file", "a.jpg", "image/jpeg", jpeg()))
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").doesNotExist());
        mockMvc.perform(delete(MINE + "/1").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").doesNotExist());

        assertNothingStored();
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = { "PENDING", "REJECTED", "SUSPENDED" })
    void notApprovedVendorGetsVendorNotApproved(VendorStatus status) throws Exception {
        Long user = insertUser("VENDOR");
        Long notApproved = insertVendor(user, status);
        Long photo = insertPhoto(notApproved, newKey(), null, "2026-12-01 09:00:00");

        upload(user, jpeg(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
        remove(user, photo)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));

        assertThat(countPhotos(notApproved)).isEqualTo(1);
        assertThat(filesIn("portfolio")).isZero();
    }

    @Test
    void vendorWithoutAVendorRowGetsVendorNotApproved() throws Exception {
        Long user = insertUser("VENDOR");

        upload(user, jpeg(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
        remove(user, 1L)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
    }

    // ---- helpers ----

    private ResultActions upload(Long user, byte[] content, String caption) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(MINE)
                .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", content));
        if (caption != null) {
            request.param("caption", caption);
        }
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    private ResultActions remove(Long user, Long photoId) throws Exception {
        return mockMvc.perform(delete(MINE + "/" + photoId).header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    private String bearer(Long user) {
        return "Bearer " + jwtService.generateAccessToken(user, "vendor@example.com", Role.VENDOR);
    }

    private static String publicUrl(Long vendorId) {
        return "/api/v1/vendors/" + vendorId + "/portfolio";
    }

    // Only the first bytes matter for the type check
    private static byte[] jpeg() {
        return Arrays.copyOf(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 }, 64);
    }

    private void assertNothingStored() {
        assertThat(countPhotos(vendor)).isZero();
        assertThat(filesIn("portfolio")).isZero();
    }

    private long filesIn(String folder) {
        Path dir = uploads.resolve(folder);
        if (!Files.exists(dir)) {
            return 0;
        }
        try (var files = Files.list(dir)) {
            return files.count();
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    private String onlyKey() {
        return jdbc.queryForObject("""
                select p.storage_key from vendor_portfolio_photo p join vendor v on v.id = p.vendor_id
                where v.user_id in (%s)
                """.formatted(String.join(",", users.stream().map(String::valueOf).toList())), String.class);
    }

    private int countPhotos(Long vendorId) {
        return jdbc.queryForObject("select count(*) from vendor_portfolio_photo where vendor_id = ?", Integer.class,
                vendorId);
    }

    // Rows only, no files: enough for the limit and the 403 checks
    private void insertPhotos(Long vendorId, int count) {
        for (int i = 0; i < count; i++) {
            insertPhoto(vendorId, newKey(), null, "2026-12-01 09:00:00");
        }
    }

    // Same shape as real keys: the storage refuses anything else
    private static String newKey() {
        return "portfolio/" + java.util.UUID.randomUUID() + ".jpg";
    }

    private Long insertPhoto(Long vendorId, String key, String caption, String createdAt) {
        return insert("""
                insert into vendor_portfolio_photo (vendor_id, storage_key, caption, created_at, updated_at)
                values (?, ?, ?, ?, ?)
                """, vendorId, key, caption, createdAt, createdAt);
    }

    private Long insertVendor(Long userId, VendorStatus status) {
        return insert("""
                insert into vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                select ?, id, 'Portfolio Test Vendor', 'COLOMBO', ?, now(6), now(6)
                from vendor_category where code = 'PHOTOGRAPHER'
                """, userId, status.name());
    }

    private Long insertUser(String role) {
        Long id = insert("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@portfolio-test.local'), 'hash', ?, 'Portfolio Test', now(6), now(6))
                """, role);
        users.add(id);
        return id;
    }

    private Long insert(String sql, Object... args) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }
}
