package com.startmywedding.modules.vendor.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.http.MediaType;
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
import com.startmywedding.modules.vendor.service.VendorProfileService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

import jakarta.persistence.EntityManager;

// Real HTTP -> real security rules -> controller -> real services -> MySQL, rolled back after each test.
@WebMvcTest(VendorMeController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorQueryService.class, VendorProfileService.class })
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

    // ---- PUT: edit my business profile (SMW-121) ----

    @Test
    void updateSavesAllFieldsAndReturnsTheProfile() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.getId()))
                .andExpect(jsonPath("$.businessName").value("Test Vendor"))
                .andExpect(jsonPath("$.description").value("Candid wedding photos"))
                .andExpect(jsonPath("$.phone").value("+94771234567"))
                .andExpect(jsonPath("$.district").value("KANDY"))
                .andExpect(jsonPath("$.address").value("12 Lake Road, Kandy"))
                .andExpect(jsonPath("$.websiteUrl").value("https://studio.example.com"))
                .andExpect(jsonPath("$.facebookUrl").value("https://facebook.com/studio"))
                .andExpect(jsonPath("$.instagramUrl").value("https://instagram.com/studio"))
                .andExpect(jsonPath("$.length()").value(12));

        Vendor saved = reload(vendor);
        assertThat(saved.getDescription()).isEqualTo("Candid wedding photos");
        assertThat(saved.getPhone()).isEqualTo("+94771234567");
        assertThat(saved.getDistrict()).isEqualTo(District.KANDY);
        assertThat(saved.getAddress()).isEqualTo("12 Lake Road, Kandy");
        assertThat(saved.getWebsiteUrl()).isEqualTo("https://studio.example.com");
        assertThat(saved.getFacebookUrl()).isEqualTo("https://facebook.com/studio");
        assertThat(saved.getInstagramUrl()).isEqualTo("https://instagram.com/studio");
    }

    @Test
    void blankOrMissingOptionalFieldsAreCleared() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        vendor.setDescription("Old text");
        vendor.setAddress("Old address");
        vendor.setWebsiteUrl("https://old.example.com");
        vendor.setInstagramUrl("https://instagram.com/old");
        vendorRepository.saveAndFlush(vendor);

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"description":"   ","phone":"+94771234567","district":"COLOMBO","address":"",
                         "websiteUrl":"","facebookUrl":null}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+94771234567"))
                .andExpect(jsonPath("$.description").isEmpty())
                .andExpect(jsonPath("$.address").isEmpty())
                .andExpect(jsonPath("$.websiteUrl").isEmpty())
                .andExpect(jsonPath("$.instagramUrl").isEmpty());

        Vendor saved = reload(vendor);
        assertThat(saved.getDescription()).isNull();
        assertThat(saved.getAddress()).isNull();
        assertThat(saved.getWebsiteUrl()).isNull();
        assertThat(saved.getInstagramUrl()).isNull();
    }

    @Test
    void lockedFieldsInTheBodyChangeNothing() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        vendor.setEmail("login@example.com");
        vendorRepository.saveAndFlush(vendor);
        Long categoryId = photographer().getId();
        Long otherCategoryId = categoryRepository.findByCode("CATERER").orElseThrow().getId();

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"description":"Candid wedding photos","phone":"+94771234567","district":"KANDY",
                         "id":999999,"userId":999999,"businessName":"New Name","category":"CATERER",
                         "categoryId":%d,"email":"other@example.com","verifiedDocument":true,"status":"SUSPENDED"}
                        """.formatted(otherCategoryId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(vendor.getId()))
                .andExpect(jsonPath("$.businessName").value("Test Vendor"))
                .andExpect(jsonPath("$.category.code").value("PHOTOGRAPHER"))
                .andExpect(jsonPath("$.email").value("login@example.com"))
                .andExpect(jsonPath("$.verifiedDocument").value(false));

        Vendor saved = reload(vendor);
        assertThat(saved.getUserId()).isEqualTo(vendor.getUserId());
        assertThat(saved.getBusinessName()).isEqualTo("Test Vendor");
        assertThat(saved.getCategory().getId()).isEqualTo(categoryId);
        assertThat(saved.getEmail()).isEqualTo("login@example.com");
        assertThat(saved.isVerifiedDocument()).isFalse();
        assertThat(saved.getStatus()).isEqualTo(VendorStatus.APPROVED);
    }

    @Test
    void aVendorChangesOnlyTheirOwnProfile() throws Exception {
        Vendor mine = saveVendor(VendorStatus.APPROVED);
        Vendor other = saveVendor(VendorStatus.APPROVED);
        other.setDescription("Other text");
        other.setPhone("+94711111111");
        vendorRepository.saveAndFlush(other);

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(mine.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(mine.getId()));

        Vendor otherSaved = reload(other);
        assertThat(otherSaved.getDescription()).isEqualTo("Other text");
        assertThat(otherSaved.getPhone()).isEqualTo("+94711111111");
        assertThat(otherSaved.getDistrict()).isEqualTo(District.COLOMBO);
    }

    @ParameterizedTest
    @ValueSource(strings = { "+94771234567", "0771234567", "94771234567" })
    void phonesTheApplicationAcceptsAreAccepted(String phone) throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"%s\",\"district\":\"COLOMBO\"}".formatted(phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value(phone));
    }

    @Test
    void badFieldsGiveFieldErrorsAndSaveNothing() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);
        String tooLong = "a".repeat(2001);
        String longAddress = "a".repeat(256);

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"description":"%s","phone":"077-123","district":"KANDY","address":"%s",
                         "websiteUrl":"http://studio.example.com","facebookUrl":"facebook.com/studio",
                         "instagramUrl":"https://instagram.com/a b"}
                        """.formatted(tooLong, longAddress)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[*].field").value(containsInAnyOrder(
                        "description", "phone", "address", "websiteUrl", "facebookUrl", "instagramUrl")));

        Vendor saved = reload(vendor);
        assertThat(saved.getDistrict()).isEqualTo(District.COLOMBO);
        assertThat(saved.getDescription()).isNull();
    }

    @Test
    void missingPhoneAndDistrictAreFieldErrors() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"Hi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(containsInAnyOrder("phone", "district")));
    }

    @Test
    void unknownDistrictIsABadRequest() throws Exception {
        Vendor vendor = saveVendor(VendorStatus.APPROVED);

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"+94771234567\",\"district\":\"ATLANTIS\"}"))
                .andExpect(status().isBadRequest());

        assertThat(reload(vendor).getDistrict()).isEqualTo(District.COLOMBO);
    }

    @Test
    void updateWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "COUPLE", "ADMIN" })
    void couplesAndAdminsCantUpdate(Role role) throws Exception {
        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(insertUser(role.name()), role))
                .contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    // 403 comes before field checks, so a bad body still gets VENDOR_NOT_APPROVED
    @ParameterizedTest
    @EnumSource(value = VendorStatus.class, names = { "PENDING", "REJECTED", "SUSPENDED" })
    void notApprovedVendorCantUpdate(VendorStatus status) throws Exception {
        Vendor vendor = saveVendor(status);

        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(vendor.getUserId(), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"bad\",\"district\":\"KANDY\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));

        assertThat(reload(vendor).getDistrict()).isEqualTo(District.COLOMBO);
    }

    @Test
    void vendorWithoutAVendorRowCantUpdate() throws Exception {
        mockMvc.perform(put(URL).header(HttpHeaders.AUTHORIZATION, token(insertUser("VENDOR"), Role.VENDOR))
                .contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
    }

    // ---- helpers ----

    private static String validBody() {
        return """
                {"description":"Candid wedding photos","phone":"+94771234567","district":"KANDY",
                 "address":"12 Lake Road, Kandy","websiteUrl":"https://studio.example.com",
                 "facebookUrl":"https://facebook.com/studio","instagramUrl":"https://instagram.com/studio"}
                """;
    }

    // Reads the row again from the database, not from the persistence context
    private Vendor reload(Vendor vendor) {
        entityManager.flush();
        entityManager.clear();
        return vendorRepository.findById(vendor.getId()).orElseThrow();
    }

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
