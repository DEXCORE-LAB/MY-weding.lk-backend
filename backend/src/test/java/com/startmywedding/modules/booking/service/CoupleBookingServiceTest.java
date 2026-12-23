package com.startmywedding.modules.booking.service;

import static com.startmywedding.modules.booking.service.BookingTestData.PRICE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.booking.dto.response.BookingResponse;
import com.startmywedding.modules.booking.entity.BookingParty;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.task.service.TaskErrorCodes;
import com.startmywedding.modules.task.service.TaskService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// Couple requests and cancels with the real task, wedding date and package services on a real MySQL.
// No test transaction: every call commits, so "nothing saved" really means rolled back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, CoupleBookingService.class, TaskService.class, VendorQueryService.class,
        PackageLookupService.class, WeddingDetailsService.class, CoupleBookingServiceTest.TaskRules.class })
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CoupleBookingServiceTest {

    private static final LocalDate IN_A_YEAR = LocalDate.now(WeddingDetailsService.SRI_LANKA).plusYears(1);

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
    private CoupleBookingService service;

    @Autowired
    private TaskService taskService;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private BookingTestData data;
    private Long couple;
    private Long vendor;
    private Long pkg;
    private Long task;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new BookingTestData(jdbc);
        couple = data.coupleWithDate(IN_A_YEAR);
        vendor = data.vendor("PHOTOGRAPHER");
        pkg = data.publishedPackage(vendor);
        task = data.task(couple, "PHOTOGRAPHER");
    }

    @AfterEach
    void cleanUp() {
        data.cleanUp();
    }

    // ---- request ----

    @Test
    void requestSavesThePendingBookingWithItsCopiesAndMovesTheTask() {
        BookingResponse response = service.request(couple, task, pkg);

        assertThat(response.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(response.taskId()).isEqualTo(task);
        assertThat(response.packageId()).isEqualTo(pkg);
        assertThat(response.vendorId()).isEqualTo(vendor);
        assertThat(response.packageName()).isEqualTo("Gold Album");
        assertThat(response.packageDescription()).isEqualTo("Two photographers and an album");
        assertThat(response.price()).isEqualByComparingTo(PRICE);
        assertThat(response.bookingFeePercent()).isEqualTo(15);
        assertThat(response.bookingFee()).isEqualByComparingTo("22500.00");
        assertThat(response.vendorBusinessName()).isEqualTo("Booking Test Studio");
        assertThat(response.categoryCode()).isEqualTo("PHOTOGRAPHER");
        assertThat(response.weddingDate()).isEqualTo(IN_A_YEAR);
        assertThat(response.cancelledBy()).isNull();
        assertThat(response.requestedAt()).isNotNull();
        assertThat(response.respondedAt()).isNull();

        Map<String, Object> booking = data.bookingRow(response.id());
        assertThat(booking.get("status")).isEqualTo("PENDING");
        assertThat(booking.get("couple_user_id")).isEqualTo(couple);

        Map<String, Object> taskRow = data.taskRow(task);
        assertThat(taskRow.get("status")).isEqualTo("AWAITING_VENDOR");
        assertThat(taskRow.get("selected_vendor_package_id")).isEqualTo(pkg);
        assertThat((BigDecimal) taskRow.get("selected_price")).isEqualByComparingTo(PRICE);
    }

    @Test
    void weddingTodayIsStillAllowed() {
        data.setWeddingDate(couple, LocalDate.now(WeddingDetailsService.SRI_LANKA));

        assertThat(service.request(couple, task, pkg).status()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void laterPackageEditsDontChangeTheCopy() {
        Long id = service.request(couple, task, pkg).id();

        jdbc.update("UPDATE vendor_package SET name = 'Renamed', price = 999999, advance_percent = 20 WHERE id = ?",
                pkg);

        BookingResponse booking = service.get(couple, id);
        assertThat(booking.packageName()).isEqualTo("Gold Album");
        assertThat(booking.price()).isEqualByComparingTo(PRICE);
        assertThat(booking.bookingFeePercent()).isEqualTo(15);
        assertThat(booking.bookingFee()).isEqualByComparingTo("22500.00");
    }

    @Test
    void noWeddingDetailsIsRefused() {
        Long noDate = data.couple();
        Long theirTask = data.task(noDate, "PHOTOGRAPHER");

        assertRefused(() -> service.request(noDate, theirTask, pkg), BookingErrorCodes.WEDDING_DATE_REQUIRED);
        assertNothingSaved(noDate, theirTask);
    }

    @Test
    void weddingDetailsWithoutADateAreRefused() {
        data.setWeddingDate(couple, null);

        assertRefused(() -> service.request(couple, task, pkg), BookingErrorCodes.WEDDING_DATE_REQUIRED);
        assertNothingSaved(couple, task);
    }

    @Test
    void passedWeddingDateIsRefused() {
        data.setWeddingDate(couple, LocalDate.now(WeddingDetailsService.SRI_LANKA).minusDays(1));

        assertRefused(() -> service.request(couple, task, pkg), BookingErrorCodes.WEDDING_DATE_PASSED);
        assertNothingSaved(couple, task);
    }

    @Test
    void anotherCouplesTaskIsNotFound() {
        Long other = data.coupleWithDate(IN_A_YEAR);

        assertThatThrownBy(() -> service.request(other, task, pkg))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Task not found");
        assertNothingSaved(couple, task);
    }

    // Navodya's validator runs inside the request; one rule is enough to show it
    @Test
    void unpublishedPackageIsRefusedByTheTaskRules() {
        jdbc.update("UPDATE vendor_package SET status = 'UNPUBLISHED' WHERE id = ?", pkg);

        assertRefused(() -> service.request(couple, task, pkg), TaskErrorCodes.PACKAGE_NOT_AVAILABLE);
        assertNothingSaved(couple, task);
    }

    @Test
    void taskWithARequestCantTakeAnotherOne() {
        service.request(couple, task, pkg);
        Long otherPackage = data.publishedPackage(vendor);

        assertRefused(() -> service.request(couple, task, otherPackage), TaskErrorCodes.TASK_PACKAGE_CHANGE_NOT_ALLOWED);
        assertThat(data.bookingCount(couple)).isEqualTo(1);
        assertThat(data.taskRow(task).get("selected_vendor_package_id")).isEqualTo(pkg);
    }

    // The package was already saved on the second task before the check, so this proves the rollback
    @Test
    void samePackageOnASecondTaskIs409AndTheSecondTaskIsUnchanged() {
        service.request(couple, task, pkg);
        Long secondTask = data.task(couple, "PHOTOGRAPHER");

        assertThatThrownBy(() -> service.request(couple, secondTask, pkg))
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        e -> assertThat(e.getCode()).isEqualTo(BookingErrorCodes.PACKAGE_ALREADY_ON_TASK));
        assertThat(data.bookingCount(couple)).isEqualTo(1);
        Map<String, Object> second = data.taskRow(secondTask);
        assertThat(second.get("status")).isEqualTo("NO_VENDOR");
        assertThat(second.get("selected_vendor_package_id")).isNull();
        assertThat(second.get("selected_price")).isNull();
    }

    @Test
    void samePackageIsFineAgainAfterTheOldRequestWasCancelled() {
        Long first = service.request(couple, task, pkg).id();
        service.cancel(couple, first);

        BookingResponse again = service.request(couple, task, pkg);

        assertThat(again.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(data.bookingCount(couple)).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource({ "150000.00, 15, 22500.00", "99999.99, 15, 15000.00", "123456.78, 10, 12345.68",
            "100.01, 20, 20.00" })
    void bookingFeeIsRoundedHalfUpTo2Decimals(String price, int percent, String fee) {
        assertThat(CoupleBookingService.bookingFee(new BigDecimal(price), percent)).isEqualByComparingTo(fee);
        assertThat(CoupleBookingService.bookingFee(new BigDecimal(price), percent).scale()).isEqualTo(2);
    }

    // ---- cancel ----

    @Test
    void cancelOfAPendingRequestFreesTheTask() {
        Long id = service.request(couple, task, pkg).id();

        BookingResponse cancelled = service.cancel(couple, id);

        assertThat(cancelled.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.cancelledBy()).isEqualTo(BookingParty.COUPLE);
        assertThat(cancelled.cancelledAt()).isNotNull();
        assertThat(data.bookingRow(id).get("status")).isEqualTo("CANCELLED");
        assertThat(data.bookingRow(id).get("cancelled_by")).isEqualTo("COUPLE");
        Map<String, Object> taskRow = data.taskRow(task);
        assertThat(taskRow.get("status")).isEqualTo("NO_VENDOR");
        assertThat(taskRow.get("selected_vendor_package_id")).isNull();
        assertThat(taskRow.get("selected_price")).isNull();
    }

    @Test
    void cancelOfAnAcceptedRequestFreesTheTask() {
        Long id = service.request(couple, task, pkg).id();
        accept(id);

        assertThat(service.cancel(couple, id).status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(data.taskRow(task).get("status")).isEqualTo("NO_VENDOR");
    }

    @Test
    void secondCancelIs409() {
        Long id = service.request(couple, task, pkg).id();
        service.cancel(couple, id);

        assertCancelRefused(id);
    }

    @ParameterizedTest
    @ValueSource(strings = { "REJECTED", "COMPLETED", "CONFIRMED" })
    void cancelIsRefusedForOtherStatuses(String status) {
        Long id = service.request(couple, task, pkg).id();
        jdbc.update("UPDATE booking SET status = ? WHERE id = ?", status, id);

        assertCancelRefused(id);
        assertThat(data.bookingRow(id).get("status")).isEqualTo(status);
    }

    @Test
    void anotherCouplesBookingIsNotFoundAndUnchanged() {
        Long id = service.request(couple, task, pkg).id();
        Long other = data.couple();

        assertThatThrownBy(() -> service.cancel(other, id))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Booking not found");
        assertThatThrownBy(() -> service.get(other, id)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(service.list(other)).isEmpty();
        assertThat(data.bookingRow(id).get("status")).isEqualTo("PENDING");
    }

    @Test
    void cancelStillWorksWhenTheTaskIsGone() {
        Long id = service.request(couple, task, pkg).id();
        jdbc.update("UPDATE booking SET task_id = NULL WHERE id = ?", id);

        BookingResponse cancelled = service.cancel(couple, id);

        assertThat(cancelled.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.taskId()).isNull();
    }

    // ---- task delete while a request is open (LP) ----

    @Test
    void taskWithAPendingBookingCantBeDeleted() {
        service.request(couple, task, pkg);

        assertDeleteRefused();
    }

    @Test
    void taskWithAnAcceptedBookingCantBeDeleted() {
        Long id = service.request(couple, task, pkg).id();
        accept(id);

        assertDeleteRefused();
    }

    @Test
    void afterCancelTheTaskCanBeDeletedAndTheBookingStays() {
        Long id = service.request(couple, task, pkg).id();
        service.cancel(couple, id);

        taskService.delete(couple, task);

        assertThat(data.taskCount(task)).isZero();
        assertThat(data.bookingRow(id).get("task_id")).isNull();
        assertThat(data.bookingRow(id).get("status")).isEqualTo("CANCELLED");
    }

    // ---- read ----

    @Test
    void listIsNewestFirst() {
        Long first = service.request(couple, task, pkg).id();
        Long secondTask = data.task(couple, "PHOTOGRAPHER");
        Long second = service.request(couple, secondTask, data.publishedPackage(vendor)).id();

        assertThat(service.list(couple)).extracting(BookingResponse::id).containsExactly(second, first);
        assertThat(service.get(couple, first).taskId()).isEqualTo(task);
    }

    // ---- helpers ----

    // What the vendor's accept will do in step 4: booking ACCEPTED, task AWAITING_PAYMENT
    private void accept(Long bookingId) {
        jdbc.update("UPDATE booking SET status = 'ACCEPTED', responded_at = now(6) WHERE id = ?", bookingId);
        taskService.markAwaitingPayment(couple, task, pkg);
    }

    private void assertDeleteRefused() {
        assertThatThrownBy(() -> taskService.delete(couple, task))
                .isInstanceOfSatisfying(BadRequestException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(TaskErrorCodes.TASK_DELETE_NOT_ALLOWED);
                    assertThat(e.getMessage()).isEqualTo("Cancel the booking request first.");
                });
        assertThat(data.taskCount(task)).isEqualTo(1);
    }

    private void assertCancelRefused(Long bookingId) {
        assertThatThrownBy(() -> service.cancel(couple, bookingId))
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        e -> assertThat(e.getCode()).isEqualTo(BookingErrorCodes.BOOKING_STATUS_CHANGE_NOT_ALLOWED));
    }

    private static void assertRefused(Runnable call, String code) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(BadRequestException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    private void assertNothingSaved(Long coupleId, Long taskId) {
        assertThat(data.bookingCount(coupleId)).isZero();
        Map<String, Object> taskRow = data.taskRow(taskId);
        assertThat(taskRow.get("status")).isEqualTo("NO_VENDOR");
        assertThat(taskRow.get("selected_vendor_package_id")).isNull();
    }
}
