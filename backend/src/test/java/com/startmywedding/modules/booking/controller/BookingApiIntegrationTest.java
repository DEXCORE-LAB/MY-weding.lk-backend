package com.startmywedding.modules.booking.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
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

import com.jayway.jsonpath.JsonPath;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.booking.event.WeddingDateChangeListener;
import com.startmywedding.modules.booking.service.BookingTestData;
import com.startmywedding.modules.booking.service.CoupleBookingService;
import com.startmywedding.modules.booking.service.VendorBookingService;
import com.startmywedding.modules.task.controller.WeddingDetailsController;
import com.startmywedding.modules.task.service.TaskService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// Real HTTP -> real security rules -> controllers -> real services -> MySQL. No test transaction (the wedding
// details save refuses to run inside one), so every call commits and BookingTestData cleans up.
@WebMvcTest({ CoupleBookingController.class, VendorBookingController.class, WeddingDetailsController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        CoupleBookingService.class, VendorBookingService.class, WeddingDateChangeListener.class, TaskService.class,
        VendorQueryService.class, PackageLookupService.class, WeddingDetailsService.class, UserService.class,
        BookingApiIntegrationTest.TaskRules.class })
@TestPropertySource(properties = "jwt.secret=" + BookingApiIntegrationTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BookingApiIntegrationTest {

    // Test-only key, never used outside tests
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1mb3ItYm9va2luZy1hcGktdGVzdHMtMDEyMzQ1Njc4OQ==";

    private static final String COUPLE_URL = "/api/v1/couple/bookings";
    private static final String VENDOR_URL = "/api/v1/vendor/bookings";
    private static final LocalDate WEDDING = LocalDate.now(WeddingDetailsService.SRI_LANKA).plusYears(1);

    // TaskPackageValidator is package-private in the task module, so it's picked up by name
    @TestConfiguration
    @ComponentScan(basePackageClasses = TaskService.class, useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*\\.TaskPackageValidator"))
    static class TaskRules {
    }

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
    private Long vendor;
    private Long pkg;
    private Long task;
    private String coupleToken;
    private String vendorToken;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new BookingTestData(jdbc);
        couple = data.coupleWithDate(WEDDING);
        data.setCoupleNames(couple, "Nimali", "Kasun");
        vendor = data.vendor("PHOTOGRAPHER");
        pkg = data.publishedPackage(vendor);
        task = data.task(couple, "PHOTOGRAPHER");
        coupleToken = token(couple, Role.COUPLE);
        vendorToken = token(data.vendorUserId(vendor), Role.VENDOR);
    }

    @AfterEach
    void cleanUp() {
        data.cleanUp();
    }

    // ---- who may call ----

    @Test
    void everyEndpointNeedsAToken() throws Exception {
        for (MockHttpServletRequestBuilder call : coupleCalls(1L)) {
            mockMvc.perform(call).andExpect(status().isUnauthorized());
        }
        for (MockHttpServletRequestBuilder call : vendorCalls(1L)) {
            mockMvc.perform(call).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void coupleEndpointsAreForCouplesOnly() throws Exception {
        for (Role role : List.of(Role.VENDOR, Role.ADMIN)) {
            String other = token(couple, role);
            for (MockHttpServletRequestBuilder call : coupleCalls(1L)) {
                mockMvc.perform(call.header(HttpHeaders.AUTHORIZATION, other))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").doesNotExist());
            }
        }
    }

    @Test
    void vendorEndpointsAreForVendorsOnly() throws Exception {
        for (Role role : List.of(Role.COUPLE, Role.ADMIN)) {
            String other = token(couple, role);
            for (MockHttpServletRequestBuilder call : vendorCalls(1L)) {
                mockMvc.perform(call.header(HttpHeaders.AUTHORIZATION, other))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").doesNotExist());
            }
        }
    }

    @Test
    void notApprovedVendorGetsVendorNotApprovedEverywhere() throws Exception {
        long id = requestBooking();
        jdbc.update("UPDATE vendor SET status = 'SUSPENDED' WHERE id = ?", vendor);

        for (MockHttpServletRequestBuilder call : vendorCalls(id)) {
            mockMvc.perform(call.header(HttpHeaders.AUTHORIZATION, vendorToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
        }
    }

    // ---- couple ----

    @Test
    void requestGives201WithTheWholeBooking() throws Exception {
        sendRequest(task, pkg)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(notNullValue()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.taskId").value(task))
                .andExpect(jsonPath("$.packageId").value(pkg))
                .andExpect(jsonPath("$.packageName").value("Gold Album"))
                .andExpect(jsonPath("$.packageDescription").value("Two photographers and an album"))
                .andExpect(jsonPath("$.price").value(150000.0))
                .andExpect(jsonPath("$.bookingFeePercent").value(15))
                .andExpect(jsonPath("$.bookingFee").value(22500.0))
                .andExpect(jsonPath("$.vendorId").value(vendor))
                .andExpect(jsonPath("$.vendorBusinessName").value("Booking Test Studio"))
                .andExpect(jsonPath("$.categoryCode").value("PHOTOGRAPHER"))
                .andExpect(jsonPath("$.weddingDate").value(WEDDING.toString()))
                .andExpect(jsonPath("$.cancelledBy").value(nullValue()))
                .andExpect(jsonPath("$.requestedAt").value(notNullValue()))
                .andExpect(jsonPath("$.respondedAt").value(nullValue()))
                .andExpect(jsonPath("$.cancelledAt").value(nullValue()))
                .andExpect(jsonPath("$.updatedAt").value(notNullValue()))
                .andExpect(jsonPath("$.*", hasSize(18)));
    }

    @Test
    void missingIdsAreFieldErrors() throws Exception {
        mockMvc.perform(post(COUPLE_URL).header(HttpHeaders.AUTHORIZATION, coupleToken)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field", containsInAnyOrder("taskId", "packageId")));
        assertNoBookings();
    }

    @Test
    void requestErrorsHaveTheirCodes() throws Exception {
        Long noDate = data.couple();
        Long theirTask = data.task(noDate, "PHOTOGRAPHER");
        mockMvc.perform(post(COUPLE_URL).header(HttpHeaders.AUTHORIZATION, token(noDate, Role.COUPLE))
                .contentType(MediaType.APPLICATION_JSON).content(body(theirTask, pkg)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEDDING_DATE_REQUIRED"));

        sendRequest(999_999L, pkg)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Task not found"));
        sendRequest(task, 999_999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Package not found"));

        sendRequest(task, pkg).andExpect(status().isCreated());
        sendRequest(task, data.publishedPackage(vendor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TASK_PACKAGE_CHANGE_NOT_ALLOWED"));
        sendRequest(data.task(couple, "PHOTOGRAPHER"), pkg)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PACKAGE_ALREADY_ON_TASK"));
    }

    @Test
    void coupleListGetAndCancel() throws Exception {
        long id = requestBooking();

        mockMvc.perform(get(COUPLE_URL).header(HttpHeaders.AUTHORIZATION, coupleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(id));
        mockMvc.perform(get(COUPLE_URL + "/" + id).header(HttpHeaders.AUTHORIZATION, coupleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        mockMvc.perform(post(COUPLE_URL + "/" + id + "/cancel").header(HttpHeaders.AUTHORIZATION, coupleToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledBy").value("COUPLE"))
                .andExpect(jsonPath("$.cancelledAt").value(notNullValue()));
        mockMvc.perform(post(COUPLE_URL + "/" + id + "/cancel").header(HttpHeaders.AUTHORIZATION, coupleToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_STATUS_CHANGE_NOT_ALLOWED"));
    }

    @Test
    void anotherCouplesBookingIs404() throws Exception {
        long id = requestBooking();
        String otherToken = token(data.couple(), Role.COUPLE);

        mockMvc.perform(get(COUPLE_URL + "/" + id).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Booking not found"));
        mockMvc.perform(post(COUPLE_URL + "/" + id + "/cancel").header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(COUPLE_URL).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    // ---- vendor ----

    @Test
    void vendorSeesThePageWithCoupleNamesAndNoContactDetails() throws Exception {
        long id = requestBooking();

        mockMvc.perform(get(VENDOR_URL).header(HttpHeaders.AUTHORIZATION, vendorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].coupleNames.brideName").value("Nimali"))
                .andExpect(jsonPath("$.content[0].coupleNames.groomName").value("Kasun"))
                .andExpect(jsonPath("$.content[0].bookingFee").value(22500.0))
                .andExpect(jsonPath("$.content[0].taskId").doesNotExist())
                .andExpect(jsonPath("$.content[0].vendorId").doesNotExist())
                .andExpect(jsonPath("$.content[0].coupleUserId").doesNotExist())
                .andExpect(jsonPath("$.content[0].*", hasSize(16)));
    }

    // LP: older accounts can have no bride or groom name
    @Test
    void coupleWithoutNamesStillWorks() throws Exception {
        data.setCoupleNames(couple, null, null);
        long id = requestBooking();

        mockMvc.perform(get(VENDOR_URL + "/" + id).header(HttpHeaders.AUTHORIZATION, vendorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coupleNames.brideName").value(nullValue()))
                .andExpect(jsonPath("$.coupleNames.groomName").value(nullValue()));
    }

    @Test
    void statusFilterCanRepeat() throws Exception {
        long pending = requestBooking();
        Long secondTask = data.task(couple, "PHOTOGRAPHER");
        long rejected = id(sendRequest(secondTask, data.publishedPackage(vendor)));
        vendorPost(rejected, "reject").andExpect(status().isOk());

        mockMvc.perform(get(VENDOR_URL).param("status", "PENDING").header(HttpHeaders.AUTHORIZATION, vendorToken))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(pending));
        mockMvc.perform(get(VENDOR_URL).param("status", "REJECTED", "CANCELLED", "COMPLETED")
                .header(HttpHeaders.AUTHORIZATION, vendorToken))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(rejected));
    }

    @Test
    void badListParametersAre400() throws Exception {
        for (String[] param : List.of(new String[] { "status", "MAYBE" }, new String[] { "size", "51" },
                new String[] { "size", "0" }, new String[] { "page", "-1" })) {
            mockMvc.perform(get(VENDOR_URL).param(param[0], param[1]).header(HttpHeaders.AUTHORIZATION, vendorToken))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void acceptRejectAndCancelThroughTheApi() throws Exception {
        long id = requestBooking();

        vendorPost(id, "accept")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.respondedAt").value(notNullValue()));
        vendorPost(id, "reject")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_STATUS_CHANGE_NOT_ALLOWED"));
        vendorPost(id, "cancel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledBy").value("VENDOR"));
        vendorPost(id, "accept").andExpect(status().isConflict());
    }

    @Test
    void acceptAfterTheWeddingDateIs400() throws Exception {
        long id = requestBooking();
        jdbc.update("UPDATE booking SET wedding_date = ? WHERE id = ?", WEDDING.minusYears(2), id);

        vendorPost(id, "accept")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEDDING_DATE_PASSED"))
                .andExpect(jsonPath("$.message").value("The wedding date has already passed"));
    }

    @Test
    void anotherVendorsBookingIs404() throws Exception {
        long id = requestBooking();
        String otherToken = token(data.vendorUserId(data.vendor("PHOTOGRAPHER")), Role.VENDOR);

        for (MockHttpServletRequestBuilder call : vendorCalls(id).subList(1, 5)) {
            mockMvc.perform(call.header(HttpHeaders.AUTHORIZATION, otherToken))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Booking not found"));
        }
    }

    // ---- wedding date (what Navodya's form gets) ----

    @Test
    void clearingTheWeddingDateWithAnOpenRequestIs409() throws Exception {
        requestBooking();

        mockMvc.perform(put("/api/v1/couple/wedding").header(HttpHeaders.AUTHORIZATION, coupleToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"weddingDate\": null}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WEDDING_DATE_HAS_OPEN_REQUESTS"))
                .andExpect(jsonPath("$.message")
                        .value("You have open booking requests. Cancel them before removing your wedding date."));
        mockMvc.perform(get("/api/v1/couple/wedding").header(HttpHeaders.AUTHORIZATION, coupleToken))
                .andExpect(jsonPath("$.weddingDate").value(WEDDING.toString()));
    }

    @Test
    void newWeddingDateSendsAnAcceptedBookingBackToPending() throws Exception {
        long id = requestBooking();
        vendorPost(id, "accept").andExpect(status().isOk());
        LocalDate newDate = WEDDING.plusMonths(1);

        mockMvc.perform(put("/api/v1/couple/wedding").header(HttpHeaders.AUTHORIZATION, coupleToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"weddingDate\": \"" + newDate + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get(COUPLE_URL + "/" + id).header(HttpHeaders.AUTHORIZATION, coupleToken))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.weddingDate").value(newDate.toString()))
                .andExpect(jsonPath("$.respondedAt").value(nullValue()));
    }

    // ---- helpers ----

    private List<MockHttpServletRequestBuilder> coupleCalls(Long id) {
        return List.of(
                post(COUPLE_URL).contentType(MediaType.APPLICATION_JSON).content(body(1L, 1L)),
                get(COUPLE_URL),
                get(COUPLE_URL + "/" + id),
                post(COUPLE_URL + "/" + id + "/cancel"));
    }

    // list first, then the four that take an id
    private List<MockHttpServletRequestBuilder> vendorCalls(Long id) {
        return List.of(
                get(VENDOR_URL),
                get(VENDOR_URL + "/" + id),
                post(VENDOR_URL + "/" + id + "/accept"),
                post(VENDOR_URL + "/" + id + "/reject"),
                post(VENDOR_URL + "/" + id + "/cancel"));
    }

    private ResultActions sendRequest(Long taskId, Long packageId) throws Exception {
        return mockMvc.perform(post(COUPLE_URL).header(HttpHeaders.AUTHORIZATION, coupleToken)
                .contentType(MediaType.APPLICATION_JSON).content(body(taskId, packageId)));
    }

    private long requestBooking() throws Exception {
        return id(sendRequest(task, pkg).andExpect(status().isCreated()));
    }

    private ResultActions vendorPost(long id, String action) throws Exception {
        return mockMvc.perform(post(VENDOR_URL + "/" + id + "/" + action).header(HttpHeaders.AUTHORIZATION, vendorToken));
    }

    private static long id(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static String body(Long taskId, Long packageId) {
        return "{\"taskId\": " + taskId + ", \"packageId\": " + packageId + "}";
    }

    private void assertNoBookings() {
        assertThat(data.bookingCount(couple)).isZero();
    }

    private String token(Long userId, Role role) {
        return "Bearer " + jwtService.generateAccessToken(userId, "user" + userId + "@example.com", role);
    }
}
