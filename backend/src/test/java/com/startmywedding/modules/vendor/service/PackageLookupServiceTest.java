package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;

import jakarta.persistence.EntityManager;

// Real lookup against a throwaway MySQL with the seeded categories (skipped if Docker isn't running).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, PackageLookupService.class })
@Testcontainers(disabledWithoutDocker = true)
class PackageLookupServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private PackageLookup lookup;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorPackageRepository packageRepository;

    @Test
    void foundPackageHasAllFields() {
        Long couple = insertUser("COUPLE");
        Vendor vendor = saveVendor("Lookup Studio", "PHOTOGRAPHER", VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, "Gold Album", "125000.50", PackageVisibility.PUBLIC, null,
                PackageStatus.PUBLISHED);
        clear();

        PackageForTask found = lookup.findForTask(pkg.getId(), couple).orElseThrow();

        assertThat(found.id()).isEqualTo(pkg.getId());
        assertThat(found.vendorId()).isEqualTo(vendor.getId());
        assertThat(found.vendorBusinessName()).isEqualTo("Lookup Studio");
        assertThat(found.vendorCategoryCode()).isEqualTo("PHOTOGRAPHER");
        assertThat(found.name()).isEqualTo("Gold Album");
        assertThat(found.price()).isEqualByComparingTo(new BigDecimal("125000.5"));
        assertThat(found.published()).isTrue();
        assertThat(found.deleted()).isFalse();
        assertThat(found.vendorApproved()).isTrue();
    }

    @Test
    void unknownPackageIsEmpty() {
        assertThat(lookup.findForTask(999_999L, insertUser("COUPLE"))).isEmpty();
    }

    @Test
    void deletedPackageIsReturnedAsDeleted() {
        VendorPackage pkg = savePackage(approvedVendor(), "Old", "50000", PackageVisibility.PUBLIC, null,
                PackageStatus.PUBLISHED);
        pkg.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(pkg);
        clear();

        PackageForTask found = lookup.findForTask(pkg.getId(), insertUser("COUPLE")).orElseThrow();

        assertThat(found.deleted()).isTrue();
        assertThat(found.published()).isTrue();
    }

    @Test
    void unpublishedPackageIsReturnedAsNotPublished() {
        VendorPackage pkg = savePackage(approvedVendor(), "Paused", "50000", PackageVisibility.PUBLIC, null,
                PackageStatus.UNPUBLISHED);
        clear();

        PackageForTask found = lookup.findForTask(pkg.getId(), insertUser("COUPLE")).orElseThrow();

        assertThat(found.published()).isFalse();
        assertThat(found.deleted()).isFalse();
    }

    @Test
    void draftPackageIsReturnedAsNotPublished() {
        VendorPackage pkg = savePackage(approvedVendor(), "Draft", "50000", PackageVisibility.PUBLIC, null,
                PackageStatus.DRAFT);
        clear();

        assertThat(lookup.findForTask(pkg.getId(), insertUser("COUPLE")).orElseThrow().published()).isFalse();
    }

    @Test
    void privatePackageIsFoundForItsCouple() {
        Long couple = insertUser("COUPLE");
        VendorPackage pkg = savePackage(approvedVendor(), "Just for you", "40000", PackageVisibility.PRIVATE,
                couple, PackageStatus.PUBLISHED);
        clear();

        Optional<PackageForTask> found = lookup.findForTask(pkg.getId(), couple);

        assertThat(found).isPresent();
        assertThat(found.get().name()).isEqualTo("Just for you");
    }

    @Test
    void privatePackageIsEmptyForAnotherCouple() {
        Long owner = insertUser("COUPLE");
        Long other = insertUser("COUPLE");
        VendorPackage pkg = savePackage(approvedVendor(), "Just for you", "40000", PackageVisibility.PRIVATE,
                owner, PackageStatus.PUBLISHED);
        clear();

        assertThat(lookup.findForTask(pkg.getId(), other)).isEmpty();
    }

    @Test
    void privatePackageIsEmptyWithoutCouple() {
        VendorPackage pkg = savePackage(approvedVendor(), "Just for you", "40000", PackageVisibility.PRIVATE,
                insertUser("COUPLE"), PackageStatus.PUBLISHED);
        clear();

        assertThat(lookup.findForTask(pkg.getId(), null)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = "APPROVED", mode = EnumSource.Mode.EXCLUDE)
    void packageOfNotApprovedVendorIsReturnedWithFlag(VendorStatus status) {
        VendorPackage pkg = savePackage(saveVendor("Not Approved", "RECEPTION_HALL", status), "Hall",
                "300000", PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        clear();

        PackageForTask found = lookup.findForTask(pkg.getId(), insertUser("COUPLE")).orElseThrow();

        assertThat(found.vendorApproved()).isFalse();
        assertThat(found.vendorCategoryCode()).isEqualTo("RECEPTION_HALL");
    }

    // ---- findForBooking (SMW-133) ----

    @Test
    void bookingLookupHasDescriptionAndFeePercent() {
        Long couple = insertUser("COUPLE");
        Vendor vendor = saveVendor("Booking Studio", "PHOTOGRAPHER", VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, "Gold Album", "150000.00", PackageVisibility.PUBLIC, null,
                PackageStatus.PUBLISHED);
        pkg.setDescription("Two photographers and an album");
        pkg.setAdvancePercent(20);
        packageRepository.saveAndFlush(pkg);
        clear();

        PackageForBooking found = lookup.findForBooking(pkg.getId(), couple).orElseThrow();

        assertThat(found.id()).isEqualTo(pkg.getId());
        assertThat(found.vendorId()).isEqualTo(vendor.getId());
        assertThat(found.vendorBusinessName()).isEqualTo("Booking Studio");
        assertThat(found.vendorCategoryCode()).isEqualTo("PHOTOGRAPHER");
        assertThat(found.name()).isEqualTo("Gold Album");
        assertThat(found.description()).isEqualTo("Two photographers and an album");
        assertThat(found.price()).isEqualByComparingTo("150000");
        assertThat(found.advancePercent()).isEqualTo(20);
        assertThat(found.published()).isTrue();
        assertThat(found.deleted()).isFalse();
        assertThat(found.vendorApproved()).isTrue();
    }

    @Test
    void bookingLookupKeepsTheSameVisibilityRules() {
        Long owner = insertUser("COUPLE");
        VendorPackage pkg = savePackage(approvedVendor(), "Just for you", "40000", PackageVisibility.PRIVATE,
                owner, PackageStatus.PUBLISHED);
        pkg.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(pkg);
        clear();

        assertThat(lookup.findForBooking(pkg.getId(), insertUser("COUPLE"))).isEmpty();
        assertThat(lookup.findForBooking(null, owner)).isEmpty();
        assertThat(lookup.findForBooking(999_999L, owner)).isEmpty();
        PackageForBooking found = lookup.findForBooking(pkg.getId(), owner).orElseThrow();
        assertThat(found.deleted()).isTrue();
        assertThat(found.description()).isNull();
    }

    // ---- helpers ----

    private void clear() {
        entityManager.flush();
        entityManager.clear();
    }

    // Plain SQL insert, so the test doesn't use the user module's entity or repository.
    private Long insertUser(String role) {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', ?1, 'Test User', now(6), now(6))
                """)
                .setParameter(1, role)
                .executeUpdate();
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }

    private Vendor approvedVendor() {
        return saveVendor("Approved Vendor", "PHOTOGRAPHER", VendorStatus.APPROVED);
    }

    private Vendor saveVendor(String name, String categoryCode, VendorStatus status) {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(categoryRepository.findByCode(categoryCode).orElseThrow());
        vendor.setBusinessName(name);
        vendor.setDistrict(District.COLOMBO);
        vendor.setStatus(status);
        return vendorRepository.saveAndFlush(vendor);
    }

    private VendorPackage savePackage(Vendor vendor, String name, String price, PackageVisibility visibility,
            Long coupleId, PackageStatus status) {
        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setName(name);
        pkg.setPrice(new BigDecimal(price));
        pkg.setAdvancePercent(15);
        pkg.setVisibility(visibility);
        pkg.setCustomForCoupleId(coupleId);
        pkg.setStatus(status);
        return packageRepository.saveAndFlush(pkg);
    }
}
