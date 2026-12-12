package com.startmywedding.modules.admin.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.common.storage.StoredDocument;
import com.startmywedding.modules.vendor.dto.response.ApplicationDetailResponse;
import com.startmywedding.modules.vendor.dto.response.ApplicationSummaryResponse;
import com.startmywedding.modules.vendor.dto.response.CategorySummary;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.service.VendorApplicationReviewService;

// Real security rules, mocked service, no database
@WebMvcTest(AdminVendorApplicationController.class)
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class })
@TestPropertySource(properties = "jwt.secret=" + AdminVendorApplicationControllerTest.TEST_SECRET)
class AdminVendorApplicationControllerTest {

    // Test-only key
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktdGVzdC1vbmx5LXNlY3JldC1rZXk=";
    private static final String URL = "/api/v1/admin/vendor-applications";
    private static final Instant SUBMITTED = Instant.parse("2026-12-12T10:00:00Z");
    private static final CategorySummary CATEGORY = new CategorySummary(2L, "PHOTOGRAPHER", "Photographer");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private VendorApplicationReviewService reviewService;

    // ---- Who may use it ----

    @ParameterizedTest
    @ValueSource(strings = { URL, URL + "/12", URL + "/12/proof" })
    void anonymousGets401(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
        verifyNoInteractions(reviewService);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "COUPLE", "VENDOR" })
    void otherRolesGet403(Role role) throws Exception {
        for (String url : List.of(URL, URL + "/12", URL + "/12/proof")) {
            mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(reviewService);
    }

    // ---- List ----

    @Test
    void adminGetsTheList() throws Exception {
        when(reviewService.list(VendorApplicationStatus.PENDING, 0, 20)).thenReturn(new PageResponse<>(
                List.of(new ApplicationSummaryResponse(12L, "Lotus Studio", CATEGORY, District.COLOMBO,
                        "lotus@example.com", SUBMITTED, true, null, VendorApplicationStatus.PENDING)),
                0, 20, 1, 1, true));

        mockMvc.perform(get(URL).param("status", "PENDING").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(12))
                .andExpect(jsonPath("$.content[0].businessName").value("Lotus Studio"))
                .andExpect(jsonPath("$.content[0].category.code").value("PHOTOGRAPHER"))
                .andExpect(jsonPath("$.content[0].district").value("COLOMBO"))
                .andExpect(jsonPath("$.content[0].submittedAt").value("2026-12-12T10:00:00Z"))
                .andExpect(jsonPath("$.content[0].hasProof").value(true))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void noStatusMeansAll() throws Exception {
        mockMvc.perform(get(URL).param("page", "2").param("size", "5")
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isOk());
        verify(reviewService).list(null, 2, 5);
    }

    @ParameterizedTest
    @ValueSource(strings = { "status=PENDING_REVIEW", "page=-1", "size=0", "size=51" })
    void badParametersGet400(String query) throws Exception {
        mockMvc.perform(get(URL + "?" + query).header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isBadRequest());
        verify(reviewService, never()).list(any(), anyInt(), anyInt());
    }

    // ---- Detail ----

    @Test
    void adminGetsOneApplication() throws Exception {
        when(reviewService.getDetail(12L)).thenReturn(new ApplicationDetailResponse(12L,
                VendorApplicationStatus.PENDING, SUBMITTED, true, null, List.of(), null, null, null,
                new ApplicationDetailResponse.Applicant(5L, 40L, "Lotus Owner", "Lotus Studio", CATEGORY,
                        District.COLOMBO, "Photos", "0771234567", "lotus@example.com"),
                List.of()));

        mockMvc.perform(get(URL + "/12").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.vendor.ownerName").value("Lotus Owner"))
                .andExpect(jsonPath("$.rejectionReasons").isEmpty())
                .andExpect(jsonPath("$.previousApplications").isEmpty());
    }

    @Test
    void unknownApplicationGets404() throws Exception {
        when(reviewService.getDetail(99L)).thenThrow(new ResourceNotFoundException("Application not found"));

        mockMvc.perform(get(URL + "/99").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Application not found"));
    }

    // ---- Proof PDF ----

    @Test
    void adminGetsThePdfInline() throws Exception {
        byte[] pdf = "%PDF-1.7 test".getBytes(StandardCharsets.US_ASCII);
        // A nasty original name and a wrong saved type must not reach the response
        when(reviewService.loadProof(12L)).thenReturn(new StoredDocument(new ByteArrayResource(pdf), "text/html",
                pdf.length, "evil\"\r\nX-Bad: 1.html"));

        mockMvc.perform(get(URL + "/12/proof").header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(pdf))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, pdf.length))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"vendor-application-12-proof.pdf\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    // Swagger UI sends Accept: application/pdf, and the error must still be our JSON
    @ParameterizedTest
    @ValueSource(strings = { "*/*", "application/pdf" })
    void missingPdfGets404Json(String accept) throws Exception {
        when(reviewService.loadProof(12L)).thenThrow(new ResourceNotFoundException("This application has no PDF"));

        mockMvc.perform(get(URL + "/12/proof").header(HttpHeaders.ACCEPT, accept)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.ADMIN)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("This application has no PDF"));
    }

    private String bearer(Role role) {
        return "Bearer " + jwtService.generateAccessToken(1L, "user@example.com", role);
    }
}
