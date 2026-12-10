package com.startmywedding.modules.vendor.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.vendor.entity.AttributeDataType;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.PackageEdit;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so any mismatch between the vendor entities and their tables fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class VendorRepositoryTest {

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

    @Autowired
    private PackageEditRepository editRepository;

    @Test
    void savesFullVendorAndReadsItBack() {
        VendorCategory hall = saveCategory("TEST_HALL", 1);
        CategoryAttribute tables = saveAttribute(hall, "table_count", 1);
        Vendor vendor = newVendor(hall, District.NUWARA_ELIYA);
        vendor.setDescription("A long description ".repeat(30));
        vendor.setLatitude(new BigDecimal("6.949700"));
        vendor.setLongitude(new BigDecimal("80.789100"));
        vendorRepository.saveAndFlush(vendor);
        VendorPackage pkg = packageRepository.saveAndFlush(newPublicPackage(vendor, "250000.50", PackageStatus.PUBLISHED));
        PackageAttributeValue value = new PackageAttributeValue();
        value.setVendorPackage(pkg);
        value.setAttribute(tables);
        value.setAttrValue("25");
        valueRepository.saveAndFlush(value);
        entityManager.clear();

        Vendor foundVendor = vendorRepository.findById(vendor.getId()).orElseThrow();
        assertThat(foundVendor.getStatus()).isEqualTo(VendorStatus.PENDING);
        assertThat(foundVendor.getDistrict()).isEqualTo(District.NUWARA_ELIYA);
        assertThat(foundVendor.getLatitude()).isEqualByComparingTo("6.949700");
        assertThat(foundVendor.getDescription()).hasSizeGreaterThan(255);
        assertThat(foundVendor.getCategory().getCode()).isEqualTo("TEST_HALL");
        assertThat(foundVendor.getCreatedAt()).isNotNull();

        VendorPackage foundPkg = packageRepository.findById(pkg.getId()).orElseThrow();
        assertThat(foundPkg.getPrice()).isEqualByComparingTo("250000.50");
        assertThat(foundPkg.getAdvancePercent()).isEqualTo(15);
        assertThat(foundPkg.isLocked()).isFalse();
        assertThat(foundPkg.getDeletedAt()).isNull();

        List<PackageAttributeValue> values = valueRepository.findByPackageIds(List.of(pkg.getId()));
        assertThat(values).singleElement().satisfies(v -> {
            assertThat(v.getAttrValue()).isEqualTo("25");
            assertThat(v.getAttribute().getAttrKey()).isEqualTo("table_count");
        });
    }

    @Test
    void categoryQueriesReturnActiveInOrderAndFindByCode() {
        // Orders after the 16 seeded categories, so these two come last
        VendorCategory second = saveCategory("TEST_PHOTO", 102);
        VendorCategory first = saveCategory("TEST_HALL", 101);
        VendorCategory inactive = saveCategory("TEST_OLD", 0);
        inactive.setActive(false);
        categoryRepository.saveAndFlush(inactive);
        saveAttribute(first, "chair_count", 2);
        saveAttribute(first, "max_guests", 1);

        List<String> activeCodes = categoryRepository.findByActiveTrueOrderByDisplayOrderAsc().stream()
                .map(VendorCategory::getCode)
                .toList();
        assertThat(activeCodes).endsWith("TEST_HALL", "TEST_PHOTO").doesNotContain("TEST_OLD");
        assertThat(categoryRepository.findByCode("TEST_PHOTO")).map(VendorCategory::getId).contains(second.getId());
        assertThat(attributeRepository.findByCategoryIdOrderByDisplayOrderAsc(first.getId()))
                .extracting(CategoryAttribute::getAttrKey)
                .containsExactly("max_guests", "chair_count");
    }

    @Test
    void approvedVendorFiltersWork() {
        VendorCategory hall = saveCategory("TEST_HALL", 1);
        VendorCategory photo = saveCategory("TEST_PHOTO", 2);
        Vendor colomboHall = saveVendor(hall, District.COLOMBO, VendorStatus.APPROVED);
        saveVendor(photo, District.KANDY, VendorStatus.APPROVED);
        Vendor pending = saveVendor(hall, District.COLOMBO, VendorStatus.PENDING);
        PageRequest page = PageRequest.of(0, 10);

        assertThat(vendorRepository.findApproved(null, null, null, null, page).getTotalElements()).isEqualTo(2);
        Page<Vendor> halls = vendorRepository.findApproved("TEST_HALL", null, null, null, page);
        assertThat(halls.getContent()).extracting(Vendor::getId).containsExactly(colomboHall.getId());
        assertThat(vendorRepository.findApproved(null, District.KANDY, null, null, page).getTotalElements()).isEqualTo(1);
        assertThat(vendorRepository.findApproved("TEST_HALL", District.KANDY, null, null, page).getTotalElements()).isZero();

        assertThat(vendorRepository.findApprovedById(colomboHall.getId())).isPresent();
        assertThat(vendorRepository.findApprovedById(pending.getId())).isEmpty();
        assertThat(vendorRepository.findByUserId(pending.getUserId())).map(Vendor::getId).contains(pending.getId());
    }

    @Test
    void secondVendorForTheSameUserIsRejected() {
        VendorCategory hall = saveCategory("TEST_HALL", 1);
        Vendor first = saveVendor(hall, District.COLOMBO, VendorStatus.APPROVED);
        Vendor second = newVendor(hall, District.GALLE);
        second.setUserId(first.getUserId());

        assertThatThrownBy(() -> vendorRepository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void softDeletedPackageIsNotReturned() {
        Vendor vendor = saveVendor(saveCategory("TEST_HALL", 1), District.COLOMBO, VendorStatus.APPROVED);
        VendorPackage kept = packageRepository.saveAndFlush(newPublicPackage(vendor, "100000", PackageStatus.PUBLISHED));
        VendorPackage deleted = newPublicPackage(vendor, "90000", PackageStatus.PUBLISHED);
        deleted.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(deleted);
        entityManager.clear();

        assertThat(packageRepository.findById(deleted.getId())).isEmpty();
        assertThat(packageRepository.findPublicPublishedByVendorId(vendor.getId()))
                .extracting(VendorPackage::getId)
                .containsExactly(kept.getId());
        assertThat(packageRepository.countPublicByVendorId(vendor.getId())).isEqualTo(1);
    }

    @Test
    void publicPackageQueriesFollowTheRules() {
        Vendor vendor = saveVendor(saveCategory("TEST_HALL", 1), District.COLOMBO, VendorStatus.APPROVED);
        VendorPackage second = newPublicPackage(vendor, "200000", PackageStatus.PUBLISHED);
        second.setDisplayOrder(2);
        packageRepository.saveAndFlush(second);
        VendorPackage first = newPublicPackage(vendor, "300000", PackageStatus.PUBLISHED);
        first.setDisplayOrder(1);
        packageRepository.saveAndFlush(first);
        packageRepository.saveAndFlush(newPublicPackage(vendor, "150000", PackageStatus.DRAFT));
        packageRepository.saveAndFlush(newPublicPackage(vendor, "150000", PackageStatus.UNPUBLISHED));
        packageRepository.saveAndFlush(newPrivatePackage(vendor, "50000"));

        assertThat(packageRepository.findPublicPublishedByVendorId(vendor.getId()))
                .extracting(VendorPackage::getId)
                .containsExactly(first.getId(), second.getId());
        // Drafts and unpublished count toward the limit, private ones don't
        assertThat(packageRepository.countPublicByVendorId(vendor.getId())).isEqualTo(4);
    }

    @Test
    void startingPriceIgnoresPrivateUnpublishedAndDeletedPackages() {
        VendorCategory hall = saveCategory("TEST_HALL", 1);
        Vendor vendor = saveVendor(hall, District.COLOMBO, VendorStatus.APPROVED);
        Vendor noPackages = saveVendor(hall, District.GALLE, VendorStatus.APPROVED);
        packageRepository.saveAndFlush(newPublicPackage(vendor, "200000", PackageStatus.PUBLISHED));
        packageRepository.saveAndFlush(newPublicPackage(vendor, "180000", PackageStatus.PUBLISHED));
        packageRepository.saveAndFlush(newPrivatePackage(vendor, "10000"));
        packageRepository.saveAndFlush(newPublicPackage(vendor, "20000", PackageStatus.UNPUBLISHED));
        packageRepository.saveAndFlush(newPublicPackage(vendor, "30000", PackageStatus.DRAFT));
        VendorPackage deleted = newPublicPackage(vendor, "40000", PackageStatus.PUBLISHED);
        deleted.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(deleted);

        Map<Long, BigDecimal> prices = packageRepository
                .findStartingPrices(List.of(vendor.getId(), noPackages.getId())).stream()
                .collect(Collectors.toMap(VendorStartingPrice::getVendorId, VendorStartingPrice::getStartingPrice));

        assertThat(prices).containsOnlyKeys(vendor.getId());
        assertThat(prices.get(vendor.getId())).isEqualByComparingTo("180000");
    }

    @Test
    void advancePercentOutsideTenToTwentyIsRejectedByTheDatabase() {
        Vendor vendor = saveVendor(saveCategory("TEST_HALL", 1), District.COLOMBO, VendorStatus.APPROVED);
        VendorPackage pkg = newPublicPackage(vendor, "100000", PackageStatus.DRAFT);
        pkg.setAdvancePercent(21);

        assertThatThrownBy(() -> packageRepository.saveAndFlush(pkg))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void privatePackageWithoutCoupleIsRejectedByTheDatabase() {
        Vendor vendor = saveVendor(saveCategory("TEST_HALL", 1), District.COLOMBO, VendorStatus.APPROVED);
        VendorPackage pkg = newPublicPackage(vendor, "100000", PackageStatus.DRAFT);
        pkg.setVisibility(PackageVisibility.PRIVATE);

        assertThatThrownBy(() -> packageRepository.saveAndFlush(pkg))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void publicPackageWithCoupleIsRejectedByTheDatabase() {
        Vendor vendor = saveVendor(saveCategory("TEST_HALL", 1), District.COLOMBO, VendorStatus.APPROVED);
        VendorPackage pkg = newPublicPackage(vendor, "100000", PackageStatus.DRAFT);
        pkg.setCustomForCoupleId(insertUser("COUPLE"));

        assertThatThrownBy(() -> packageRepository.saveAndFlush(pkg))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void packageEditsAreCountedInTheGivenRange() {
        Vendor vendor = saveVendor(saveCategory("TEST_HALL", 1), District.COLOMBO, VendorStatus.APPROVED);
        VendorPackage pkg = packageRepository.saveAndFlush(newPublicPackage(vendor, "100000", PackageStatus.PUBLISHED));
        for (int i = 0; i < 2; i++) {
            PackageEdit edit = new PackageEdit();
            edit.setVendorPackage(pkg);
            editRepository.saveAndFlush(edit);
        }
        Instant now = Instant.now();

        assertThat(editRepository.countEdits(pkg.getId(), now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS)))
                .isEqualTo(2);
        assertThat(editRepository.countEdits(pkg.getId(), now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS)))
                .isZero();
    }

    @Test
    void categoryChangesWhileRejected() {
        VendorCategory hall = saveCategory("TEST_HALL", 1);
        VendorCategory photo = saveCategory("TEST_PHOTO", 2);
        Vendor vendor = saveVendor(hall, District.COLOMBO, VendorStatus.REJECTED);
        Instant later = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MICROS);

        assertThat(vendorRepository.changeCategoryIfRejected(vendor.getId(), photo, later)).isEqualTo(1);

        // The query cleared the persistence context, so this reads the database
        Vendor reloaded = vendorRepository.findById(vendor.getId()).orElseThrow();
        assertThat(reloaded.getCategory().getCode()).isEqualTo("TEST_PHOTO");
        assertThat(reloaded.getUpdatedAt()).isEqualTo(later);
    }

    @Test
    void categoryDoesNotChangeWhenNotRejected() {
        VendorCategory hall = saveCategory("TEST_HALL", 1);
        VendorCategory photo = saveCategory("TEST_PHOTO", 2);
        Vendor vendor = saveVendor(hall, District.COLOMBO, VendorStatus.APPROVED);

        assertThat(vendorRepository.changeCategoryIfRejected(vendor.getId(), photo, Instant.now())).isZero();

        Vendor reloaded = vendorRepository.findById(vendor.getId()).orElseThrow();
        assertThat(reloaded.getCategory().getCode()).isEqualTo("TEST_HALL");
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

    private VendorCategory saveCategory(String code, int order) {
        VendorCategory category = new VendorCategory();
        category.setCode(code);
        category.setName(code);
        category.setDisplayOrder(order);
        return categoryRepository.saveAndFlush(category);
    }

    private CategoryAttribute saveAttribute(VendorCategory category, String key, int order) {
        CategoryAttribute attribute = new CategoryAttribute();
        attribute.setCategory(category);
        attribute.setAttrKey(key);
        attribute.setLabel(key);
        attribute.setDataType(AttributeDataType.INTEGER);
        attribute.setRequired(true);
        attribute.setDisplayOrder(order);
        return attributeRepository.saveAndFlush(attribute);
    }

    private Vendor newVendor(VendorCategory category, District district) {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(category);
        vendor.setBusinessName("Test Vendor");
        vendor.setDistrict(district);
        return vendor;
    }

    private Vendor saveVendor(VendorCategory category, District district, VendorStatus status) {
        Vendor vendor = newVendor(category, district);
        vendor.setStatus(status);
        return vendorRepository.saveAndFlush(vendor);
    }

    private VendorPackage newPublicPackage(Vendor vendor, String price, PackageStatus status) {
        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setName("Package");
        pkg.setPrice(new BigDecimal(price));
        pkg.setAdvancePercent(15);
        pkg.setVisibility(PackageVisibility.PUBLIC);
        pkg.setStatus(status);
        return pkg;
    }

    private VendorPackage newPrivatePackage(Vendor vendor, String price) {
        VendorPackage pkg = newPublicPackage(vendor, price, PackageStatus.PUBLISHED);
        pkg.setVisibility(PackageVisibility.PRIVATE);
        pkg.setCustomForCoupleId(insertUser("COUPLE"));
        return pkg;
    }
}
