package com.startmywedding.modules.vendor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.email.EmailService;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.common.storage.PrivateDocumentConfig;
import com.startmywedding.common.storage.PrivateDocumentStorage;
import com.startmywedding.common.storage.StoredDocument;
import com.startmywedding.modules.auth.config.AuthConfig;
import com.startmywedding.modules.auth.controller.AuthController;
import com.startmywedding.modules.auth.ratelimit.AuthRateLimiter;
import com.startmywedding.modules.auth.service.AuthService;
import com.startmywedding.modules.auth.service.EmailVerificationService;
import com.startmywedding.modules.auth.service.PasswordResetService;
import com.startmywedding.modules.auth.service.RefreshTokenCookies;
import com.startmywedding.modules.auth.service.RefreshTokenService;
import com.startmywedding.modules.auth.service.VendorApplicationService;
import com.startmywedding.modules.auth.service.VendorApplicationTokenService;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;
import com.startmywedding.modules.vendor.service.VendorApplicationErrorCodes;
import com.startmywedding.modules.vendor.service.VendorApplicationSubmitService;
import com.startmywedding.modules.vendor.service.VendorApplicationValidator;
import com.startmywedding.modules.vendor.service.VendorApplicationWriter;
import com.startmywedding.modules.vendor.service.adapter.AuthVendorApplicantGateway;
import com.startmywedding.modules.vendor.service.adapter.PrivateDocumentProofStorage;
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;

/**
 * A real PDF through the whole path: LP's real auth, our real adapter and KL's real private storage
 * (in a temp folder, never the real private-documents folder). Only EmailService is mocked.
 * No test-level @Transactional: every call commits, reads go through JdbcTemplate.
 */
@WebMvcTest({ AuthController.class, VendorApplicationController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class, AuthConfig.class,
        RefreshTokenCookies.class, AuthService.class, RefreshTokenService.class, PasswordResetService.class,
        EmailVerificationService.class, VendorApplicationTokenService.class, VendorApplicationService.class,
        UserService.class, VendorAccountService.class, AuthVendorApplicantGateway.class,
        VendorApplicationSubmitService.class, VendorApplicationValidator.class, VendorApplicationWriter.class,
        PrivateDocumentProofStorage.class, PrivateDocumentConfig.class })
@TestPropertySource(properties = {
        "jwt.secret=" + VendorApplicationApiIntegrationTest.TEST_SECRET,
        "app.auth.email-verification-code-secret=" + VendorApplicationFlowIntegrationTest.TEST_CODE_SECRET,
        "app.frontend-url=http://localhost:5173" })
@Testcontainers(disabledWithoutDocker = true)
class VendorApplicationPdfFlowTest {

    private static final String TEST_DOMAIN = "@smw96-test.local";
    private static final String URL = "/api/v1/vendor-applications";
    private static final String FILE_NAME = "business-registration.pdf";
    private static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.private-documents.root-dir", () -> privateDir().toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PrivateDocumentStorage documents;

    // The real adapter, watched so the rollback test can step in after the upload
    @MockitoSpyBean
    private ApplicationProofStorage proofStorage;

    @MockitoBean
    private EmailService emailService;

