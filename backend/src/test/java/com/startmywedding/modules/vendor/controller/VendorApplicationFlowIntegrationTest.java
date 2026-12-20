package com.startmywedding.modules.vendor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;

/**
 * SMW-96 end to end with LP's real auth code: register -> email code -> verify -> submit, on a real MySQL.
 * NO test-level @Transactional: every call commits for real, so the rollback test proves a real rollback.
 * Reads go through JdbcTemplate (only committed data). Only EmailService and the proof storage are mocked.
 */
@WebMvcTest({ AuthController.class, VendorApplicationController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class, AuthConfig.class,
        RefreshTokenCookies.class, AuthService.class, RefreshTokenService.class, PasswordResetService.class,
        EmailVerificationService.class, VendorApplicationTokenService.class, VendorApplicationService.class,
        UserService.class, VendorAccountService.class, AuthVendorApplicantGateway.class,
        VendorApplicationSubmitService.class, VendorApplicationValidator.class, VendorApplicationWriter.class })
@TestPropertySource(properties = {
        "jwt.secret=" + VendorApplicationApiIntegrationTest.TEST_SECRET,
        "app.auth.email-verification-code-secret=" + VendorApplicationFlowIntegrationTest.TEST_CODE_SECRET,
        "app.frontend-url=http://localhost:5173",
        // Re-apply registers again right away; the 60s cooldown would answer 429
        "app.auth.email-verification-resend-cooldown=0s" })
@Testcontainers(disabledWithoutDocker = true)
class VendorApplicationFlowIntegrationTest {

