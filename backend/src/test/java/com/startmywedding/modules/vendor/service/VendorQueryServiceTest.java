package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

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
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.vendor.dto.response.CategoryResponse;
import com.startmywedding.modules.vendor.dto.response.PackageAttributeResponse;
import com.startmywedding.modules.vendor.dto.response.PackageResponse;
import com.startmywedding.modules.vendor.dto.response.VendorDetailResponse;
import com.startmywedding.modules.vendor.dto.response.VendorMeResponse;
import com.startmywedding.modules.vendor.dto.response.VendorSummaryResponse;
import com.startmywedding.modules.vendor.entity.AttributeDataType;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.CategoryAttributeRepository;
import com.startmywedding.modules.vendor.repository.PackageAttributeValueRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;

import jakarta.persistence.EntityManager;

// Real service against a throwaway MySQL with the seeded categories (skipped if Docker isn't running).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, VendorQueryService.class })
@Testcontainers(disabledWithoutDocker = true)
class VendorQueryServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private VendorQueryService service;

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

    // ---- categories ----

    @Test
    void listCategoriesReturnsSeededCategoriesWithTheirFields() {
        List<CategoryResponse> categories = service.listCategories();

        assertThat(categories).hasSize(16);
        CategoryResponse hall = categories.get(0);
        assertThat(hall.code()).isEqualTo("RECEPTION_HALL");
        assertThat(hall.name()).isEqualTo("Reception Hall");
        assertThat(hall.attributes()).extracting(a -> a.key())
                .containsExactly("max_guests", "table_count", "chair_count", "menu_included");
        assertThat(hall.attributes().get(0).dataType()).isEqualTo(AttributeDataType.INTEGER);
        assertThat(hall.attributes().get(0).unit()).isEqualTo("guests");
        assertThat(hall.attributes().get(0).required()).isTrue();
        assertThat(categories.get(15).code()).isEqualTo("WEDDING_ASTROLOGER");
    }

    @Test
    void inactiveCategoryIsNotListed() {
        VendorCategory astrologer = category("WEDDING_ASTROLOGER");
        astrologer.setActive(false);
        categoryRepository.saveAndFlush(astrologer);

        assertThat(service.listCategories()).hasSize(15)
                .extracting(CategoryResponse::code).doesNotContain("WEDDING_ASTROLOGER");
    }

    // ---- vendor list ----

    @Test
    void listShowsOnlyApprovedVendorsSortedByName() {
        Vendor beta = saveVendor("Beta Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        Vendor alpha = saveVendor("Alpha Studio", "PHOTOGRAPHER", District.KANDY, VendorStatus.APPROVED);
        saveVendor("Aaa Pending", "RECEPTION_HALL", District.COLOMBO, VendorStatus.PENDING);
        saveVendor("Aab Rejected", "RECEPTION_HALL", District.COLOMBO, VendorStatus.REJECTED);
        saveVendor("Aac Suspended", "RECEPTION_HALL", District.COLOMBO, VendorStatus.SUSPENDED);
        clear();

        PageResponse<VendorSummaryResponse> page = list(null, null, null, null, 0, 12);

        assertThat(page.content()).extracting(VendorSummaryResponse::id).containsExactly(alpha.getId(), beta.getId());
        assertThat(page.totalElements()).isEqualTo(2);
    }

    @Test
    void sameNameIsOrderedById() {
        Vendor first = saveVendor("Same Name", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        Vendor second = saveVendor("Same Name", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        clear();

        assertThat(list(null, null, null, null, 0, 12).content()).extracting(VendorSummaryResponse::id)
                .containsExactly(first.getId(), second.getId());
    }

    @Test
    void pagingMetadataIsFilled() {
        saveVendor("A", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        saveVendor("B", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        Vendor c = saveVendor("C", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        clear();

        PageResponse<VendorSummaryResponse> second = list(null, null, null, null, 1, 2);

        assertThat(second.content()).extracting(VendorSummaryResponse::id).containsExactly(c.getId());
        assertThat(second.page()).isEqualTo(1);
        assertThat(second.size()).isEqualTo(2);
        assertThat(second.totalElements()).isEqualTo(3);
        assertThat(second.totalPages()).isEqualTo(2);
        assertThat(second.last()).isTrue();
    }

    @Test
    void categoryAndDistrictFiltersWork() {
        Vendor colomboHall = saveVendor("Colombo Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        Vendor colomboPhoto = saveVendor("Colombo Photo", "PHOTOGRAPHER", District.COLOMBO, VendorStatus.APPROVED);
        saveVendor("Kandy Photo", "PHOTOGRAPHER", District.KANDY, VendorStatus.APPROVED);
        clear();

        assertThat(list("PHOTOGRAPHER", District.COLOMBO, null, null, 0, 12).content())
                .extracting(VendorSummaryResponse::id).containsExactly(colomboPhoto.getId());
        assertThat(list(null, District.COLOMBO, null, null, 0, 12).content())
                .extracting(VendorSummaryResponse::id).containsExactly(colomboHall.getId(), colomboPhoto.getId());
        assertThat(list("RECEPTION_HALL", null, null, null, 0, 12).totalElements()).isEqualTo(1);
        // Blank category means no filter, unknown category means nothing matches
        assertThat(list("  ", null, null, null, 0, 12).totalElements()).isEqualTo(3);
        assertThat(list("NOT_A_CATEGORY", null, null, null, 0, 12).content()).isEmpty();
    }

    @Test
    void summaryHasStartingPriceShortDescriptionAndEmptyExtras() {
        Vendor vendor = saveVendor("Priced Hall", "RECEPTION_HALL", District.GALLE, VendorStatus.APPROVED);
        vendor.setDescription("word ".repeat(50));
        vendorRepository.saveAndFlush(vendor);
        savePackage(vendor, "200000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        savePackage(vendor, "150000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 2);
        savePackage(vendor, "10000", PackageVisibility.PRIVATE, PackageStatus.PUBLISHED, 3);
        savePackage(vendor, "20000", PackageVisibility.PUBLIC, PackageStatus.DRAFT, 4);
        savePackage(vendor, "30000", PackageVisibility.PUBLIC, PackageStatus.UNPUBLISHED, 5);
        deleted(savePackage(vendor, "40000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 6));
        Vendor noPackages = saveVendor("Zero Packages", "RECEPTION_HALL", District.GALLE, VendorStatus.APPROVED);
        clear();

        List<VendorSummaryResponse> content = list(null, null, null, null, 0, 12).content();

        VendorSummaryResponse priced = content.get(0);
        assertThat(priced.startingPrice()).isEqualByComparingTo("150000");
        assertThat(priced.category().code()).isEqualTo("RECEPTION_HALL");
        assertThat(priced.district()).isEqualTo(District.GALLE);
        assertThat(priced.shortDescription()).endsWith("…").hasSizeLessThanOrEqualTo(141);
        assertThat(priced.coverImageUrl()).isNull();
        assertThat(priced.averageRating()).isNull();
        assertThat(priced.reviewCount()).isZero();
        assertThat(content.get(1).id()).isEqualTo(noPackages.getId());
        assertThat(content.get(1).startingPrice()).isNull();
    }

    @Test
    void budgetFilterUsesTheStartingPrice() {
        Vendor cheap = saveVendor("A Cheap", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        savePackage(cheap, "100000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        savePackage(cheap, "400000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 2);
        Vendor pricey = saveVendor("B Pricey", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        savePackage(pricey, "250000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        Vendor none = saveVendor("C No Packages", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        // Only cheap packages are private, draft or deleted, so they must not count
        Vendor tricky = saveVendor("D Tricky", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        savePackage(tricky, "300000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        savePackage(tricky, "40000", PackageVisibility.PRIVATE, PackageStatus.PUBLISHED, 2);
        savePackage(tricky, "45000", PackageVisibility.PUBLIC, PackageStatus.DRAFT, 3);
        deleted(savePackage(tricky, "30000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 4));
        clear();

        assertThat(ids(list(null, null, null, null, 0, 12)))
                .containsExactly(cheap.getId(), pricey.getId(), none.getId(), tricky.getId());
        assertThat(ids(list(null, null, new BigDecimal("50000"), new BigDecimal("200000"), 0, 12)))
                .containsExactly(cheap.getId());
        assertThat(ids(list(null, null, new BigDecimal("200000"), null, 0, 12)))
                .containsExactly(pricey.getId(), tricky.getId());
        assertThat(ids(list(null, null, null, new BigDecimal("50000"), 0, 12))).isEmpty();
        // Both bounds are inclusive
        assertThat(ids(list(null, null, new BigDecimal("250000"), new BigDecimal("250000"), 0, 12)))
                .containsExactly(pricey.getId());
        assertThat(list(null, null, new BigDecimal("50000"), new BigDecimal("200000"), 0, 12).totalElements())
                .isEqualTo(1);
    }

    @Test
    void minPriceAboveMaxPriceIsRejected() {
        assertThatThrownBy(() -> list(null, null, new BigDecimal("5"), new BigDecimal("1"), 0, 12))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("minPrice must not be greater than maxPrice");
    }

    // ---- vendor detail ----

    @Test
    void detailShowsOnlyPublicPublishedPackagesInOrderWithAttributes() {
        Vendor vendor = saveVendor("Detail Hall", "RECEPTION_HALL", District.NUWARA_ELIYA, VendorStatus.APPROVED);
        vendor.setDescription("Full description");
        vendor.setAddress("1 Demo Road");
        vendor.setLatitude(new BigDecimal("6.949700"));
        vendor.setLongitude(new BigDecimal("80.789100"));
        vendor.setPhone("0771234567");
        vendor.setWebsiteUrl("https://example.com");
        vendorRepository.saveAndFlush(vendor);
        VendorPackage second = savePackage(vendor, "300000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 2);
        VendorPackage first = savePackage(vendor, "250000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        savePackage(vendor, "10000", PackageVisibility.PRIVATE, PackageStatus.PUBLISHED, 0);
        savePackage(vendor, "20000", PackageVisibility.PUBLIC, PackageStatus.DRAFT, 0);
        savePackage(vendor, "30000", PackageVisibility.PUBLIC, PackageStatus.UNPUBLISHED, 0);
        deleted(savePackage(vendor, "40000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 0));
        // Saved in reverse order: the response follows the attribute display order
        saveValue(first, "RECEPTION_HALL", "chair_count", "250");
        saveValue(first, "RECEPTION_HALL", "max_guests", "300");
        clear();

        VendorDetailResponse detail = service.getVendor(vendor.getId());

        assertThat(detail.businessName()).isEqualTo("Detail Hall");
        assertThat(detail.category().code()).isEqualTo("RECEPTION_HALL");
        assertThat(detail.district()).isEqualTo(District.NUWARA_ELIYA);
        assertThat(detail.description()).isEqualTo("Full description");
        assertThat(detail.latitude()).isEqualByComparingTo("6.949700");
        assertThat(detail.websiteUrl()).isEqualTo("https://example.com");
        assertThat(detail.facebookUrl()).isNull();
        assertThat(detail.startingPrice()).isEqualByComparingTo("250000");
        assertThat(detail.averageRating()).isNull();
        assertThat(detail.reviewCount()).isZero();
        assertThat(detail.packages()).extracting(PackageResponse::id).containsExactly(first.getId(), second.getId());

        PackageResponse pkg = detail.packages().get(0);
        assertThat(pkg.advancePercent()).isEqualTo(15);
        assertThat(pkg.price()).isEqualByComparingTo("250000");
        assertThat(pkg.attributes()).extracting(PackageAttributeResponse::key)
                .containsExactly("max_guests", "chair_count");
        PackageAttributeResponse guests = pkg.attributes().get(0);
        assertThat(guests.label()).isEqualTo("Maximum guests");
        assertThat(guests.unit()).isEqualTo("guests");
        assertThat(guests.dataType()).isEqualTo(AttributeDataType.INTEGER);
        assertThat(guests.value()).isEqualTo("300");
        assertThat(detail.packages().get(1).attributes()).isEmpty();
    }

    @Test
    void detailWithoutPackagesHasNoStartingPrice() {
        Vendor vendor = saveVendor("Empty Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        clear();

        VendorDetailResponse detail = service.getVendor(vendor.getId());

        assertThat(detail.packages()).isEmpty();
        assertThat(detail.startingPrice()).isNull();
    }

    @Test
    void detailOfNotApprovedOrUnknownVendorIsNotFound() {
        Vendor pending = saveVendor("Pending Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.PENDING);
        Vendor suspended = saveVendor("Suspended Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.SUSPENDED);
        clear();

        for (Long id : List.of(pending.getId(), suspended.getId(), 999_999L)) {
            assertThatThrownBy(() -> service.getVendor(id))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("Vendor not found");
        }
    }

    // ---- verified badge (SMW-98) ----

    @Test
    void verifiedIsTrueOnlyForApprovedVendorsWithAPdf() {
        Vendor pdf = verified(saveVendor("A Pdf Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED));
        Vendor linkOnly = saveVendor("B Link Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        clear();

        List<VendorSummaryResponse> content = list(null, null, null, null, 0, 12).content();

        assertThat(content).extracting(VendorSummaryResponse::id, VendorSummaryResponse::verifiedDocument)
                .containsExactly(tuple(pdf.getId(), true), tuple(linkOnly.getId(), false));
        assertThat(service.getVendor(pdf.getId()).verifiedDocument()).isTrue();
        assertThat(service.getVendor(linkOnly.getId()).verifiedDocument()).isFalse();
    }

    @Test
    void notApprovedVendorWithAPdfIsNeverShownAsVerified() {
        Vendor approved = saveVendor("Approved Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        Vendor pending = verified(saveVendor("Pending Pdf", "RECEPTION_HALL", District.COLOMBO, VendorStatus.PENDING));
        Vendor rejected = verified(saveVendor("Rejected Pdf", "RECEPTION_HALL", District.COLOMBO,
                VendorStatus.REJECTED));
        Vendor suspended = verified(saveVendor("Suspended Pdf", "RECEPTION_HALL", District.COLOMBO,
                VendorStatus.SUSPENDED));
        clear();

        assertThat(list(null, null, null, null, 0, 12).content())
                .extracting(VendorSummaryResponse::id).containsExactly(approved.getId());
        assertThat(list(null, null, null, null, 0, 12).content())
                .noneMatch(VendorSummaryResponse::verifiedDocument);
        for (Long id : List.of(pending.getId(), rejected.getId(), suspended.getId())) {
            assertThatThrownBy(() -> service.getVendor(id)).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    // ---- business name by user (used by the forum) ----

    @Test
    void businessNameIsFoundByUserIdForAnyStatus() {
        Vendor approved = saveVendor("Approved Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        Vendor pending = saveVendor("Pending Studio", "PHOTOGRAPHER", District.KANDY, VendorStatus.PENDING);
        clear();

        assertThat(service.findBusinessNameByUserId(approved.getUserId())).contains("Approved Hall");
        assertThat(service.findBusinessNameByUserId(pending.getUserId())).contains("Pending Studio");
    }

    @Test
    void businessNameIsEmptyForAUserWithoutAVendorProfile() {
        Long couple = insertUser("COUPLE");
        clear();

        assertThat(service.findBusinessNameByUserId(couple)).isEmpty();
        assertThat(service.findBusinessNameByUserId(999_999L)).isEmpty();
    }

    // ---- the logged-in vendor's own profile (SMW-110) ----

    @Test
    void mineReturnsTheCategoryForAnApprovedVendorWithNoPackages() {
        Vendor vendor = saveVendor("No Package Studio", "PHOTOGRAPHER", District.KANDY, VendorStatus.APPROVED);
        VendorCategory photographer = category("PHOTOGRAPHER");
        clear();

        VendorMeResponse mine = service.getMine(vendor.getUserId());

        assertThat(mine.id()).isEqualTo(vendor.getId());
        assertThat(mine.businessName()).isEqualTo("No Package Studio");
        assertThat(mine.district()).isEqualTo(District.KANDY);
        assertThat(mine.category().id()).isEqualTo(photographer.getId());
        assertThat(mine.category().code()).isEqualTo("PHOTOGRAPHER");
        assertThat(mine.category().name()).isEqualTo(photographer.getName());
        assertThat(mine.verifiedDocument()).isFalse();
    }

    @Test
    void mineStillReturnsAnInactiveCategory() {
        Vendor vendor = saveVendor("Astro Vendor", "WEDDING_ASTROLOGER", District.COLOMBO, VendorStatus.APPROVED);
        VendorCategory astrologer = category("WEDDING_ASTROLOGER");
        astrologer.setActive(false);
        categoryRepository.saveAndFlush(astrologer);
        clear();

        VendorMeResponse mine = service.getMine(vendor.getUserId());

        assertThat(mine.category().id()).isEqualTo(astrologer.getId());
        assertThat(mine.category().code()).isEqualTo("WEDDING_ASTROLOGER");
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = { "PENDING", "REJECTED", "SUSPENDED" })
    void mineIsForbiddenForANotApprovedVendor(VendorStatus status) {
        Vendor vendor = saveVendor("Not Approved", "PHOTOGRAPHER", District.COLOMBO, status);
        clear();

        assertNotApproved(vendor.getUserId());
    }

    @Test
    void mineIsForbiddenForAUserWithoutAVendorRow() {
        Long vendorUser = insertUser("VENDOR");
        clear();

        assertNotApproved(vendorUser);
        assertNotApproved(999_999L);
    }

    private void assertNotApproved(Long userId) {
        assertThatThrownBy(() -> service.getMine(userId))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage(PackageErrorCodes.NOT_APPROVED_MESSAGE)
                .extracting(e -> ((ForbiddenException) e).getCode())
                .isEqualTo(PackageErrorCodes.VENDOR_NOT_APPROVED);
    }

    // ---- helpers ----

    private PageResponse<VendorSummaryResponse> list(String category, District district, BigDecimal min,
            BigDecimal max, int page, int size) {
        return service.listVendors(category, district, min, max, page, size);
    }

    private static List<Long> ids(PageResponse<VendorSummaryResponse> page) {
        return page.content().stream().map(VendorSummaryResponse::id).toList();
    }

    // Write everything and empty the session, so the service really reads from MySQL.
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

    private VendorCategory category(String code) {
        return categoryRepository.findByCode(code).orElseThrow();
    }

    private Vendor saveVendor(String name, String categoryCode, District district, VendorStatus status) {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(category(categoryCode));
        vendor.setBusinessName(name);
        vendor.setDistrict(district);
        vendor.setStatus(status);
        return vendorRepository.saveAndFlush(vendor);
    }

    // Same as a vendor whose SMW-96 application had a PDF
    private Vendor verified(Vendor vendor) {
        vendor.setVerifiedDocument(true);
        return vendorRepository.saveAndFlush(vendor);
    }

    private VendorPackage savePackage(Vendor vendor, String price, PackageVisibility visibility,
            PackageStatus status, int order) {
        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setName("Package " + price);
        pkg.setPrice(new BigDecimal(price));
        pkg.setAdvancePercent(15);
        pkg.setVisibility(visibility);
        pkg.setStatus(status);
        pkg.setDisplayOrder(order);
        if (visibility == PackageVisibility.PRIVATE) {
            pkg.setCustomForCoupleId(insertUser("COUPLE"));
        }
        return packageRepository.saveAndFlush(pkg);
    }

    private void deleted(VendorPackage pkg) {
        pkg.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(pkg);
    }

    private void saveValue(VendorPackage pkg, String categoryCode, String key, String value) {
        CategoryAttribute attribute = attributeRepository
                .findByCategoryIdOrderByDisplayOrderAsc(category(categoryCode).getId()).stream()
                .filter(a -> a.getAttrKey().equals(key))
                .findFirst()
                .orElseThrow();
        PackageAttributeValue v = new PackageAttributeValue();
        v.setVendorPackage(pkg);
        v.setAttribute(attribute);
        v.setAttrValue(value);
        valueRepository.saveAndFlush(v);
    }
}
