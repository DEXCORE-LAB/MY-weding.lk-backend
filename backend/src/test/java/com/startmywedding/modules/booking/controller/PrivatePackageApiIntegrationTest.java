package com.startmywedding.modules.booking.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.booking.event.WeddingDateChangeListener;
import com.startmywedding.modules.booking.service.BookingTestData;
import com.startmywedding.modules.booking.service.CoupleBookingService;
import com.startmywedding.modules.booking.service.VendorBookingService;
import com.startmywedding.modules.task.service.TaskService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.controller.CouplePackageController;
import com.startmywedding.modules.vendor.controller.PackageCompareController;
import com.startmywedding.modules.vendor.controller.VendorController;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.PackageQueryService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// SMW-134 end to end: the vendor's couple list, and that a private package only ever reaches its own couple.
// Real security, controllers, services and MySQL; no test transaction, so every call commits and data is cleaned up.
@WebMvcTest({ CoupleBookingController.class, VendorBookingCoupleController.class, CouplePackageController.class,
        PackageCompareController.class, VendorController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        CoupleBookingService.class, VendorBookingService.class, WeddingDateChangeListener.class, TaskService.class,
        VendorQueryService.class, PackageLookupService.class, PackageQueryService.class, WeddingDetailsService.class,
        UserService.class, BookingApiIntegrationTest.TaskRules.class })