    // SMW-106: the auth endpoints are rate limited; these flows test the vendor steps, so allow everything
    @MockitoBean
    private AuthRateLimiter rateLimiter;

    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate jdbc;
    private String email;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        email = "pdf-" + UUID.randomUUID() + TEST_DOMAIN;
    }

    // Deletes only this class's users, children first (token tables cascade with users)
    @AfterEach
    void cleanUp() {
        List<Long> ids = jdbc.queryForList("SELECT id FROM users WHERE email LIKE ?", Long.class, "%" + TEST_DOMAIN);
        for (Long id : ids) {
            jdbc.update("DELETE a FROM vendor_application a JOIN vendor v ON v.id = a.vendor_id WHERE v.user_id = ?", id);
            jdbc.update("DELETE FROM vendor WHERE user_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    void pdfAndLinkAreSavedAndTheFileIsStoredPrivately() throws Exception {
        String token = registerAndVerify();

        submit(token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(vendorStatusOfUser()).isEqualTo("PENDING_REVIEW");
        assertThat(openTokens()).isZero();
        Map<String, Object> vendor = jdbc.queryForMap(
                "SELECT status, verified_document FROM vendor WHERE user_id = ?", userId());
        assertThat(vendor.get("status")).isEqualTo("PENDING");
        assertThat(vendor.get("verified_document")).isEqualTo(Boolean.TRUE);

        Map<String, Object> application = jdbc.queryForMap("""
                SELECT a.proof_document_key, a.social_link, a.status FROM vendor_application a
                JOIN vendor v ON v.id = a.vendor_id WHERE v.user_id = ?""", userId());
        String key = (String) application.get("proof_document_key");
        assertThat(key).hasSize(36);
        assertThat(application.get("social_link")).isEqualTo("https://facebook.com/lotus");
        assertThat(application.get("status")).isEqualTo("PENDING");

        // The bytes are in the private folder, saved as a PDF with the original name
        assertThat(privateDir().resolve(key)).exists();
        StoredDocument stored = documents.load(key);
        assertThat(stored.contentType()).isEqualTo("application/pdf");
        assertThat(stored.originalFileName()).isEqualTo(FILE_NAME);
        try (InputStream in = stored.content().getInputStream()) {
            assertThat(in.readAllBytes()).isEqualTo(PDF);
        }
    }

    @Test
    void failedSaveAfterUploadDeletesTheFileAndCommitsNothing() throws Exception {
        String token = registerAndVerify();
        Long userId = userId();
        AtomicReference<String> uploadedKey = new AtomicReference<>();

        // Real upload, then a vendor row "from another request" appears, so the writer answers 409
        doAnswer(invocation -> {
            String key = (String) invocation.callRealMethod();
            uploadedKey.set(key);
            insertVendorRow(userId);
            return key;
        }).when(proofStorage).storePrivate(any());

        submit(token)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED));

        // The cleanup got the real key and the file is really gone
        ArgumentCaptor<String> deleted = ArgumentCaptor.forClass(String.class);
        verify(proofStorage).delete(deleted.capture());
        assertThat(deleted.getValue()).isEqualTo(uploadedKey.get()).hasSize(36);
        assertThat(privateDir().resolve(uploadedKey.get())).doesNotExist();
        assertThat(privateDir().resolve(uploadedKey.get() + ".meta")).doesNotExist();

        // Nothing from our transaction was committed
        assertThat(vendorStatusOfUser()).isEqualTo("APPLICATION_NOT_SUBMITTED");
        assertThat(openTokens()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vendor WHERE user_id = ?", Integer.class, userId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM vendor_application a JOIN vendor v ON v.id = a.vendor_id
                WHERE v.user_id = ?""", Integer.class, userId)).isZero();
        assertThat(jdbc.queryForObject("SELECT verified_document FROM vendor WHERE user_id = ?", Boolean.class,
                userId)).isFalse();
    }

    // ---- Helpers ----

    private static Path privateDir() {
        return tempDir.resolve("private-documents");
    }

    private void insertVendorRow(Long userId) {
        Long categoryId = jdbc.queryForObject("SELECT id FROM vendor_category WHERE code = 'PHOTOGRAPHER'", Long.class);
        jdbc.update("""
                INSERT INTO vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                VALUES (?, ?, 'Parallel Vendor', 'KANDY', 'PENDING', NOW(6), NOW(6))""", userId, categoryId);
    }

    private String registerAndVerify() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register/vendor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", "Password123",
                                "fullName", "Lotus Owner"))))
                .andExpect(status().isCreated());

        MvcResult verified = mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "code", emailedCode()))))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(verified.getResponse().getContentAsString()).get("applicationToken").asText();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private String emailedCode() {
        ArgumentCaptor<Map> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService, atLeastOnce()).send(eq(email), anyString(), anyString(), model.capture());
        return String.valueOf(((Map<String, Object>) model.getValue()).get("code"));
    }

    private ResultActions submit(String token) throws Exception {
        String data = """
                {"businessName":"Lotus Studio","phone":"+94771234567","category":"PHOTOGRAPHER",
                 "district":"COLOMBO","socialLink":"https://facebook.com/lotus"}
                """;
        MockMultipartHttpServletRequestBuilder request = multipart(URL);
        request.file(new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                data.getBytes(StandardCharsets.UTF_8)));
        // The browser's type is octet-stream on purpose: we store it as application/pdf anyway
        request.file(new MockMultipartFile("proof", FILE_NAME, MediaType.APPLICATION_OCTET_STREAM_VALUE, PDF));
        request.header(VendorApplicationController.TOKEN_HEADER, token);
        return mockMvc.perform(request);
    }

    private Long userId() {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private String vendorStatusOfUser() {
        return jdbc.queryForObject("SELECT vendor_status FROM users WHERE email = ?", String.class, email);
    }

    private int openTokens() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM vendor_application_token WHERE user_id = ? AND used_at IS NULL",
                Integer.class, userId());
    }
}
