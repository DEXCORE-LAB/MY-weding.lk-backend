package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.storage.StoredDocument;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.response.ApplicationDetailResponse;
import com.startmywedding.modules.vendor.dto.response.ApplicationSummaryResponse;
import com.startmywedding.modules.vendor.dto.response.PreviousApplicationResponse;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorApplication;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.repository.VendorApplicationRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;

import jakarta.persistence.EntityManager;

// Admin list and detail on a throwaway MySQL (skipped if Docker isn't running). Each test rolls back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, UserService.class, VendorApplicationReviewService.class,
        VendorApplicationReviewServiceDbTest.Config.class })
@Testcontainers(disabledWithoutDocker = true)
class VendorApplicationReviewServiceDbTest {

    private static final Instant DAY_1 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant DAY_2 = Instant.parse("2026-12-02T10:00:00Z");
    private static final Instant DAY_3 = Instant.parse("2026-12-03T10:00:00Z");

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class Config {
        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Autowired
    private VendorApplicationReviewService reviewService;

    @Autowired
    private UserService userService;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private VendorApplicationRepository applicationRepository;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private ApplicationProofStorage proofStorage;

    @Test
    void listFiltersByStatusNewestFirst() {
        Long old = application(vendor("Alpha"), DAY_1, VendorApplicationStatus.PENDING, "key-1", null);
        Long rejected = application(vendor("Beta"), DAY_2, VendorApplicationStatus.REJECTED, null, "https://b.lk");
        Long recent = application(vendor("Gamma"), DAY_3, VendorApplicationStatus.PENDING, null, "https://g.lk");
        reload();

        PageResponse<ApplicationSummaryResponse> pending = reviewService.list(VendorApplicationStatus.PENDING, 0, 20);
        assertThat(pending.content()).extracting(ApplicationSummaryResponse::id).containsExactly(recent, old);
        ApplicationSummaryResponse first = pending.content().get(0);
        assertThat(first.businessName()).isEqualTo("Gamma");
        assertThat(first.category().code()).isEqualTo("PHOTOGRAPHER");
        assertThat(first.district()).isEqualTo(District.KANDY);
        assertThat(first.email()).isEqualTo("gamma@example.com");
        assertThat(first.submittedAt()).isEqualTo(DAY_3);
        assertThat(first.hasProof()).isFalse();
        assertThat(first.socialLink()).isEqualTo("https://g.lk");
        assertThat(pending.content().get(1).hasProof()).isTrue();

        assertThat(reviewService.list(null, 0, 20).content()).extracting(ApplicationSummaryResponse::id)
                .containsExactly(recent, rejected, old);
    }

    @Test
    void listIsPaged() {
        Long vendorId = vendor("Alpha");
        Long first = application(vendorId, DAY_1, VendorApplicationStatus.REJECTED, "key-1", null);
        // Same time on purpose: the higher id comes first
        Long second = application(vendorId, DAY_1, VendorApplicationStatus.PENDING, "key-2", null);

        PageResponse<ApplicationSummaryResponse> page0 = reviewService.list(null, 0, 1);
        PageResponse<ApplicationSummaryResponse> page1 = reviewService.list(null, 1, 1);

        assertThat(page0.content()).extracting(ApplicationSummaryResponse::id).containsExactly(second);
        assertThat(page1.content()).extracting(ApplicationSummaryResponse::id).containsExactly(first);
        assertThat(page0.totalElements()).isEqualTo(2);
        assertThat(page0.last()).isFalse();
        assertThat(page1.last()).isTrue();
    }

    @Test
    void emptyListWorks() {
        assertThat(reviewService.list(VendorApplicationStatus.APPROVED, 0, 20).content()).isEmpty();
    }

    @Test
    void detailShowsTheVendorAndOnlyItsEarlierApplications() {
        Long vendorId = vendor("Alpha");
        Long first = application(vendorId, DAY_1, VendorApplicationStatus.REJECTED, null, "https://a.lk");
        VendorApplication rejected = applicationRepository.findById(first).orElseThrow();
        rejected.setRejectionReason("DETAILS_MISMATCH,OTHER,not-a-code");
        rejected.setRejectionNote("Please check the name");
        rejected.setReviewedAt(DAY_2);
        rejected.setReviewedBy(admin());
        Long current = application(vendorId, DAY_3, VendorApplicationStatus.PENDING, "key-1", null);
        application(vendor("Other"), DAY_1, VendorApplicationStatus.PENDING, "key-2", null);
        reload();

        ApplicationDetailResponse detail = reviewService.getDetail(current);

        assertThat(detail.status()).isEqualTo(VendorApplicationStatus.PENDING);
        assertThat(detail.hasProof()).isTrue();
        assertThat(detail.rejectionReasons()).isEmpty();
        assertThat(detail.vendor().id()).isEqualTo(vendorId);
        assertThat(detail.vendor().ownerName()).isEqualTo("Alpha Owner");
        assertThat(detail.vendor().businessName()).isEqualTo("Alpha");
        assertThat(detail.vendor().category().code()).isEqualTo("PHOTOGRAPHER");

        assertThat(detail.previousApplications()).hasSize(1);
        PreviousApplicationResponse previous = detail.previousApplications().get(0);
        assertThat(previous.id()).isEqualTo(first);
        // Unknown text in the column is skipped
        assertThat(previous.rejectionReasons())
                .containsExactly(RejectionReason.DETAILS_MISMATCH, RejectionReason.OTHER);
        assertThat(previous.rejectionNote()).isEqualTo("Please check the name");
        assertThat(previous.reviewedAt()).isEqualTo(DAY_2);

        // The old one has nothing before it, and doesn't list the newer one
        assertThat(reviewService.getDetail(first).previousApplications()).isEmpty();
    }

    @Test
    void unknownApplicationIsNotFound() {
        assertThatThrownBy(() -> reviewService.getDetail(999_999L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Application not found");
    }

    @Test
    void proofIsLoadedWithTheSavedKey() {
        Long id = application(vendor("Alpha"), DAY_1, VendorApplicationStatus.PENDING, "key-1", null);
        StoredDocument document = new StoredDocument(new ByteArrayResource(new byte[] { 1 }), "application/pdf", 1,
                "proof.pdf");
        when(proofStorage.load("key-1")).thenReturn(document);

        assertThat(reviewService.loadProof(id)).isSameAs(document);
    }

    @Test
    void noProofOrUnknownApplicationIsNotFound() {
        Long linkOnly = application(vendor("Alpha"), DAY_1, VendorApplicationStatus.PENDING, null, "https://a.lk");

        assertThatThrownBy(() -> reviewService.loadProof(linkOnly))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("This application has no PDF");
        assertThatThrownBy(() -> reviewService.loadProof(999_999L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Application not found");
        verifyNoInteractions(proofStorage);
    }

    // ---- Helpers ----

    private Long vendor(String name) {
        String email = name.toLowerCase() + "@example.com";
        Vendor vendor = new Vendor();
        vendor.setUserId(userService.createUser(email, "Password123", name + " Owner", null, Role.VENDOR).id());
        vendor.setCategory(categoryRepository.findByCode("PHOTOGRAPHER").orElseThrow());
        vendor.setBusinessName(name);
        vendor.setDistrict(District.KANDY);
        vendor.setEmail(email);
        return vendorRepository.saveAndFlush(vendor).getId();
    }

    private Long admin() {
        return userService.createUser("admin@example.com", "Password123", "Test Admin", null, Role.ADMIN).id();
    }

    private Long application(Long vendorId, Instant submittedAt, VendorApplicationStatus status, String key,
            String link) {
        VendorApplication application = new VendorApplication();
        application.setVendorId(vendorId);
        application.setSubmittedAt(submittedAt);
        application.setStatus(status);
        application.setProofDocumentKey(key);
        application.setSocialLink(link);
        return applicationRepository.saveAndFlush(application).getId();
    }

    // So the service reads from MySQL, not from the test's own objects
    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }
}
