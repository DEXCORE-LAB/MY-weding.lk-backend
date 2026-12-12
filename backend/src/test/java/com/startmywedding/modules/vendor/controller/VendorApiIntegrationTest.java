package com.startmywedding.modules.vendor.controller;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.CategoryAttributeRepository;
import com.startmywedding.modules.vendor.repository.PackageAttributeValueRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.VendorQueryService;

import jakarta.persistence.EntityManager;

// Real HTTP -> real security rules -> controllers -> service -> throwaway MySQL. No Mongo, no token.
// Each test runs in a transaction that is rolled back; MockMvc uses the same thread, so it sees the test data.
@WebMvcTest({ VendorController.class, CategoryController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorQueryService.class })
@TestPropertySource(properties = "jwt.secret=" + VendorApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class VendorApiIntegrationTest {

    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1kby1ub3QtdXNlLWluLXJlYWwtYXBwcy0wMTIzNDU2Nzg5";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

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
    void categoriesArePublicAndHaveTheirFields() throws Exception {
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(16))
                .andExpect(jsonPath("$[0].code").value("RECEPTION_HALL"))
                .andExpect(jsonPath("$[0].name").value("Reception Hall"))
                .andExpect(jsonPath("$[0].description").isNotEmpty())
                .andExpect(jsonPath("$[0].attributes.length()").value(4))
                .andExpect(jsonPath("$[0].attributes[0].key").value("max_guests"))
                .andExpect(jsonPath("$[0].attributes[0].label").value("Maximum guests"))
                .andExpect(jsonPath("$[0].attributes[0].dataType").value("INTEGER"))
                .andExpect(jsonPath("$[0].attributes[0].unit").value("guests"))
                .andExpect(jsonPath("$[0].attributes[0].required").value(true))
                .andExpect(jsonPath("$[0].attributes[3].unit").value(nullValue()))
                .andExpect(jsonPath("$[15].code").value("WEDDING_ASTROLOGER"));
    }

    // ---- vendor list ----

    @Test
    void listIsPublicAndShowsOnlyApprovedVendorsInTheAgreedShape() throws Exception {
        Vendor approved = saveVendor("Demo Lotus Hall", "RECEPTION_HALL", District.NUWARA_ELIYA, VendorStatus.APPROVED);
        approved.setDescription("word ".repeat(50));
        vendorRepository.saveAndFlush(approved);
        savePackage(approved, "250000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        savePackage(approved, "50000", PackageVisibility.PUBLIC, PackageStatus.DRAFT, 2);
        saveVendor("Aaa Pending", "RECEPTION_HALL", District.COLOMBO, VendorStatus.PENDING);
        saveVendor("Aab Suspended", "RECEPTION_HALL", District.COLOMBO, VendorStatus.SUSPENDED);
        clear();

        mockMvc.perform(get("/api/v1/vendors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(approved.getId()))
                .andExpect(jsonPath("$.content[0].businessName").value("Demo Lotus Hall"))
                .andExpect(jsonPath("$.content[0].category.id").isNumber())
                .andExpect(jsonPath("$.content[0].category.code").value("RECEPTION_HALL"))
                .andExpect(jsonPath("$.content[0].category.name").value("Reception Hall"))
                .andExpect(jsonPath("$.content[0].district").value("NUWARA_ELIYA"))
                .andExpect(jsonPath("$.content[0].shortDescription", endsWith("…")))
                .andExpect(jsonPath("$.content[0].startingPrice").value(250000.0))
                .andExpect(jsonPath("$.content[0]", hasKey("coverImageUrl")))
                .andExpect(jsonPath("$.content[0].coverImageUrl").value(nullValue()))
                .andExpect(jsonPath("$.content[0]", hasKey("averageRating")))
                .andExpect(jsonPath("$.content[0].averageRating").value(nullValue()))
                .andExpect(jsonPath("$.content[0].reviewCount").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(12))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.last").value(true));
    }

    @Test
    void vendorWithoutPackagesHasNullStartingPrice() throws Exception {
        saveVendor("Empty Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        clear();

        mockMvc.perform(get("/api/v1/vendors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0]", hasKey("startingPrice")))
                .andExpect(jsonPath("$.content[0].startingPrice").value(nullValue()));
    }

    @Test
    void filtersPagingAndSortWork() throws Exception {
        Vendor colomboPhoto = saveVendor("B Colombo Photo", "PHOTOGRAPHER", District.COLOMBO, VendorStatus.APPROVED);
        savePackage(colomboPhoto, "80000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        Vendor kandyPhoto = saveVendor("A Kandy Photo", "PHOTOGRAPHER", District.KANDY, VendorStatus.APPROVED);
        savePackage(kandyPhoto, "300000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        Vendor colomboHall = saveVendor("C Colombo Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        clear();

        mockMvc.perform(get("/api/v1/vendors").param("category", "PHOTOGRAPHER").param("district", "COLOMBO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(colomboPhoto.getId()));

        mockMvc.perform(get("/api/v1/vendors").param("minPrice", "50000").param("maxPrice", "200000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(colomboPhoto.getId()));

        // Sorted by name: A Kandy, B Colombo, C Colombo -> page 1 of size 2 holds only C
        mockMvc.perform(get("/api/v1/vendors").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(colomboHall.getId()))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(true));

        mockMvc.perform(get("/api/v1/vendors").param("category", "NOT_A_CATEGORY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void unknownParamsAreIgnoredAndABadTokenIsHarmless() throws Exception {
        saveVendor("Any Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        clear();

        mockMvc.perform(get("/api/v1/vendors").param("date", "2027-01-15")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    // Proves the real security rules are active here, so the "no token" tests above mean something
    @Test
    void securityIsActiveForNonPublicPaths() throws Exception {
        mockMvc.perform(get("/api/v1/vendor/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    // ---- bad list params ----

    @Test
    void badDistrictIs400() throws Exception {
        mockMvc.perform(get("/api/v1/vendors").param("district", "PARIS"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'district'"));
    }

    @Test
    void nonNumberPriceIs400() throws Exception {
        mockMvc.perform(get("/api/v1/vendors").param("minPrice", "cheap"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'minPrice'"));
    }

    @Test
    void negativePriceIs400() throws Exception {
        mockMvc.perform(get("/api/v1/vendors").param("maxPrice", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("maxPrice"));
    }

    @Test
    void sizeOver50ZeroSizeAndNegativePageAre400() throws Exception {
        mockMvc.perform(get("/api/v1/vendors").param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));
        mockMvc.perform(get("/api/v1/vendors").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));
        mockMvc.perform(get("/api/v1/vendors").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("page"));
        mockMvc.perform(get("/api/v1/vendors").param("size", "50"))
                .andExpect(status().isOk());
    }

    @Test
    void minPriceAboveMaxPriceIs400WithAClearMessage() throws Exception {
        mockMvc.perform(get("/api/v1/vendors").param("minPrice", "5").param("maxPrice", "1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("minPrice must not be greater than maxPrice"));
    }

    // ---- vendor detail ----

    @Test
    void detailIsPublicAndShowsOnlyPublicPublishedPackages() throws Exception {
        Vendor vendor = saveVendor("Demo Lotus Hall", "RECEPTION_HALL", District.KANDY, VendorStatus.APPROVED);
        vendor.setDescription("A calm hall by the lake.");
        vendor.setAddress("1 Demo Lake Road, Kandy");
        vendor.setLatitude(new BigDecimal("7.290600"));
        vendor.setLongitude(new BigDecimal("80.633700"));
        vendor.setPhone("0812345678");
        vendorRepository.saveAndFlush(vendor);
        VendorPackage gold = savePackage(vendor, "400000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 2);
        VendorPackage silver = savePackage(vendor, "250000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 1);
        savePackage(vendor, "10000", PackageVisibility.PRIVATE, PackageStatus.PUBLISHED, 0);
        savePackage(vendor, "20000", PackageVisibility.PUBLIC, PackageStatus.DRAFT, 0);
        savePackage(vendor, "30000", PackageVisibility.PUBLIC, PackageStatus.UNPUBLISHED, 0);
        VendorPackage deleted = savePackage(vendor, "40000", PackageVisibility.PUBLIC, PackageStatus.PUBLISHED, 0);
        deleted.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(deleted);
        saveValue(silver, "max_guests", "300");
        saveValue(silver, "menu_included", "true");
        clear();

        mockMvc.perform(get("/api/v1/vendors/{id}", vendor.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.getId()))
                .andExpect(jsonPath("$.businessName").value("Demo Lotus Hall"))
                .andExpect(jsonPath("$.category.code").value("RECEPTION_HALL"))
                .andExpect(jsonPath("$.district").value("KANDY"))
                .andExpect(jsonPath("$.description").value("A calm hall by the lake."))
                .andExpect(jsonPath("$.address").value("1 Demo Lake Road, Kandy"))
                .andExpect(jsonPath("$.latitude").value(7.2906))
                .andExpect(jsonPath("$.longitude").value(80.6337))
                .andExpect(jsonPath("$.phone").value("0812345678"))
                .andExpect(jsonPath("$", hasKey("email")))
                .andExpect(jsonPath("$", hasKey("websiteUrl")))
                .andExpect(jsonPath("$", hasKey("facebookUrl")))
                .andExpect(jsonPath("$", hasKey("instagramUrl")))
                .andExpect(jsonPath("$.startingPrice").value(250000.0))
                .andExpect(jsonPath("$.averageRating").value(nullValue()))
                .andExpect(jsonPath("$.reviewCount").value(0))
                .andExpect(jsonPath("$.packages.length()").value(2))
                .andExpect(jsonPath("$.packages[0].id").value(silver.getId()))
                .andExpect(jsonPath("$.packages[0].name").value("Package 250000"))
                .andExpect(jsonPath("$.packages[0].price").value(250000.0))
                .andExpect(jsonPath("$.packages[0].advancePercent").value(15))
                .andExpect(jsonPath("$.packages[0].attributes.length()").value(2))
                .andExpect(jsonPath("$.packages[0].attributes[0].key").value("max_guests"))
                .andExpect(jsonPath("$.packages[0].attributes[0].label").value("Maximum guests"))
                .andExpect(jsonPath("$.packages[0].attributes[0].dataType").value("INTEGER"))
                .andExpect(jsonPath("$.packages[0].attributes[0].unit").value("guests"))
                .andExpect(jsonPath("$.packages[0].attributes[0].value").value("300"))
                .andExpect(jsonPath("$.packages[0].attributes[1].key").value("menu_included"))
                .andExpect(jsonPath("$.packages[1].id").value(gold.getId()))
                .andExpect(jsonPath("$.packages[1].attributes.length()").value(0));
    }

    @Test
    void pendingSuspendedAndUnknownVendorsAre404() throws Exception {
        Vendor pending = saveVendor("Pending Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.PENDING);
        Vendor suspended = saveVendor("Suspended Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.SUSPENDED);
        clear();

        for (Long id : new Long[] { pending.getId(), suspended.getId(), 999_999L }) {
            mockMvc.perform(get("/api/v1/vendors/{id}", id))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.status").value(404))
                    .andExpect(jsonPath("$.message").value("Vendor not found"))
                    .andExpect(jsonPath("$.path").value("/api/v1/vendors/" + id));
        }
    }

    // ---- verified badge (SMW-98) ----

    @Test
    void verifiedDocumentIsInTheListAndDetailJson() throws Exception {
        Vendor pdf = verified(saveVendor("A Pdf Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED));
        Vendor linkOnly = saveVendor("B Link Hall", "RECEPTION_HALL", District.COLOMBO, VendorStatus.APPROVED);
        clear();

        mockMvc.perform(get("/api/v1/vendors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(pdf.getId()))
                .andExpect(jsonPath("$.content[0].verifiedDocument").value(true))
                .andExpect(jsonPath("$.content[1].id").value(linkOnly.getId()))
                .andExpect(jsonPath("$.content[1].verifiedDocument").value(false));

        mockMvc.perform(get("/api/v1/vendors/{id}", pdf.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verifiedDocument").value(true));
        mockMvc.perform(get("/api/v1/vendors/{id}", linkOnly.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verifiedDocument").value(false));
    }

    @Test
    void pendingVendorWithAPdfIsNotListedAndIs404() throws Exception {
        Vendor pending = verified(saveVendor("Pending Pdf", "RECEPTION_HALL", District.COLOMBO,
                VendorStatus.PENDING));
        clear();

        mockMvc.perform(get("/api/v1/vendors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/vendors/{id}", pending.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void nonNumberVendorIdIs400() throws Exception {
        mockMvc.perform(get("/api/v1/vendors/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'id'"));
    }

    // ---- helpers ----

    // Write everything and empty the session, so the request really reads from MySQL.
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

    private Vendor saveVendor(String name, String categoryCode, District district, VendorStatus status) {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(categoryRepository.findByCode(categoryCode).orElseThrow());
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

    // Values for the seeded RECEPTION_HALL fields
    private void saveValue(VendorPackage pkg, String key, String value) {
        Long hallId = categoryRepository.findByCode("RECEPTION_HALL").orElseThrow().getId();
        CategoryAttribute attribute = attributeRepository.findByCategoryIdOrderByDisplayOrderAsc(hallId).stream()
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
