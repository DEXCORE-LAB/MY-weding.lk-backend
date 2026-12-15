package com.startmywedding.modules.vendor.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtProperties;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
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
import com.startmywedding.modules.vendor.service.PackageQueryService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

import jakarta.persistence.EntityManager;

// Compare and the couple's private list: real HTTP, real security rules, real MySQL. Rolled back after each test.
// VendorController is loaded too, to prove /vendors/packages and /vendors/{id} don't clash.
@WebMvcTest({ PackageCompareController.class, CouplePackageController.class, VendorController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        PackageQueryService.class, VendorQueryService.class })
@TestPropertySource(properties = "jwt.secret=" + VendorApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class PackageCompareApiIntegrationTest {

    private static final String COMPARE = "/api/v1/vendors/packages";
    private static final String COUPLE_LIST = "/api/v1/couple/packages";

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
    private CategoryAttributeRepository attributeRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorPackageRepository packageRepository;

    @Autowired
    private PackageAttributeValueRepository valueRepository;

    // ---- compare: 200 ----

    @Test
    void anonymousComparesPublicPackagesInTheOrderAsked() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long first = publicPackage(vendor);
        Long second = publicPackage(saveVendor(VendorStatus.APPROVED));
        addCoverageHours(first, "8");
        entityManager.clear();

        compare(null, second, first)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains(second.intValue(), first.intValue())))
                .andExpect(jsonPath("$[0].attributes", hasSize(0)))
                .andExpect(jsonPath("$[1].vendorId").value(vendor.getId()))
                .andExpect(jsonPath("$[1].vendorBusinessName").value("Test Vendor"))
                .andExpect(jsonPath("$[1].categoryCode").value("PHOTOGRAPHER"))
                .andExpect(jsonPath("$[1].name").value("Package"))
                .andExpect(jsonPath("$[1].price").value(50000))
                .andExpect(jsonPath("$[1].advancePercent").value(15))
                .andExpect(jsonPath("$[1].privatePackage").value(false))
                .andExpect(jsonPath("$[1].attributes", hasSize(1)))
                .andExpect(jsonPath("$[1].attributes[0].key").value("coverage_hours"))
                .andExpect(jsonPath("$[1].attributes[0].value").value("8"));
    }

    @Test
    void fourIdsAreAllowedAndARepeatedIdComesOnce() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long a = publicPackage(vendor);
        Long b = publicPackage(vendor);
        Long c = publicPackage(vendor);
        Long d = publicPackage(vendor);

        compare(null, a, b, c, d).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(4)));
        compare(null, a, b, a).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void coupleComparesTheirOwnPrivatePackageWithAPublicOne() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        Long mine = savePackage(vendor, couple, PackageStatus.PUBLISHED);

        compare(token(couple, Role.COUPLE), mine, publicPackage(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(mine))
                .andExpect(jsonPath("$[0].privatePackage").value(true))
                .andExpect(jsonPath("$[1].privatePackage").value(false));
    }

    // ---- compare: one hidden id fails the whole request ----

    @Test
    void anotherCouplesPrivatePackageIsNotFound() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long theirs = savePackage(vendor, insertUser("COUPLE"), PackageStatus.PUBLISHED);

        expectNotFound(compare(token(insertUser("COUPLE"), Role.COUPLE), publicPackage(vendor), theirs));
    }

    @Test
    void privatePackageIsNotFoundForAnonymousVendorAndAdmin() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        Long secret = savePackage(vendor, couple, PackageStatus.PUBLISHED);
        Long open = publicPackage(vendor);

        expectNotFound(compare(null, open, secret));
        // even the vendor who made it, and a non-couple token with the couple's id
        expectNotFound(compare(token(vendor.getUserId(), Role.VENDOR), open, secret));
        expectNotFound(compare(token(couple, Role.ADMIN), open, secret));
    }

    @Test
    void unknownAndDeletedPackagesAreNotFound() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long open = publicPackage(vendor);
        Long deleted = publicPackage(vendor);
        VendorPackage pkg = packageRepository.findById(deleted).orElseThrow();
        pkg.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(pkg);

        expectNotFound(compare(null, open, 999_999L));
        expectNotFound(compare(null, open, deleted));
    }

    @ParameterizedTest
    @EnumSource(value = PackageStatus.class, names = { "DRAFT", "UNPUBLISHED" })
    void notPublishedPackagesAreNotFoundEvenForTheirCouple(PackageStatus status) throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        Long open = publicPackage(vendor);

        expectNotFound(compare(null, open, savePackage(vendor, null, status)));
        expectNotFound(compare(token(couple, Role.COUPLE), open, savePackage(vendor, couple, status)));
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = "APPROVED", mode = EnumSource.Mode.EXCLUDE)
    void packagesOfNotApprovedVendorsAreNotFound(VendorStatus status) throws Exception {
        Vendor hidden = saveVendor(status);
        Long couple = insertUser("COUPLE");
        Long open = publicPackage(saveVendor(VendorStatus.APPROVED));

        expectNotFound(compare(null, open, publicPackage(hidden)));
        expectNotFound(compare(token(couple, Role.COUPLE), open, savePackage(hidden, couple, PackageStatus.PUBLISHED)));
    }

    // ---- compare: a bad token counts as no token ----

    @Test
    void invalidOrExpiredTokenIsTreatedAsAnonymous() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        Long mine = savePackage(vendor, couple, PackageStatus.PUBLISHED);
        Long open = publicPackage(vendor);

        for (String token : List.of("Bearer not-a-token", expiredToken(couple))) {
            compare(token, open).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
            expectNotFound(compare(token, open, mine));
        }
    }

    // ---- compare: 400 ----

    @Test
    void moreThanFourIdsIsABadRequest() throws Exception {
        compare(null, 1L, 2L, 3L, 4L, 5L)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("ids"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("size must be between 1 and 4"));
    }

    @Test
    void missingIdsIsABadRequest() throws Exception {
        mockMvc.perform(get(COMPARE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required parameter 'ids'"));
    }

    // empty, a gap between commas, not a number
    @ParameterizedTest
    @ValueSource(strings = { "", ",", "1,,2", "1,abc" })
    void unusableIdsAreABadRequest(String ids) throws Exception {
        mockMvc.perform(get(COMPARE).param("ids", ids)).andExpect(status().isBadRequest());
    }

    @Test
    void vendorPageStillWorksNextToCompare() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        mockMvc.perform(get("/api/v1/vendors/" + vendor.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.getId()));
    }

    // ---- the couple's private list ----

    @Test
    void coupleListHasOnlyTheirPublishedPrivatePackagesFromApprovedVendors() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        Long couple = insertUser("COUPLE");
        Long first = savePackage(vendor, couple, PackageStatus.PUBLISHED);
        Long second = savePackage(saveVendor(VendorStatus.APPROVED), couple, PackageStatus.PUBLISHED);
        addCoverageHours(first, "4");
        // none of these may show up
        publicPackage(vendor);
        savePackage(vendor, couple, PackageStatus.DRAFT);
        savePackage(vendor, couple, PackageStatus.UNPUBLISHED);
        savePackage(vendor, insertUser("COUPLE"), PackageStatus.PUBLISHED);
        for (VendorStatus status : VendorStatus.values()) {
            if (status != VendorStatus.APPROVED) {
                savePackage(saveVendor(status), couple, PackageStatus.PUBLISHED);
            }
        }
        VendorPackage deleted = packageRepository
                .findById(savePackage(vendor, couple, PackageStatus.PUBLISHED)).orElseThrow();
        deleted.setDeletedAt(Instant.now());
        packageRepository.saveAndFlush(deleted);
        entityManager.clear();

        mockMvc.perform(get(COUPLE_LIST).header(HttpHeaders.AUTHORIZATION, token(couple, Role.COUPLE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains(first.intValue(), second.intValue())))
                .andExpect(jsonPath("$[0].privatePackage").value(true))
                .andExpect(jsonPath("$[0].vendorBusinessName").value("Test Vendor"))
                .andExpect(jsonPath("$[0].attributes[0].value").value("4"));
    }

    @Test
    void coupleWithoutPrivatePackagesGetsAnEmptyList() throws Exception {
        mockMvc.perform(get(COUPLE_LIST).header(HttpHeaders.AUTHORIZATION, token(insertUser("COUPLE"), Role.COUPLE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void coupleListNeedsAValidToken() throws Exception {
        mockMvc.perform(get(COUPLE_LIST)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(COUPLE_LIST).header(HttpHeaders.AUTHORIZATION, expiredToken(insertUser("COUPLE"))))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "VENDOR", "ADMIN" })
    void coupleListIsForbiddenForOtherRoles(Role role) throws Exception {
        mockMvc.perform(get(COUPLE_LIST).header(HttpHeaders.AUTHORIZATION, token(insertUser(role.name()), role)))
                .andExpect(status().isForbidden());
    }

    // ---- helpers ----

    // token may be null
    private ResultActions compare(String token, Long... ids) throws Exception {
        MockHttpServletRequestBuilder call = get(COMPARE)
                .param("ids", Arrays.stream(ids).map(String::valueOf).collect(Collectors.joining(",")));
        return mockMvc.perform(token == null ? call : call.header(HttpHeaders.AUTHORIZATION, token));
    }

    private static void expectNotFound(ResultActions result) throws Exception {
        result.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Package not found"));
    }

    private String token(Long userId, Role role) {
        return "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role);
    }

    // Signed with the right key, but already expired
    private static String expiredToken(Long coupleId) {
        JwtService expired = new JwtService(
                new JwtProperties(VendorApiIntegrationTest.TEST_SECRET, Duration.ofMinutes(-1)));
        return "Bearer " + expired.generateAccessToken(coupleId, "expired@example.com", Role.COUPLE);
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

    private Long publicPackage(Vendor vendor) {
        return savePackage(vendor, null, PackageStatus.PUBLISHED);
    }

    // With a couple it's PRIVATE, without one PUBLIC
    private Long savePackage(Vendor vendor, Long couple, PackageStatus status) {
        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setName("Package");
        pkg.setPrice(new BigDecimal("50000"));
        pkg.setAdvancePercent(15);
        pkg.setVisibility(couple == null ? PackageVisibility.PUBLIC : PackageVisibility.PRIVATE);
        pkg.setCustomForCoupleId(couple);
        pkg.setStatus(status);
        return packageRepository.saveAndFlush(pkg).getId();
    }

    private void addCoverageHours(Long packageId, String hours) {
        VendorPackage pkg = packageRepository.findById(packageId).orElseThrow();
        PackageAttributeValue value = new PackageAttributeValue();
        value.setVendorPackage(pkg);
        value.setAttribute(attributeRepository
                .findByCategoryIdOrderByDisplayOrderAsc(pkg.getVendor().getCategory().getId()).stream()
                .filter(a -> a.getAttrKey().equals("coverage_hours"))
                .findFirst().orElseThrow());
        value.setAttrValue(hours);
        valueRepository.saveAndFlush(value);
    }
}
