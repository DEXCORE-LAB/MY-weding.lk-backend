package com.startmywedding.modules.vendor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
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
import com.startmywedding.modules.auth.service.AuthService;
import com.startmywedding.modules.auth.service.EmailVerificationService;
import com.startmywedding.modules.auth.service.PasswordResetService;
import com.startmywedding.modules.auth.service.RefreshTokenCookies;
import com.startmywedding.modules.auth.service.RefreshTokenService;
import com.startmywedding.modules.auth.service.VendorApplicationService;
import com.startmywedding.modules.auth.service.VendorApplicationTokenService;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;
import com.startmywedding.modules.vendor.service.VendorApplicationSubmitService;
import com.startmywedding.modules.vendor.service.VendorApplicationValidator;
import com.startmywedding.modules.vendor.service.VendorApplicationWriter;
import com.startmywedding.modules.vendor.service.adapter.AuthVendorApplicantGateway;
import com.startmywedding.modules.vendor.service.adapter.NotConnectedProofStorage;

/**
 * TODO(SMW-91): part 1 only, delete in part 2 with NotConnectedProofStorage.
 * Same setup as VendorApplicationFlowIntegrationTest, but with the REAL placeholder storage, not a mock.
 * No test-level @Transactional: every call commits, reads go through JdbcTemplate.
 */
@WebMvcTest({ AuthController.class, VendorApplicationController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class, AuthConfig.class,
        RefreshTokenCookies.class, AuthService.class, RefreshTokenService.class, PasswordResetService.class,
        EmailVerificationService.class, VendorApplicationTokenService.class, VendorApplicationService.class,
        UserService.class, VendorAccountService.class, AuthVendorApplicantGateway.class,
        VendorApplicationSubmitService.class, VendorApplicationValidator.class, VendorApplicationWriter.class,
        NotConnectedProofStorage.class })
@TestPropertySource(properties = {
        "jwt.secret=" + VendorApplicationApiIntegrationTest.TEST_SECRET,
        "app.auth.email-verification-code-secret=" + VendorApplicationFlowIntegrationTest.TEST_CODE_SECRET,
        "app.frontend-url=http://localhost:5173" })
@Testcontainers(disabledWithoutDocker = true)
class VendorApplicationPlaceholderFlowTest {

    private static final String TEST_DOMAIN = "@smw96-test.local";
    private static final String URL = "/api/v1/vendor-applications";
    private static final String UPLOAD_UNAVAILABLE =
            "Document upload isn't available yet – please add a social media link.";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DataSource dataSource;

    @MockitoBean
    private EmailService emailService;

    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate jdbc;
    private String email;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        email = "placeholder-" + UUID.randomUUID() + TEST_DOMAIN;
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
    void pdfGets400OnProofAndTheTokenStillWorksWithALink() throws Exception {
        String token = registerAndVerify();
        MockMultipartFile pdf = new MockMultipartFile("proof", "proof.pdf", "application/pdf",
                "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.US_ASCII));

        submit(token, pdf)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("proof"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value(UPLOAD_UNAVAILABLE));

        // Nothing happened: no vendor, account still waiting, token still open
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vendor WHERE user_id = ?", Integer.class, userId()))
                .isZero();
        assertThat(vendorStatusOfUser()).isEqualTo("APPLICATION_NOT_SUBMITTED");
        assertThat(openTokens()).isEqualTo(1);

        submit(token, null).andExpect(status().isCreated());
        assertThat(vendorStatusOfUser()).isEqualTo("PENDING_REVIEW");
    }

    @Test
    void linkOnlyWorksEndToEnd() throws Exception {
        String token = registerAndVerify();

        submit(token, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(vendorStatusOfUser()).isEqualTo("PENDING_REVIEW");
        Map<String, Object> vendor = jdbc.queryForMap(
                "SELECT status, verified_document FROM vendor WHERE user_id = ?", userId());
        assertThat(vendor.get("status")).isEqualTo("PENDING");
        assertThat(vendor.get("verified_document")).isEqualTo(Boolean.FALSE);
        assertThat(jdbc.queryForObject("""
                SELECT a.social_link FROM vendor_application a JOIN vendor v ON v.id = a.vendor_id
                WHERE v.user_id = ?""", String.class, userId())).isEqualTo("https://facebook.com/lotus");
        assertThat(openTokens()).isZero();
    }

    // ---- Helpers ----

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

    private ResultActions submit(String token, MockMultipartFile proof) throws Exception {
        String data = """
                {"businessName":"Lotus Studio","phone":"+94771234567","category":"PHOTOGRAPHER",
                 "district":"COLOMBO","socialLink":"https://facebook.com/lotus"}
                """;
        MockMultipartHttpServletRequestBuilder request = multipart(URL);
        request.file(new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                data.getBytes(StandardCharsets.UTF_8)));
        if (proof != null) {
            request.file(proof);
        }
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
