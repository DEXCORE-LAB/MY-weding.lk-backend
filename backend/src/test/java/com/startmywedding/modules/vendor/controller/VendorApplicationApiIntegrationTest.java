package com.startmywedding.modules.vendor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorApplication;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorApplicationRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.VendorApplicationErrorCodes;
import com.startmywedding.modules.vendor.service.VendorApplicationSubmitService;
import com.startmywedding.modules.vendor.service.VendorApplicationValidator;
import com.startmywedding.modules.vendor.service.VendorApplicationWriter;
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;
import com.startmywedding.modules.vendor.service.port.VendorApplicantGateway;

import jakarta.persistence.EntityManager;

// Real HTTP -> real security -> controller -> real validator, orchestrator, writer, UserService -> throwaway MySQL.
// Only the two ports are mocked (real adapters come in step 5a/5b).
// @Transactional: each test is rolled back, and the writer joins that transaction. So these tests prove the
// flow, the answers and the file cleanup, NOT a real commit/rollback; that's step 5a's test (no test-level tx).
@WebMvcTest(VendorApplicationController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorApplicationSubmitService.class, VendorApplicationValidator.class, VendorApplicationWriter.class,
        UserService.class })
@TestPropertySource(properties = "jwt.secret=" + VendorApplicationApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class VendorApplicationApiIntegrationTest {

    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1kby1ub3QtdXNlLWluLXJlYWwtYXBwcy0wMTIzNDU2Nzg5";
    private static final String URL = "/api/v1/vendor-applications";
    private static final String TOKEN = "test-application-token";
    private static final String KEY = "private/documents/0b6f1c2e.pdf";
    private static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13 };

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private VendorApplicationRepository applicationRepository;

    @MockitoBean
    private VendorApplicantGateway gateway;

    @MockitoBean
    private ApplicationProofStorage storage;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = insertVendorUser();
        when(gateway.requireApplicant(TOKEN)).thenReturn(userId);
        when(gateway.submitApplication(TOKEN)).thenReturn(userId);
        when(storage.storePrivate(any())).thenReturn(KEY);
    }

    // ---- 201 ----

    @Test
    void withPdfCreatesPendingVendorAndApplication() throws Exception {
        submit(validData(), pdf())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.applicationId").isNumber())
                .andExpect(jsonPath("$.status").value("PENDING"));

        Vendor vendor = vendorRepository.findByUserId(userId).orElseThrow();
        assertThat(vendor.getStatus()).isEqualTo(VendorStatus.PENDING);
        assertThat(vendor.isVerifiedDocument()).isTrue();
        assertThat(vendor.getBusinessName()).isEqualTo("Lotus Studio");
        assertThat(vendor.getDistrict()).isEqualTo(District.COLOMBO);
        assertThat(vendor.getCategory().getCode()).isEqualTo("PHOTOGRAPHER");
        // Email comes from the account, through the real UserService
        assertThat(vendor.getEmail()).startsWith("applicant-");

        List<VendorApplication> applications = applicationRepository.findByVendorIdOrderBySubmittedAtDesc(vendor.getId());
        assertThat(applications).singleElement().satisfies(a -> {
            assertThat(a.getProofDocumentKey()).isEqualTo(KEY);
            assertThat(a.getSocialLink()).isEqualTo("https://facebook.com/lotus");
            assertThat(a.getStatus()).isEqualTo(VendorApplicationStatus.PENDING);
        });
        verify(storage, never()).delete(anyString());
    }

    @Test
    void withLinkOnlyUploadsNothing() throws Exception {
        submit(validData(), null).andExpect(status().isCreated());

        Vendor vendor = vendorRepository.findByUserId(userId).orElseThrow();
        assertThat(vendor.isVerifiedDocument()).isFalse();
        assertThat(applicationRepository.findByVendorIdOrderBySubmittedAtDesc(vendor.getId()))
                .singleElement().satisfies(a -> {
                    assertThat(a.getProofDocumentKey()).isNull();
                    assertThat(a.getSocialLink()).isEqualTo("https://facebook.com/lotus");
                });
        verify(storage, never()).storePrivate(any());
    }

    @Test
    void worksWithoutJwtEvenWithAGarbageBearerHeader() throws Exception {
        mockMvc.perform(request(validData(), null).header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isCreated());
    }

    // ---- 400 ----

    @Test
    void missingBusinessName() throws Exception {
        expectFieldError(data("", "+94771234567", "PHOTOGRAPHER", "https://facebook.com/lotus"), null, "businessName");
    }

    @Test
    void badPhone() throws Exception {
        expectFieldError(data("Lotus Studio", "077-123", "PHOTOGRAPHER", "https://facebook.com/lotus"), null, "phone");
    }

    @Test
    void unknownCategoryProvesTheRepositoryIsInjected() throws Exception {
        expectFieldError(data("Lotus Studio", "+94771234567", "SPACESHIP", "https://facebook.com/lotus"), null,
                "category");
    }

    @Test
    void noProof() throws Exception {
        expectFieldError(data("Lotus Studio", "+94771234567", "PHOTOGRAPHER", null), null, "proof");
    }

    @Test
    void fakePdf() throws Exception {
        expectFieldError(validData(), new MockMultipartFile("proof", "proof.pdf", "application/pdf", PNG), "proof");
    }

    @Test
    void missingDataPartIsAFieldErrorAfterTheTokenCheck() throws Exception {
        expectFieldError(null, pdf(), "data");
    }

    @Test
    void dataThatIsNotJson() throws Exception {
        MockMultipartFile broken = new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE,
                "{not json".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart(URL).file(broken).header(VendorApplicationController.TOKEN_HEADER, TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
        verifyNoInteractions(storage);
    }

    // ---- 401 ----

    @Test
    void missingHeaderGivesOur401() throws Exception {
        mockMvc.perform(multipart(URL).file(dataPart(validData())).file(pdf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(VendorApplicationErrorCodes.APPLICATION_TOKEN_INVALID))
                .andExpect(jsonPath("$.message").value(VendorApplicationErrorCodes.INVALID_TOKEN_MESSAGE));
        verifyNoInteractions(gateway, storage);
    }

    @Test
    void badTokenFromTheGatewayGives401WithoutUpload() throws Exception {
        // What the step 5a adapter will throw
        when(gateway.requireApplicant(TOKEN)).thenThrow(new UnauthorizedException(
                VendorApplicationErrorCodes.INVALID_TOKEN_MESSAGE, VendorApplicationErrorCodes.APPLICATION_TOKEN_INVALID));

        submit(validData(), pdf())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(VendorApplicationErrorCodes.APPLICATION_TOKEN_INVALID));
        verifyNoInteractions(storage);
    }

    // ---- 409 ----

    @Test
    void existingPendingVendorGets409BeforeAnyUpload() throws Exception {
        insertVendor(userId, "PENDING");

        submit(validData(), pdf())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED));
        verify(storage, never()).storePrivate(any());
    }

    @Test
    void vendorAppearingDuringTheSaveGets409AndTheFileIsDeleted() throws Exception {
        // Race: the row shows up after checkCanApply, so the writer's re-check refuses it after the upload
        when(gateway.submitApplication(TOKEN)).thenAnswer(inv -> {
            insertVendor(userId, "PENDING");
            return userId;
        });

        submit(validData(), pdf())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED));
        verify(storage).storePrivate(any());
        verify(storage).delete(KEY);
    }

    // ---- Security and CORS ----

    @Test
    void getOnTheSamePathIsNotPublic() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void corsPreflightAllowsTheTokenHeader() throws Exception {
        mockMvc.perform(options(URL)
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "x-vendor-application-token,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS,
                        containsStringIgnoringCase("x-vendor-application-token")));
    }

    // ---- Helpers ----

    private void expectFieldError(String data, MockMultipartFile proof, String field) throws Exception {
        submit(data, proof)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$", not(hasKey("code"))))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == '" + field + "')]").exists());
        verify(storage, never()).storePrivate(any());
    }

    private ResultActions submit(String data, MockMultipartFile proof) throws Exception {
        return mockMvc.perform(request(data, proof));
    }

    private MockMultipartHttpServletRequestBuilder request(String data, MockMultipartFile proof) {
        MockMultipartHttpServletRequestBuilder builder = multipart(URL);
        if (data != null) {
            builder.file(dataPart(data));
        }
        if (proof != null) {
            builder.file(proof);
        }
        builder.header(VendorApplicationController.TOKEN_HEADER, TOKEN);
        return builder;
    }

    private static MockMultipartFile dataPart(String json) {
        return new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile pdf() {
        return new MockMultipartFile("proof", "proof.pdf", "application/pdf", PDF);
    }

    private static String validData() {
        return data("Lotus Studio", "+94771234567", "PHOTOGRAPHER", "https://facebook.com/lotus");
    }

    private static String data(String businessName, String phone, String category, String socialLink) {
        String link = socialLink == null ? "null" : "\"" + socialLink + "\"";
        return """
                {"businessName":"%s","phone":"%s","category":"%s","district":"COLOMBO",
                 "description":"Wedding photos in Colombo","socialLink":%s}
                """.formatted(businessName, phone, category, link);
    }

    // Plain SQL, so the test doesn't use the user module's entity or repository
    private Long insertVendorUser() {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, vendor_status, created_at, updated_at)
                values (concat('applicant-', uuid(), '@example.com'), 'hash', 'VENDOR', 'Applicant',
                        'APPLICATION_NOT_SUBMITTED', now(6), now(6))
                """).executeUpdate();
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }

    private void insertVendor(Long ownerId, String status) {
        Long categoryId = categoryRepository.findByCode("PHOTOGRAPHER").orElseThrow().getId();
        entityManager.createNativeQuery("""
                insert into vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                values (?1, ?2, 'Existing Vendor', 'KANDY', ?3, now(6), now(6))
                """)
                .setParameter(1, ownerId)
                .setParameter(2, categoryId)
                .setParameter(3, status)
                .executeUpdate();
    }
}
