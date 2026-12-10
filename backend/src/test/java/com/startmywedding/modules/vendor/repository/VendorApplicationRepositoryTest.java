package com.startmywedding.modules.vendor.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorApplication;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.entity.VendorCategory;

import jakarta.persistence.EntityManager;

// SMW-96 table on a throwaway MySQL (skipped if Docker isn't running). Flyway + ddl-auto=validate run too.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class VendorApplicationRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorApplicationRepository applicationRepository;

    @Test
    void savesApplicationAndReadsItBack() {
        Vendor vendor = saveVendor();
        // DATETIME(6) keeps microseconds
        Instant submittedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        VendorApplication application = newApplication(vendor, submittedAt);
        application.setProofDocumentKey("private/documents/3f2a.pdf");
        application.setSocialLink("https://facebook.com/test-vendor");
        applicationRepository.saveAndFlush(application);
        entityManager.clear();

        VendorApplication found = applicationRepository.findById(application.getId()).orElseThrow();
        assertThat(found.getVendorId()).isEqualTo(vendor.getId());
        assertThat(found.getSubmittedAt()).isEqualTo(submittedAt);
        assertThat(found.getProofDocumentKey()).isEqualTo("private/documents/3f2a.pdf");
        assertThat(found.getSocialLink()).isEqualTo("https://facebook.com/test-vendor");
        assertThat(found.getStatus()).isEqualTo(VendorApplicationStatus.PENDING);
        assertThat(found.getRejectionReason()).isNull();
        assertThat(found.getReviewedAt()).isNull();
        assertThat(found.getReviewedBy()).isNull();
        assertThat(found.getCreatedAt()).isNotNull();
    }

    @Test
    void keepsEveryApplicationOfAVendorNewestFirst() {
        Vendor vendor = saveVendor();
        Instant first = Instant.now().truncatedTo(ChronoUnit.MICROS).minus(3, ChronoUnit.DAYS);
        VendorApplication rejected = newApplication(vendor, first);
        rejected.setSocialLink("https://instagram.com/first-try");
        rejected.setStatus(VendorApplicationStatus.REJECTED);
        rejected.setRejectionReason("Proof link doesn't show the business");
        rejected.setReviewedAt(first.plus(1, ChronoUnit.DAYS));
        rejected.setReviewedBy(insertUser("ADMIN"));
        applicationRepository.saveAndFlush(rejected);

        VendorApplication again = newApplication(vendor, first.plus(2, ChronoUnit.DAYS));
        again.setProofDocumentKey("private/documents/second.pdf");
        applicationRepository.saveAndFlush(again);
        entityManager.clear();

        List<VendorApplication> history = applicationRepository.findByVendorIdOrderBySubmittedAtDesc(vendor.getId());
        assertThat(history).extracting(VendorApplication::getId).containsExactly(again.getId(), rejected.getId());
        assertThat(history.get(1).getStatus()).isEqualTo(VendorApplicationStatus.REJECTED);
        assertThat(history.get(1).getRejectionReason()).isEqualTo("Proof link doesn't show the business");
        assertThat(history.get(1).getReviewedBy()).isNotNull();
    }

    @Test
    void verifiedDocumentDefaultsToFalse() {
        VendorCategory category = saveCategory();
        // Plain SQL without the column, so the database default is what's tested
        entityManager.createNativeQuery("""
                insert into vendor (user_id, category_id, business_name, district, created_at, updated_at)
                values (?1, ?2, 'Raw Insert Vendor', 'COLOMBO', now(6), now(6))
                """)
                .setParameter(1, insertUser("VENDOR"))
                .setParameter(2, category.getId())
                .executeUpdate();
        Object raw = entityManager.createNativeQuery(
                "select verified_document from vendor where business_name = 'Raw Insert Vendor'").getSingleResult();
        // The MySQL driver reads BOOLEAN (TINYINT(1)) as a Java Boolean
        assertThat(raw).isEqualTo(Boolean.FALSE);

        // The entity starts at false too
        Vendor vendor = saveVendor();
        entityManager.clear();
        assertThat(vendorRepository.findById(vendor.getId()).orElseThrow().isVerifiedDocument()).isFalse();
    }

    @Test
    void applicationWithoutProofIsRejectedByTheDatabase() {
        VendorApplication application = newApplication(saveVendor(), Instant.now());

        assertThatThrownBy(() -> applicationRepository.saveAndFlush(application))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void applicationForUnknownVendorIsRejectedByTheDatabase() {
        VendorApplication application = new VendorApplication();
        application.setVendorId(999_999L);
        application.setSubmittedAt(Instant.now());
        application.setSocialLink("https://facebook.com/nobody");

        assertThatThrownBy(() -> applicationRepository.saveAndFlush(application))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private VendorApplication newApplication(Vendor vendor, Instant submittedAt) {
        VendorApplication application = new VendorApplication();
        application.setVendorId(vendor.getId());
        application.setSubmittedAt(submittedAt);
        return application;
    }

    private Vendor saveVendor() {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(saveCategory());
        vendor.setBusinessName("Test Vendor");
        vendor.setDistrict(District.KANDY);
        return vendorRepository.saveAndFlush(vendor);
    }

    // Test-only code, so it doesn't clash with the seeded categories
    private VendorCategory saveCategory() {
        return categoryRepository.findByCode("TEST_HALL").orElseGet(() -> {
            VendorCategory category = new VendorCategory();
            category.setCode("TEST_HALL");
            category.setName("Test Hall");
            return categoryRepository.saveAndFlush(category);
        });
    }

    // Plain SQL insert, so the test doesn't use the user module's entity or repository
    private Long insertUser(String role) {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', ?1, 'Test User', now(6), now(6))
                """)
                .setParameter(1, role)
                .executeUpdate();
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }
}
