package com.startmywedding.modules.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.booking.dto.response.VendorBookingResponse;
import com.startmywedding.modules.booking.entity.BookingParty;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.task.service.TaskService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.service.PackageErrorCodes;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// The vendor's list, accept, reject and cancel with the real task, user and vendor services on a real MySQL.
// Requests are made through the real couple service. No test transaction: every call commits.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, VendorBookingService.class, CoupleBookingService.class, TaskService.class,
        VendorQueryService.class, PackageLookupService.class, WeddingDetailsService.class, UserService.class,
        VendorBookingServiceTest.Beans.class })
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class VendorBookingServiceTest {

    private static final LocalDate TODAY = LocalDate.now(WeddingDetailsService.SRI_LANKA);

    // TaskPackageValidator is package-private in the task module, so it's picked up by name
    @TestConfiguration
    @ComponentScan(basePackageClasses = TaskService.class, useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*\\.TaskPackageValidator"))
    static class Beans {
        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private VendorBookingService service;

    @Autowired
    private CoupleBookingService coupleService;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private BookingTestData data;
    private Long couple;
    private Long vendor;
    private Long vendorUser;
    private Long pkg;
    private Long task;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new BookingTestData(jdbc);
        couple = data.coupleWithDate(TODAY.plusYears(1));
        data.setCoupleNames(couple, "Nimali", "Kasun");
        vendor = data.vendor("PHOTOGRAPHER");
        vendorUser = data.vendorUserId(vendor);
        pkg = data.publishedPackage(vendor);
        task = data.task(couple, "PHOTOGRAPHER");
    }

    @AfterEach
    void cleanUp() {
        data.cleanUp();
    }

    // ---- list and get ----

    @Test
    void listIsNewestFirstWithCoupleNamesAndOnlyThisVendors() {
        Long first = request();
        Long secondCouple = data.coupleWithDate(TODAY.plusMonths(6));
        Long second = coupleService.request(secondCouple, data.task(secondCouple, "PHOTOGRAPHER"), pkg).id();
        Long otherVendor = data.vendor("PHOTOGRAPHER");
        Long elsewhere = data.task(couple, "PHOTOGRAPHER");
        coupleService.request(couple, elsewhere, data.publishedPackage(otherVendor));

        PageResponse<VendorBookingResponse> page = service.list(vendorUser, null, 0, 20);

        assertThat(page.content()).extracting(VendorBookingResponse::id).containsExactly(second, first);
        assertThat(page.totalElements()).isEqualTo(2);
        VendorBookingResponse mine = page.content().get(1);
        assertThat(mine.coupleNames().brideName()).isEqualTo("Nimali");
        assertThat(mine.coupleNames().groomName()).isEqualTo("Kasun");
        assertThat(mine.packageName()).isEqualTo("Gold Album");
        assertThat(mine.bookingFee()).isEqualByComparingTo("22500.00");
        assertThat(mine.weddingDate()).isEqualTo(TODAY.plusYears(1));
        assertThat(mine.status()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void listFiltersByOneOrMoreStatusesAndPages() {
        Long pending = request();
        Long secondTask = data.task(couple, "PHOTOGRAPHER");
        Long rejected = coupleService.request(couple, secondTask, data.publishedPackage(vendor)).id();
        service.reject(vendorUser, rejected);
        Long thirdTask = data.task(couple, "PHOTOGRAPHER");
        Long cancelled = coupleService.request(couple, thirdTask, data.publishedPackage(vendor)).id();
        coupleService.cancel(couple, cancelled);

        assertThat(service.list(vendorUser, List.of(BookingStatus.PENDING), 0, 20).content())
                .extracting(VendorBookingResponse::id).containsExactly(pending);
        assertThat(service.list(vendorUser,
                List.of(BookingStatus.REJECTED, BookingStatus.CANCELLED, BookingStatus.COMPLETED), 0, 20).content())
                .extracting(VendorBookingResponse::id).containsExactly(cancelled, rejected);
        assertThat(service.list(vendorUser, List.of(), 0, 20).totalElements()).isEqualTo(3);

        PageResponse<VendorBookingResponse> firstPage = service.list(vendorUser, null, 0, 2);
        assertThat(firstPage.content()).hasSize(2);
        assertThat(firstPage.totalPages()).isEqualTo(2);
        assertThat(service.list(vendorUser, null, 1, 2).content()).extracting(VendorBookingResponse::id)
                .containsExactly(pending);
    }

    @Test
    void getShowsOwnBookingAndAnotherVendorGets404() {
        Long id = request();
        Long otherVendorUser = data.vendorUserId(data.vendor("PHOTOGRAPHER"));

        assertThat(service.get(vendorUser, id).coupleNames().brideName()).isEqualTo("Nimali");
        assertThatThrownBy(() -> service.get(otherVendorUser, id))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Booking not found");
    }

    @Test
    void coupleWithoutNamesHasEmptyNames() {
        data.setCoupleNames(couple, null, null);
        Long id = request();

        VendorBookingResponse booking = service.get(vendorUser, id);

        assertThat(booking.coupleNames().brideName()).isNull();
        assertThat(booking.coupleNames().groomName()).isNull();
    }

    // ---- accept ----

    @Test
    void acceptMovesTheBookingAndTheTask() {
        Long id = request();

        VendorBookingResponse accepted = service.accept(vendorUser, id);

        assertThat(accepted.status()).isEqualTo(BookingStatus.ACCEPTED);
        assertThat(accepted.respondedAt()).isNotNull();
        assertThat(data.bookingRow(id).get("status")).isEqualTo("ACCEPTED");
        Map<String, Object> taskRow = data.taskRow(task);
        assertThat(taskRow.get("status")).isEqualTo("AWAITING_PAYMENT");
        assertThat(taskRow.get("selected_vendor_package_id")).isEqualTo(pkg);
        assertThat(coupleService.get(couple, id).status()).isEqualTo(BookingStatus.ACCEPTED);
    }

    @Test
    void acceptOnTheWeddingDayIsStillAllowed() {
        Long id = request();
        jdbc.update("UPDATE booking SET wedding_date = ? WHERE id = ?", TODAY, id);

        assertThat(service.accept(vendorUser, id).status()).isEqualTo(BookingStatus.ACCEPTED);
    }

    @Test
    void acceptAfterTheWeddingDateIsRefused() {
        Long id = request();
        jdbc.update("UPDATE booking SET wedding_date = ? WHERE id = ?", TODAY.minusDays(1), id);

        assertThatThrownBy(() -> service.accept(vendorUser, id))
                .isInstanceOfSatisfying(BadRequestException.class,
                        e -> assertThat(e.getCode()).isEqualTo(BookingErrorCodes.WEDDING_DATE_PASSED));
        assertThat(data.bookingRow(id).get("status")).isEqualTo("PENDING");
        assertThat(data.taskRow(task).get("status")).isEqualTo("AWAITING_VENDOR");
    }

    @Test
    void secondAcceptIs409() {
        Long id = request();
        service.accept(vendorUser, id);

        assertStatusRefused(() -> service.accept(vendorUser, id));
    }

    @Test
    void acceptOfACancelledRequestIs409() {
        Long id = request();
        coupleService.cancel(couple, id);

        assertStatusRefused(() -> service.accept(vendorUser, id));
        assertThat(data.taskRow(task).get("status")).isEqualTo("NO_VENDOR");
    }

    // ---- reject ----

    @Test
    void rejectFreesTheTaskAndTheCoupleCanAskAgain() {
        Long id = request();

        VendorBookingResponse rejected = service.reject(vendorUser, id);

        assertThat(rejected.status()).isEqualTo(BookingStatus.REJECTED);
        assertThat(rejected.respondedAt()).isNotNull();
        assertThat(rejected.cancelledBy()).isNull();
        Map<String, Object> taskRow = data.taskRow(task);
        assertThat(taskRow.get("status")).isEqualTo("NO_VENDOR");
        assertThat(taskRow.get("selected_vendor_package_id")).isNull();
        assertThat(taskRow.get("selected_price")).isNull();

        assertThat(coupleService.request(couple, task, pkg).status()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void rejectOfAnAcceptedBookingIs409() {
        Long id = request();
        service.accept(vendorUser, id);

        assertStatusRefused(() -> service.reject(vendorUser, id));
        assertThat(data.bookingRow(id).get("status")).isEqualTo("ACCEPTED");
    }

    // ---- cancel ----

    @Test
    void vendorCancelOfAPendingRequest() {
        Long id = request();

        VendorBookingResponse cancelled = service.cancel(vendorUser, id);

        assertThat(cancelled.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.cancelledBy()).isEqualTo(BookingParty.VENDOR);
        assertThat(cancelled.cancelledAt()).isNotNull();
        assertThat(data.bookingRow(id).get("cancelled_by")).isEqualTo("VENDOR");
        assertThat(data.taskRow(task).get("status")).isEqualTo("NO_VENDOR");
    }

    @Test
    void vendorCancelOfAnAcceptedBookingFreesTheTask() {
        Long id = request();
        service.accept(vendorUser, id);

        assertThat(service.cancel(vendorUser, id).status()).isEqualTo(BookingStatus.CANCELLED);
        Map<String, Object> taskRow = data.taskRow(task);
        assertThat(taskRow.get("status")).isEqualTo("NO_VENDOR");
        assertThat(taskRow.get("selected_vendor_package_id")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = { "REJECTED", "CANCELLED", "CONFIRMED", "COMPLETED" })
    void vendorCancelIsRefusedForOtherStatuses(String status) {
        Long id = request();
        jdbc.update("UPDATE booking SET status = ?, cancelled_by = ? WHERE id = ?", status,
                "CANCELLED".equals(status) ? "COUPLE" : null, id);

        assertStatusRefused(() -> service.cancel(vendorUser, id));
        assertThat(data.bookingRow(id).get("status")).isEqualTo(status);
    }

    // ---- other vendor and not approved ----

    @Test
    void anotherVendorCantChangeTheBooking() {
        Long id = request();
        Long otherVendorUser = data.vendorUserId(data.vendor("PHOTOGRAPHER"));

        assertThatThrownBy(() -> service.accept(otherVendorUser, id)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.reject(otherVendorUser, id)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.cancel(otherVendorUser, id)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(service.list(otherVendorUser, null, 0, 20).content()).isEmpty();
        assertThat(data.bookingRow(id).get("status")).isEqualTo("PENDING");
    }

    @ParameterizedTest
    @ValueSource(strings = { "PENDING", "REJECTED", "SUSPENDED" })
    void notApprovedVendorGets403Everywhere(String status) {
        Long id = request();
        jdbc.update("UPDATE vendor SET status = ? WHERE id = ?", status, vendor);

        assertForbidden(() -> service.list(vendorUser, null, 0, 20));
        assertForbidden(() -> service.get(vendorUser, id));
        assertForbidden(() -> service.accept(vendorUser, id));
        assertForbidden(() -> service.reject(vendorUser, id));
        assertForbidden(() -> service.cancel(vendorUser, id));
        assertThat(data.bookingRow(id).get("status")).isEqualTo("PENDING");
    }

    @Test
    void userWithoutAVendorRowGets403() {
        assertForbidden(() -> service.list(couple, null, 0, 20));
    }

    // ---- helpers ----

    private Long request() {
        return coupleService.request(couple, task, pkg).id();
    }

    private static void assertStatusRefused(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        e -> assertThat(e.getCode()).isEqualTo(BookingErrorCodes.BOOKING_STATUS_CHANGE_NOT_ALLOWED));
    }

    private static void assertForbidden(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ForbiddenException.class,
                        e -> assertThat(e.getCode()).isEqualTo(PackageErrorCodes.VENDOR_NOT_APPROVED));
    }
}