@TestPropertySource(properties = "jwt.secret=" + BookingApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PrivatePackageApiIntegrationTest {

    private static final String COUPLES_URL = "/api/v1/vendor/booking-couples";
    private static final String COUPLE_BOOKINGS_URL = "/api/v1/couple/bookings";
    private static final String COUPLE_PACKAGES_URL = "/api/v1/couple/packages";
    private static final String COMPARE_URL = "/api/v1/vendors/packages";
    private static final LocalDate WEDDING = LocalDate.now(WeddingDetailsService.SRI_LANKA).plusYears(1);
    // Cheaper than the public package, so a leak would show up in the starting price
    private static final BigDecimal PRIVATE_PRICE = new BigDecimal("40000.00");

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private BookingTestData data;
    private Long couple;
    private Long otherCouple;
    private Long vendor;
    private Long privatePkg;
    private String coupleToken;
    private String otherCoupleToken;
    private String vendorToken;
    private String otherVendorToken;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new BookingTestData(jdbc);
        couple = data.coupleWithDate(WEDDING);
        data.setCoupleNames(couple, "Nimali", "Kasun");
        otherCouple = data.coupleWithDate(WEDDING);
        vendor = data.vendor("PHOTOGRAPHER");
        data.publishedPackage(vendor);
        privatePkg = data.privatePackage(vendor, couple, PRIVATE_PRICE, "PUBLISHED");
        coupleToken = token(couple, Role.COUPLE);
        otherCoupleToken = token(otherCouple, Role.COUPLE);
        vendorToken = token(data.vendorUserId(vendor), Role.VENDOR);
        otherVendorToken = token(data.vendorUserId(data.vendor("PHOTOGRAPHER")), Role.VENDOR);
    }

    @AfterEach
    void cleanUp() {
        data.cleanUp();
    }

    // ---- GET /vendor/booking-couples ----

    @Test
    void couplesListNeedsAnApprovedVendor() throws Exception {
        mockMvc.perform(get(COUPLES_URL)).andExpect(status().isUnauthorized());
        for (Role role : List.of(Role.COUPLE, Role.ADMIN)) {
            mockMvc.perform(get(COUPLES_URL).header(HttpHeaders.AUTHORIZATION, token(couple, role)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").doesNotExist());
        }
        jdbc.update("UPDATE vendor SET status = 'SUSPENDED' WHERE id = ?", vendor);
        mockMvc.perform(get(COUPLES_URL).header(HttpHeaders.AUTHORIZATION, vendorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
    }

    @Test
    void couplesListIsEmptyWithoutRequests() throws Exception {
        mockMvc.perform(get(COUPLES_URL).header(HttpHeaders.AUTHORIZATION, vendorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void eachCoupleOnceWithTheWeddingDateOfTheirLatestRequest() throws Exception {
        LocalDate oldDate = WEDDING.minusMonths(2);
        Long oldAccount = data.coupleWithDate(WEDDING);
        // Any status counts; the couple's later request has the newer date
        insertBooking(couple, "CANCELLED", oldDate, "2026-12-01 10:00:00");
        insertBooking(oldAccount, "REJECTED", WEDDING.plusDays(3), "2026-12-02 10:00:00");
        insertBooking(couple, "PENDING", WEDDING, "2026-12-03 10:00:00");
        // Another vendor's couple never shows up
        insertBookingFor(data.vendor("PHOTOGRAPHER"), otherCouple, "PENDING", WEDDING, "2026-12-04 10:00:00");

        mockMvc.perform(get(COUPLES_URL).header(HttpHeaders.AUTHORIZATION, vendorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].coupleUserId").value(contains(couple.intValue(), oldAccount.intValue())))
                .andExpect(jsonPath("$[0].coupleNames.brideName").value("Nimali"))
                .andExpect(jsonPath("$[0].coupleNames.groomName").value("Kasun"))
                .andExpect(jsonPath("$[0].weddingDate").value(WEDDING.toString()))
                .andExpect(jsonPath("$[0].*", hasSize(3)))
                .andExpect(jsonPath("$[0].coupleNames.*", hasSize(2)))
                // Account made before names existed: the object is there, both names null
                .andExpect(jsonPath("$[1].coupleNames.brideName").value(nullValue()))
                .andExpect(jsonPath("$[1].coupleNames.groomName").value(nullValue()))
                .andExpect(jsonPath("$[1].weddingDate").value(WEDDING.plusDays(3).toString()));
    }

    // ---- LP test 1: the task already has an open request ----

    @Test
    void privatePackageOnATaskWithAnOpenRequestIsRefusedAndAnotherTaskWorks() throws Exception {
        Long publicPkg = jdbc.queryForObject(
                "SELECT id FROM vendor_package WHERE vendor_id = ? AND visibility = 'PUBLIC'", Long.class, vendor);
        Long task = data.task(couple, "PHOTOGRAPHER");
        request(coupleToken, task, publicPkg).andExpect(status().isCreated());

        // Same answer and code as any other package on a task that already has a request
        request(coupleToken, task, privatePkg)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TASK_PACKAGE_CHANGE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("The package can't be changed at this stage"));
        assertThat(data.bookingCount(couple)).isEqualTo(1);

        request(coupleToken, data.task(couple, "PHOTOGRAPHER"), privatePkg)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.packageId").value(privatePkg))
                .andExpect(jsonPath("$.bookingFeePercent").value(10));
    }

    // ---- LP test 2: nobody else sees it ----

    @Test
    void publicProfileAndStartingPriceNeverShowIt() throws Exception {
        for (String auth : new String[] { null, coupleToken, otherCoupleToken, otherVendorToken }) {
            mockMvc.perform(withAuth(get("/api/v1/vendors/" + vendor), auth))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.packages", hasSize(1)))
                    .andExpect(jsonPath("$.packages[*].id").value(not(hasItem(privatePkg.intValue()))))
                    .andExpect(jsonPath("$.startingPrice").value(150000.0));
            mockMvc.perform(withAuth(get("/api/v1/vendors").param("category", "PHOTOGRAPHER").param("size", "50"),
                            auth))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[?(@.id == " + vendor + ")].startingPrice").value(contains(150000.0)));
        }
    }

    @Test
    void compareShowsItOnlyToItsCouple() throws Exception {
        for (String auth : new String[] { null, otherCoupleToken, otherVendorToken, vendorToken }) {
            mockMvc.perform(withAuth(get(COMPARE_URL).param("ids", privatePkg.toString()), auth))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(get(COMPARE_URL).param("ids", privatePkg.toString())
                        .header(HttpHeaders.AUTHORIZATION, coupleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(privatePkg))
                .andExpect(jsonPath("$[0].privatePackage").value(true));
    }

    @Test
    void privateListIsOnlyTheCouplesOwn() throws Exception {
        mockMvc.perform(get(COUPLE_PACKAGES_URL).header(HttpHeaders.AUTHORIZATION, coupleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains(privatePkg.intValue())));
        mockMvc.perform(get(COUPLE_PACKAGES_URL).header(HttpHeaders.AUTHORIZATION, otherCoupleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get(COUPLE_PACKAGES_URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void anotherCoupleCantBookIt() throws Exception {
        request(otherCoupleToken, data.task(otherCouple, "PHOTOGRAPHER"), privatePkg)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Package not found"));
        assertThat(data.bookingCount(otherCouple)).isZero();
    }

    @Test
    void anotherCoupleBookingAnUnpublishedPrivatePackageGets404() throws Exception {
        jdbc.update("UPDATE vendor_package SET status = 'UNPUBLISHED' WHERE id = ?", privatePkg);

        request(otherCoupleToken, data.task(otherCouple, "PHOTOGRAPHER"), privatePkg)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Package not found"));
        assertThat(data.bookingCount(otherCouple)).isZero();
    }

    // ---- LP test 3: unpublished is hidden from its own couple too ----

    @Test
    void unpublishedOrDraftPrivatePackageIsHiddenFromItsCouple() throws Exception {
        for (String status : List.of("UNPUBLISHED", "DRAFT")) {
            jdbc.update("UPDATE vendor_package SET status = ? WHERE id = ?", status, privatePkg);

            mockMvc.perform(get(COUPLE_PACKAGES_URL).header(HttpHeaders.AUTHORIZATION, coupleToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));
            mockMvc.perform(get(COMPARE_URL).param("ids", privatePkg.toString())
                            .header(HttpHeaders.AUTHORIZATION, coupleToken))
                    .andExpect(status().isNotFound());
            request(coupleToken, data.task(couple, "PHOTOGRAPHER"), privatePkg)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("PACKAGE_NOT_AVAILABLE"));
        }
        assertThat(data.bookingCount(couple)).isZero();
    }

    // ---- helpers ----

    private ResultActions request(String auth, Long taskId, Long packageId) throws Exception {
        return mockMvc.perform(post(COUPLE_BOOKINGS_URL).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"taskId\": " + taskId + ", \"packageId\": " + packageId + "}"));
    }

    private static MockHttpServletRequestBuilder withAuth(MockHttpServletRequestBuilder call, String auth) {
        return auth == null ? call : call.header(HttpHeaders.AUTHORIZATION, auth);
    }

    private void insertBooking(Long coupleId, String status, LocalDate weddingDate, String createdAt) {
        insertBookingFor(vendor, coupleId, status, weddingDate, createdAt);
    }

    // Plain SQL row with a fixed time, each on its own new package so the unique keys never clash.
    // BookingTestData.cleanUp removes it with the couple.
    private void insertBookingFor(Long vendorId, Long coupleId, String status, LocalDate weddingDate,
            String createdAt) {
        Long pkg = data.publishedPackage(vendorId);
        jdbc.update("""
                INSERT INTO booking (couple_user_id, package_id, vendor_id, status, package_name, price,
                                     booking_fee_percent, booking_fee, vendor_business_name, category_code,
                                     wedding_date, cancelled_by, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'Gold Album', 150000, 15, 22500, 'Booking Test Studio', 'PHOTOGRAPHER',
                        ?, ?, ?, ?)
                """, coupleId, pkg, vendorId, status, weddingDate, "CANCELLED".equals(status) ? "COUPLE" : null,
                createdAt, createdAt);
    }

    private String token(Long userId, Role role) {
        return "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role);
    }
}
