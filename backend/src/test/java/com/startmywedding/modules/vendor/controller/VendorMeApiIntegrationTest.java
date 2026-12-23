package com.startmywedding.modules.vendor.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.VendorQueryService;

import jakarta.persistence.EntityManager;

// Real HTTP -> real security rules -> controller -> VendorQueryService -> MySQL, rolled back after each test.
@WebMvcTest(VendorMeController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorQueryService.class })
@TestPropertySource(properties = "jwt.secret=" + VendorApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class VendorMeApiIntegrationTest {

    private static final String URL = "/api/v1/vendor/me";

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

    @Test
    void approvedVendorWithNoPackagesGetsTheFullProfile() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        VendorCategory photographer = photographer();

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.getId()))
                .andExpect(jsonPath("$.businessName").value("Test Vendor"))
                .andExpect(jsonPath("$.district").value("COLOMBO"))
                .andExpect(jsonPath("$.category.id").value(photographer.getId()))
                .andExpect(jsonPath("$.category.code").value("PHOTOGRAPHER"))
                .andExpect(jsonPath("$.category.name").value(photographer.getName()))
                .andExpect(jsonPath("$.length()").value(12))
                .andExpect(jsonPath("$.category.length()").value(3));
    }

    @Test
    void profileFieldsAreReturnedAndEmptyOnesAreNull() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        vendor.setDescription("We shoot weddings");
        vendor.setPhone("+94771234567");
        vendor.setEmail("studio@example.com");
        vendor.setWebsiteUrl("https://studio.example.com");
        vendor.setVerifiedDocument(true);
        vendorRepository.saveAndFlush(vendor);

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("We shoot weddings"))
                .andExpect(jsonPath("$.phone").value("+94771234567"))
                .andExpect(jsonPath("$.email").value("studio@example.com"))
                .andExpect(jsonPath("$.websiteUrl").value("https://studio.example.com"))
                .andExpect(jsonPath("$.verifiedDocument").value(true))
                // Empty fields come back as null, not left out
                .andExpect(jsonPath("$.address").isEmpty())
                .andExpect(jsonPath("$.facebookUrl").isEmpty())
                .andExpect(jsonPath("$.instagramUrl").isEmpty());
    }

    @Test
    void noTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "COUPLE", "ADMIN" })
    void couplesAndAdminsAreForbiddenWithoutACode(Role role) throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token(insertUser(role.name()), role)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = { "PENDING", "REJECTED", "SUSPENDED" })
    void notApprovedVendorGetsVendorNotApproved(VendorStatus status) throws Exception {
        Vendor vendor = saveVendor(status);

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"))
                .andExpect(jsonPath("$.message").value("Your vendor account isn't approved"));
    }

    @Test
    void vendorWithoutAVendorRowGetsVendorNotApproved() throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token(insertUser("VENDOR"), Role.VENDOR)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
    }

    // ---- helpers ----

    private String token(Long userId, Role role) {
        return "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role);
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

    private VendorCategory photographer() {
        return categoryRepository.findByCode("PHOTOGRAPHER").orElseThrow();
    }

    private Vendor saveVendor(VendorStatus status) {
        Vendor vendor = new Vendor();
        vendor.setUserId(insertUser("VENDOR"));
        vendor.setCategory(photographer());
        vendor.setBusinessName("Test Vendor");
        vendor.setDistrict(District.COLOMBO);
        vendor.setStatus(status);
        return vendorRepository.saveAndFlush(vendor);
    }
}