    static final String TEST_CODE_SECRET = "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==";
    // Only rows of these users are cleaned up, so other test classes on the same container aren't touched
    private static final String TEST_DOMAIN = "@smw96-test.local";
    private static final String URL = "/api/v1/vendor-applications";
    private static final String KEY = "private/documents/7d3c9a10.pdf";
    private static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.US_ASCII);

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DataSource dataSource;

    @MockitoBean
    private EmailService emailService;

    // SMW-106: the auth endpoints are rate limited; these flows test the vendor steps, so allow everything
    @MockitoBean
    private AuthRateLimiter rateLimiter;

    @MockitoBean
    private ApplicationProofStorage storage;

    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate jdbc;
    private String email;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        email = "vendor-" + UUID.randomUUID() + TEST_DOMAIN;
        when(storage.storePrivate(any())).thenReturn(KEY);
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

    // ---- 1. Happy path ----

    @Test
    void registerVerifyAndSubmitWithPdf() throws Exception {
        String token = registerAndVerify("Password123");

        submit(token, data("Lotus Studio", "PHOTOGRAPHER", "https://facebook.com/lotus"), pdf())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(vendorStatusOfUser()).isEqualTo("PENDING_REVIEW");
        Map<String, Object> vendor = vendorRow();
        assertThat(vendor.get("status")).isEqualTo("PENDING");
        assertThat(vendor.get("verified_document")).isEqualTo(Boolean.TRUE);
        assertThat(vendor.get("email")).isEqualTo(email);
        assertThat(applicationRows()).singleElement()
                .satisfies(row -> assertThat(row.get("proof_document_key")).isEqualTo(KEY));
        assertThat(openTokens()).isZero();
    }

    // ---- 2. Token errors through the real adapter ----

    @Test
    void missingToken() throws Exception {
        registerAndVerify("Password123");

        expectInvalidToken(null);
    }

    @Test
    void wrongToken() throws Exception {
        registerAndVerify("Password123");

        expectInvalidToken("not-a-real-token-" + UUID.randomUUID());
    }

    @Test
    void usedToken() throws Exception {
        String token = registerAndVerify("Password123");
        submit(token, data("Lotus Studio", "PHOTOGRAPHER", "https://facebook.com/lotus"), null)
                .andExpect(status().isCreated());

        expectInvalidToken(token);
        assertThat(applicationRows()).hasSize(1);
    }

    @Test
    void expiredToken() throws Exception {
        String token = registerAndVerify("Password123");
        // LP's clock can't be set in a Spring context, so the expiry is moved into the past
        jdbc.update("UPDATE vendor_application_token SET expires_at = '2000-01-01 00:00:00' WHERE user_id = ?",
                userId());

        expectInvalidToken(token);
        assertThat(vendorStatusOfUser()).isEqualTo("APPLICATION_NOT_SUBMITTED");
    }

    // ---- 3. Re-apply after a rejection ----

    @Test
    void rejectedVendorRegistersAgainAndReapplies() throws Exception {
        String firstToken = registerAndVerify("Password123");
        submit(firstToken, data("Lotus Studio", "PHOTOGRAPHER", "https://facebook.com/lotus"), pdf())
                .andExpect(status().isCreated());
        Long vendorId = ((Number) vendorRow().get("id")).longValue();

        // The admin decision (SMW-105) isn't built yet, so the rejection is done in SQL
        jdbc.update("UPDATE users SET vendor_status = 'REJECTED' WHERE id = ?", userId());
        jdbc.update("UPDATE vendor SET status = 'REJECTED' WHERE id = ?", vendorId);
        jdbc.update("UPDATE vendor_application SET status = 'REJECTED' WHERE vendor_id = ?", vendorId);

        String secondToken = registerAndVerify("NewPassword456");
        submit(secondToken, data("Lotus Decor", "DECORATOR", "https://instagram.com/lotusdecor"), null)
                .andExpect(status().isCreated());

        assertThat(vendorStatusOfUser()).isEqualTo("PENDING_REVIEW");
        Map<String, Object> vendor = vendorRow();
        assertThat(((Number) vendor.get("id")).longValue()).isEqualTo(vendorId);
        assertThat(vendor.get("status")).isEqualTo("PENDING");
        assertThat(vendor.get("business_name")).isEqualTo("Lotus Decor");
        assertThat(vendor.get("category_code")).isEqualTo("DECORATOR");
        assertThat(vendor.get("verified_document")).isEqualTo(Boolean.FALSE);

        List<Map<String, Object>> applications = applicationRows();
        assertThat(applications).hasSize(2);
        assertThat(applications.get(0).get("status")).isEqualTo("REJECTED");
        assertThat(applications.get(0).get("proof_document_key")).isEqualTo(KEY);
        assertThat(applications.get(1).get("status")).isEqualTo("PENDING");
        assertThat(applications.get(1).get("proof_document_key")).isNull();
        assertThat(applications.get(1).get("social_link")).isEqualTo("https://instagram.com/lotusdecor");
    }

    // ---- 4. Real rollback ----

    @Test
    void failedSaveRollsEverythingBackAndTheTokenStillWorks() throws Exception {
        String token = registerAndVerify("Password123");
        // Longer than proof_document_key VARCHAR(255): MySQL refuses the insert after submitApplication ran
        String tooLongKey = "private/documents/" + "x".repeat(300) + ".pdf";
        when(storage.storePrivate(any())).thenReturn(tooLongKey);

        MvcResult failed = submit(token, data("Lotus Studio", "PHOTOGRAPHER", "https://facebook.com/lotus"), pdf())
                .andReturn();

        assertThat(failed.getResponse().getStatus()).isNotEqualTo(201);
        verify(storage).delete(tooLongKey);
        // Nothing was committed
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vendor WHERE user_id = ?", Integer.class, userId()))
                .isZero();
        assertThat(vendorStatusOfUser()).isEqualTo("APPLICATION_NOT_SUBMITTED");
        assertThat(openTokens()).isEqualTo(1);

        // Same token, working storage: goes through
        when(storage.storePrivate(any())).thenReturn(KEY);
        submit(token, data("Lotus Studio", "PHOTOGRAPHER", "https://facebook.com/lotus"), pdf())
                .andExpect(status().isCreated());
        assertThat(vendorStatusOfUser()).isEqualTo("PENDING_REVIEW");
        verify(storage, never()).delete(KEY);
    }

    // ---- Helpers ----

    // Register as a vendor, read the code from the (mocked) email, verify, return the application token
    private String registerAndVerify(String password) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register/vendor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password,
                                "fullName", "Lotus Owner"))))
                .andExpect(status().isCreated());

        MvcResult verified = mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "code", lastEmailedCode()))))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(verified.getResponse().getContentAsString()).get("applicationToken").asText();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private String lastEmailedCode() {
        ArgumentCaptor<Map> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService, atLeastOnce()).send(eq(email), anyString(), anyString(), model.capture());
        return String.valueOf(((Map<String, Object>) model.getValue()).get("code"));
    }

    private void expectInvalidToken(String token) throws Exception {
        submit(token, data("Lotus Studio", "PHOTOGRAPHER", "https://facebook.com/lotus"), pdf())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(VendorApplicationErrorCodes.APPLICATION_TOKEN_INVALID));
        verify(storage, never()).storePrivate(any());
    }

    private ResultActions submit(String token, String data, MockMultipartFile proof) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(URL);
        request.file(new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                data.getBytes(StandardCharsets.UTF_8)));
        if (proof != null) {
            request.file(proof);
        }
        if (token != null) {
            request.header(VendorApplicationController.TOKEN_HEADER, token);
        }
        return mockMvc.perform(request);
    }

    private static String data(String businessName, String category, String socialLink) {
        return """
                {"businessName":"%s","phone":"+94771234567","category":"%s","district":"COLOMBO",
                 "description":"Weddings in Colombo","socialLink":"%s"}
                """.formatted(businessName, category, socialLink);
    }

    private static MockMultipartFile pdf() {
        return new MockMultipartFile("proof", "proof.pdf", "application/pdf", PDF);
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

    private Map<String, Object> vendorRow() {
        return jdbc.queryForMap("""
                SELECT v.id, v.status, v.business_name, v.email, v.verified_document, c.code AS category_code
                FROM vendor v JOIN vendor_category c ON c.id = v.category_id WHERE v.user_id = ?
                """, userId());
    }

    // Oldest first
    private List<Map<String, Object>> applicationRows() {
        return jdbc.queryForList("""
                SELECT a.status, a.proof_document_key, a.social_link FROM vendor_application a
                JOIN vendor v ON v.id = a.vendor_id WHERE v.user_id = ? ORDER BY a.submitted_at, a.id
                """, userId());
    }
}
