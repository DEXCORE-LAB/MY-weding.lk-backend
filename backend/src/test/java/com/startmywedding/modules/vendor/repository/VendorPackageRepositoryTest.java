package com.startmywedding.modules.vendor.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;

import jakarta.persistence.EntityManager;

// SMW-109 package queries against a throwaway MySQL with the seeded categories (skipped without Docker).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class VendorPackageRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private CategoryAttributeRepository attributeRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorPackageRepository packageRepository;

    @Autowired
    private PackageAttributeValueRepository valueRepository;

    // ---- own packages ----

    @Test
    void findOwnedOnlyFindsTheVendorsOwnPackage() {
        Vendor mine = saveVendor(VendorStatus.APPROVED);
        Vendor other = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePublic(mine, PackageStatus.DRAFT, 0);
        clear();

        assertThat(packageRepository.findOwned(pkg.getId(), mine.getId())).isPresent();
        assertThat(packageRepository.findOwned(pkg.getId(), other.getId())).isEmpty();
        assertThat(packageRepository.findOwnedForUpdate(pkg.getId(), mine.getId())).isPresent();
        assertThat(packageRepository.findOwnedForUpdate(pkg.getId(), other.getId())).isEmpty();
    }

    @Test
    void findOwnedHidesDeletedPackages() {
        Vendor mine = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePublic(mine, PackageStatus.PUBLISHED, 0);
        softDelete(pkg);
        clear();

        assertThat(packageRepository.findOwned(pkg.getId(), mine.getId())).isEmpty();
        assertThat(packageRepository.findOwnedForUpdate(pkg.getId(), mine.getId())).isEmpty();
    }

    @Test
    void findAllOwnedListsEveryStatusAndVisibilityInDisplayOrder() {
        Vendor mine = saveVendor(VendorStatus.APPROVED);
        VendorPackage second = savePublic(mine, PackageStatus.PUBLISHED, 1);
        VendorPackage firstA = savePublic(mine, PackageStatus.DRAFT, 0);
        VendorPackage firstB = savePrivate(mine, insertUser("COUPLE"), PackageStatus.UNPUBLISHED, 0);
        softDelete(savePublic(mine, PackageStatus.PUBLISHED, 0));
        savePublic(saveVendor(VendorStatus.APPROVED), PackageStatus.PUBLISHED, 0);
        clear();

        assertThat(packageRepository.findAllOwned(mine.getId())).extracting(VendorPackage::getId)
                .containsExactly(firstA.getId(), firstB.getId(), second.getId());
    }

    @Test
    void maxDisplayOrderIsMinusOneWithoutPackages() {
        Vendor mine = saveVendor(VendorStatus.APPROVED);
        assertThat(packageRepository.findMaxDisplayOrder(mine.getId())).isEqualTo(-1);

        savePublic(mine, PackageStatus.DRAFT, 0);
        savePublic(mine, PackageStatus.DRAFT, 4);
        clear();

        assertThat(packageRepository.findMaxDisplayOrder(mine.getId())).isEqualTo(4);
    }

    // ---- couple's private packages ----

    @Test
    void couplePrivateListHasOnlyPublishedPackagesForThatCoupleFromApprovedVendors() {
        Long couple = insertUser("COUPLE");
        Vendor approved = saveVendor(VendorStatus.APPROVED);
        VendorPackage visible = savePrivate(approved, couple, PackageStatus.PUBLISHED, 0);
        savePrivate(approved, couple, PackageStatus.DRAFT, 1);
        savePrivate(approved, couple, PackageStatus.UNPUBLISHED, 2);
        savePrivate(approved, insertUser("COUPLE"), PackageStatus.PUBLISHED, 3);
        softDelete(savePrivate(approved, couple, PackageStatus.PUBLISHED, 4));
        savePublic(approved, PackageStatus.PUBLISHED, 5);
        savePrivate(saveVendor(VendorStatus.SUSPENDED), couple, PackageStatus.PUBLISHED, 0);
        clear();

        List<VendorPackage> found = packageRepository.findPrivatePublishedForCouple(couple);

        assertThat(found).extracting(VendorPackage::getId).containsExactly(visible.getId());
        assertThat(Hibernate.isInitialized(found.get(0).getVendor())).isTrue();
        assertThat(found.get(0).getVendor().getCategory().getCode()).isEqualTo("PHOTOGRAPHER");
    }

    // ---- compare ----

    @Test
    void compareFindsPublicAndOwnPrivatePackagesOnly() {
        Long couple = insertUser("COUPLE");
        Vendor approved = saveVendor(VendorStatus.APPROVED);
        VendorPackage pub = savePublic(approved, PackageStatus.PUBLISHED, 0);
        VendorPackage mine = savePrivate(approved, couple, PackageStatus.PUBLISHED, 1);
        VendorPackage theirs = savePrivate(approved, insertUser("COUPLE"), PackageStatus.PUBLISHED, 2);
        clear();
        List<Long> ids = List.of(pub.getId(), mine.getId(), theirs.getId());

        assertThat(packageRepository.findVisibleByIds(ids, couple)).extracting(VendorPackage::getId)
                .containsExactlyInAnyOrder(pub.getId(), mine.getId());
        // anonymous: no couple id, so only the public one
        assertThat(packageRepository.findVisibleByIds(ids, null)).extracting(VendorPackage::getId)
                .containsExactly(pub.getId());
    }

    @Test
    void compareSkipsDraftUnpublishedDeletedAndNotApprovedVendors() {
        Vendor approved = saveVendor(VendorStatus.APPROVED);
        VendorPackage draft = savePublic(approved, PackageStatus.DRAFT, 0);
        VendorPackage unpublished = savePublic(approved, PackageStatus.UNPUBLISHED, 1);
        VendorPackage deleted = savePublic(approved, PackageStatus.PUBLISHED, 2);
        softDelete(deleted);
        VendorPackage pending = savePublic(saveVendor(VendorStatus.PENDING), PackageStatus.PUBLISHED, 0);
        clear();

        assertThat(packageRepository.findVisibleByIds(
                List.of(draft.getId(), unpublished.getId(), deleted.getId(), pending.getId(), 999_999L), null))
                .isEmpty();
    }

    // ---- attribute values ----

    @Test
    void deleteByPackageIdRemovesOnlyThatPackagesValues() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePublic(vendor, PackageStatus.DRAFT, 0);
        VendorPackage other = savePublic(vendor, PackageStatus.DRAFT, 1);
        CategoryAttribute hours = attribute("coverage_hours");
        saveValue(pkg, hours, "8");
        saveValue(other, hours, "6");
        clear();

        assertThat(valueRepository.deleteByPackageId(pkg.getId())).isEqualTo(1);
        // same attribute again: the unique key must not complain
        saveValue(packageRepository.findById(pkg.getId()).orElseThrow(), attribute("coverage_hours"), "10");
        clear();

        assertThat(valueRepository.findByPackageIds(List.of(pkg.getId(), other.getId())))
                .extracting(PackageAttributeValue::getAttrValue).containsExactly("10", "6");
    }

    // ---- locked vendor lookup (VendorRepository) ----

    @Test
    void findByUserIdForUpdateReturnsTheVendorWithItsCategory() {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        clear();

        Vendor found = vendorRepository.findByUserIdForUpdate(vendor.getUserId()).orElseThrow();

        assertThat(found.getId()).isEqualTo(vendor.getId());
        assertThat(Hibernate.isInitialized(found.getCategory())).isTrue();
        assertThat(vendorRepository.findByUserIdForUpdate(insertUser("VENDOR"))).isEmpty();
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

    private Vendor saveVendor(VendorStatus status) {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(categoryRepository.findByCode("PHOTOGRAPHER").orElseThrow());
        vendor.setBusinessName("Test Vendor");
        vendor.setDistrict(District.COLOMBO);
        vendor.setStatus(status);
        return vendorRepository.saveAndFlush(vendor);
    }

    private VendorPackage savePublic(Vendor vendor, PackageStatus status, int order) {
        return savePackage(vendor, PackageVisibility.PUBLIC, null, status, order);
    }

    private VendorPackage savePrivate(Vendor vendor, Long couple, PackageStatus status, int order) {
        return savePackage(vendor, PackageVisibility.PRIVATE, couple, status, order);
    }

    private VendorPackage savePackage(Vendor vendor, PackageVisibility visibility, Long couple,
            PackageStatus status, int order) {
        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setName("Package");
        pkg.setPrice(new BigDecimal("50000"));
        pkg.setAdvancePercent(15);
        pkg.setVisibility(visibility);
        pkg.setCustomForCoupleId(couple);
        pkg.setStatus(status);
        pkg.setDisplayOrder(order);
        return packageRepository.saveAndFlush(pkg);
    }

    private void softDelete(VendorPackage pkg) {
        pkg.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(pkg);
    }

    private CategoryAttribute attribute(String key) {
        Long categoryId = categoryRepository.findByCode("PHOTOGRAPHER").orElseThrow().getId();
        return attributeRepository.findByCategoryIdOrderByDisplayOrderAsc(categoryId).stream()
                .filter(a -> a.getAttrKey().equals(key))
                .findFirst()
                .orElseThrow();
    }

    private void saveValue(VendorPackage pkg, CategoryAttribute attribute, String value) {
        PackageAttributeValue v = new PackageAttributeValue();
        v.setVendorPackage(pkg);
        v.setAttribute(attribute);
        v.setAttrValue(value);
        valueRepository.saveAndFlush(v);
    }
}
