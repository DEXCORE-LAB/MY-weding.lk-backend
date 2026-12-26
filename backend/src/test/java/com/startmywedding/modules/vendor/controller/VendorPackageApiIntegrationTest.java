package com.startmywedding.modules.vendor.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.booking.service.BookingCouplesAdapter;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.PackageAttributeValidator;
import com.startmywedding.modules.vendor.service.VendorPackageService;
import com.startmywedding.modules.vendor.service.adapter.FreePlanPackageLimit;

import jakarta.persistence.EntityManager;

// Real HTTP -> real security rules -> controller -> service -> real UserService and Spring's Validator -> MySQL.
// Each test runs in a transaction that is rolled back; MockMvc uses the same thread, so it sees the test data.
@WebMvcTest(VendorPackageController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorPackageService.class, PackageAttributeValidator.class, FreePlanPackageLimit.class, UserService.class,
        BookingCouplesAdapter.class })
@TestPropertySource(properties = "jwt.secret=" + VendorApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class VendorPackageApiIntegrationTest {

    private static final String URL = "/api/v1/vendor/packages";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private VendorCategoryRepository categoryRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorPackageRepository packageRepository;

    // ---- who may call ----

    @Test
    void everyEndpointNeedsAToken() throws Exception {
        for (MockHttpServletRequestBuilder call : allCalls(1L)) {
            mockMvc.perform(call)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401));
        }
    }

    @Test
    void couplesAndAdminsAreForbiddenEverywhere() throws Exception {
        for (Role role : List.of(Role.COUPLE, Role.ADMIN)) {
            String token = token(insertUser(role.name()), role);
            for (MockHttpServletRequestBuilder call : allCalls(1L)) {
                mockMvc.perform(call.header(HttpHeaders.AUTHORIZATION, token))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").doesNotExist());
            }
        }
    }

    @Test
    void notApprovedVendorGetsVendorNotApprovedEverywhere() throws Exception {
        Vendor pending = saveVendor(VendorStatus.PENDING);
        VendorPackage pkg = savePackage(pending, PackageVisibility.PUBLIC, null, PackageStatus.DRAFT);
        String token = token(pending.getUserId(), Role.VENDOR);

        for (MockHttpServletRequestBuilder call : allCalls(pkg.getId())) {
            mockMvc.perform(call.header(HttpHeaders.AUTHORIZATION, token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"))
                    .andExpect(jsonPath("$.message").value("Your vendor account isn't approved"));
        }
    }

    @Test
    void vendorWithoutAVendorRowIsNotApproved() throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token(insertUser("VENDOR"), Role.VENDOR)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
    }

    @Test
    void anotherVendorsPackageIsNotFoundOnEveryEndpoint() throws Exception {
        Vendor mine = saveVendor(VendorStatus.APPROVED);
        Vendor other = saveVendor(VendorStatus.APPROVED);
        VendorPackage theirs = savePackage(other, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        String token = token(mine.getUserId(), Role.VENDOR);

        // every endpoint that takes an id
        for (MockHttpServletRequestBuilder call : allCalls(theirs.getId()).subList(2, 7)) {
            mockMvc.perform(call.header(HttpHeaders.AUTHORIZATION, token))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Package not found"));
        }
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    // ---- the whole life of a package ----

    @Test
    void createListEditPublishUnpublishAndDelete() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        String token = token(vendor.getUserId(), Role.VENDOR);

        String body = mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(publicJson("Gold", "{\"coverage_hours\": \"8\", \"album_included\": \"TRUE\"}")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Gold"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.visibility").value("PUBLIC"))
                .andExpect(jsonPath("$.coupleUserId").value(nullValue()))
                .andExpect(jsonPath("$.price").value(85000))
                .andExpect(jsonPath("$.advancePercent").value(15))
                .andExpect(jsonPath("$.locked").value(false))
                .andExpect(jsonPath("$.displayOrder").value(0))
                .andExpect(jsonPath("$.editsLeftThisMonth").value(nullValue()))
                .andExpect(jsonPath("$.attributes", hasSize(2)))
                .andExpect(jsonPath("$.attributes[0].key").value("coverage_hours"))
                .andExpect(jsonPath("$.attributes[0].label").value("Coverage"))
                .andExpect(jsonPath("$.attributes[0].dataType").value("INTEGER"))
                .andExpect(jsonPath("$.attributes[0].unit").value("hours"))
                .andExpect(jsonPath("$.attributes[1].value").value("true"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String id = body.replaceAll("^\\{\"id\":(\\d+),.*$", "$1");

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(Long.parseLong(id)));

        mockMvc.perform(post(URL + "/" + id + "/publish").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.editsLeftThisMonth").value(2));

        mockMvc.perform(put(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Platinum", "price": 120000.50, "advancePercent": 20,
                                 "attributes": {"coverage_hours": "10"}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Platinum"))
                .andExpect(jsonPath("$.price").value(120000.5))
                .andExpect(jsonPath("$.attributes", hasSize(1)))
                .andExpect(jsonPath("$.editsLeftThisMonth").value(1));

        mockMvc.perform(post(URL + "/" + id + "/unpublish").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNPUBLISHED"));

        mockMvc.perform(get(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Platinum"));

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
    }

    // ---- private packages through real HTTP (UserService inside ValidPackageValidator) ----

    @Test
    void createPrivatePackageForARealCouple() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        entityManager.createNativeQuery("update users set bride_name = 'Nadee', groom_name = 'Kasun' where id = ?1")
                .setParameter(1, couple).executeUpdate();
        insertBookingRequest(vendor, couple);

        mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(privateJson(couple)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibility").value("PRIVATE"))
                .andExpect(jsonPath("$.coupleUserId").value(couple))
                .andExpect(jsonPath("$.coupleNames.brideName").value("Nadee"))
                .andExpect(jsonPath("$.coupleNames.groomName").value("Kasun"));
    }

    @Test
    void privatePackageForACoupleWhoNeverSentARequestIsAFieldError() throws Exception {
        // SMW-134: the existing 400 with fieldErrors, no code; nothing saved
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");

        mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(privateJson(couple)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("coupleUserId"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("Unknown couple"));
        assertNoPackages(vendor);
    }

    @Test
    void createPrivatePackageForAnUnknownCoupleIsAFieldError() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(privateJson(999_999L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("coupleUserId"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("Unknown couple"));
    }

    // ---- errors through real HTTP ----

    @Test
    void invalidBodyGivesPlainFieldErrors() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "", "price": 0, "advancePercent": 25, "visibility": "PUBLIC",
                                 "attributes": {"coverage_hours": "eight", "max_guests": "300"}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(org.hamcrest.Matchers.containsInAnyOrder(
                        "name", "price", "advancePercent", "attributes.coverage_hours", "attributes.max_guests")));
        assertNoPackages(vendor);
    }

    @Test
    void unknownVisibilityIsAMalformedBody() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Gold\", \"price\": 1000, \"advancePercent\": 15, \"visibility\": \"SECRET\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
    }

    @Test
    void fourthPublicPackageHitsTheLimit() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        for (int i = 0; i < 3; i++) {
            savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.DRAFT);
        }

        mockMvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(publicJson("Fourth", "{\"coverage_hours\": \"8\"}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PACKAGE_LIMIT_REACHED"))
                .andExpect(jsonPath("$.message").value("You have reached your limit of 3 public packages"));
    }

    @Test
    void thirdEditInAMonthIsRefused() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        String token = token(vendor.getUserId(), Role.VENDOR);

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(put(URL + "/" + pkg.getId()).header(HttpHeaders.AUTHORIZATION, token)
                            .contentType(MediaType.APPLICATION_JSON).content(updateJson()))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(put(URL + "/" + pkg.getId()).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PACKAGE_EDIT_LIMIT_REACHED"));
    }

    @Test
    void lockedPackageCantBeEditedOrDeleted() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        pkg.setLocked(true);
        packageRepository.saveAndFlush(pkg);
        String token = token(vendor.getUserId(), Role.VENDOR);

        mockMvc.perform(put(URL + "/" + pkg.getId()).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PACKAGE_LOCKED"));
        mockMvc.perform(delete(URL + "/" + pkg.getId()).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PACKAGE_LOCKED"));
        mockMvc.perform(post(URL + "/" + pkg.getId() + "/unpublish").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNPUBLISHED"));
    }

    // ---- helpers ----

    // list, create, get, update, delete, publish, unpublish
    private static List<MockHttpServletRequestBuilder> allCalls(Long id) {
        return List.of(
                get(URL),
                post(URL).contentType(MediaType.APPLICATION_JSON).content(publicJson("Gold", "{\"coverage_hours\": \"8\"}")),
                get(URL + "/" + id),
                put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(updateJson()),
                delete(URL + "/" + id),
                post(URL + "/" + id + "/publish"),
                post(URL + "/" + id + "/unpublish"));
    }

    private static String publicJson(String name, String attributes) {
        return """
                {"name": "%s", "description": "Full day", "price": 85000, "advancePercent": 15,
                 "visibility": "PUBLIC", "attributes": %s}
                """.formatted(name, attributes);
    }

    private static String privateJson(Long couple) {
        return """
                {"name": "Just for you", "price": 40000, "advancePercent": 10, "visibility": "PRIVATE",
                 "coupleUserId": %d, "attributes": {"coverage_hours": "4"}}
                """.formatted(couple);
    }

    private static String updateJson() {
        return """
                {"name": "Edited", "price": 90000, "advancePercent": 15, "attributes": {"coverage_hours": "6"}}
                """;
    }

    private String token(Long userId, Role role) {
        return "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role);
    }

    private void assertNoPackages(Vendor vendor) {
        org.assertj.core.api.Assertions.assertThat(packageRepository.findAllOwned(vendor.getId())).isEmpty();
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

    // Plain SQL booking row (the booking module's table), on a new public package of this vendor
    private void insertBookingRequest(Vendor vendor, Long couple) {
        VendorPackage pkg = savePackage(vendor, PackageVisibility.PUBLIC, null, PackageStatus.PUBLISHED);
        entityManager.createNativeQuery("""
                insert into booking (couple_user_id, package_id, vendor_id, status, package_name, price,
                    booking_fee_percent, booking_fee, vendor_business_name, category_code, wedding_date,
                    created_at, updated_at)
                values (?1, ?2, ?3, 'PENDING', 'Package', 50000, 15, 7500, 'Test Vendor', 'PHOTOGRAPHER',
                    '2027-03-20', now(6), now(6))
                """)
                .setParameter(1, couple)
                .setParameter(2, pkg.getId())
                .setParameter(3, vendor.getId())
                .executeUpdate();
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

    private VendorPackage savePackage(Vendor vendor, PackageVisibility visibility, Long couple, PackageStatus status) {
        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setName("Package");
        pkg.setPrice(new BigDecimal("50000"));
        pkg.setAdvancePercent(15);
        pkg.setVisibility(visibility);
        pkg.setCustomForCoupleId(couple);
        pkg.setStatus(status);
        return packageRepository.saveAndFlush(pkg);
    }
}
