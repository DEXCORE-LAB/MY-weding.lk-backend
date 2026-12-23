package com.startmywedding.modules.booking.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.modules.booking.dto.response.BookingResponse;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.booking.service.BookingErrorCodes;
import com.startmywedding.modules.booking.service.BookingTestData;
import com.startmywedding.modules.booking.service.CoupleBookingService;
import com.startmywedding.modules.booking.service.VendorBookingService;
import com.startmywedding.modules.task.dto.request.WeddingDetailsRequest;
import com.startmywedding.modules.task.service.TaskService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// LP's wedding date rules through the real WeddingDetailsService.save, with real bookings on a real MySQL.
// No test transaction: every call commits, so "not saved" really means rolled back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, WeddingDateChangeListener.class, CoupleBookingService.class, VendorBookingService.class,
        TaskService.class, VendorQueryService.class, PackageLookupService.class, WeddingDetailsService.class,
        UserService.class, WeddingDateChangeTest.Beans.class })
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WeddingDateChangeTest {

    private static final LocalDate TODAY = LocalDate.now(WeddingDetailsService.SRI_LANKA);
    private static final LocalDate OLD_DATE = TODAY.plusYears(1);
    private static final LocalDate NEW_DATE = TODAY.plusYears(1).plusMonths(2);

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
    private WeddingDetailsService weddingDetailsService;

    @Autowired
    private CoupleBookingService coupleService;

    @Autowired
    private VendorBookingService vendorService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private BookingTestData data;
    private Long couple;
    private Long vendor;
    private Long vendorUser;
    private Long pkg;
    private Long task;
    private final CountDownLatch releaseFirst = new CountDownLatch(1);
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new BookingTestData(jdbc);
        couple = data.coupleWithDate(OLD_DATE);
        vendor = data.vendor("PHOTOGRAPHER");
        vendorUser = data.vendorUserId(vendor);
        pkg = data.publishedPackage(vendor);
        task = data.task(couple, "PHOTOGRAPHER");
    }

    @AfterEach
    void cleanUp() {
        releaseFirst.countDown();
        pool.shutdownNow();
        data.cleanUp();
    }

    // ---- new date ----

    @Test
    void newDateMovesPendingAndSendsAcceptedBackToPending() {
        Long pending = request(task, pkg);
        Long accepted = request(data.task(couple, "PHOTOGRAPHER"), data.publishedPackage(vendor));
        vendorService.accept(vendorUser, accepted);
        Long acceptedTask = (Long) data.bookingRow(accepted).get("task_id");

        saveDate(NEW_DATE);

        assertThat(weddingDate(pending)).isEqualTo(NEW_DATE);
        assertThat(data.bookingRow(pending).get("status")).isEqualTo("PENDING");
        Map<String, Object> wasAccepted = data.bookingRow(accepted);
        assertThat(wasAccepted.get("status")).isEqualTo("PENDING");
        assertThat(wasAccepted.get("responded_at")).isNull();
        assertThat(weddingDate(accepted)).isEqualTo(NEW_DATE);
        assertThat(data.taskRow(acceptedTask).get("status")).isEqualTo("AWAITING_VENDOR");
        assertThat(data.taskRow(acceptedTask).get("selected_vendor_package_id")).isNotNull();
        assertThat(data.taskRow(task).get("status")).isEqualTo("AWAITING_VENDOR");
    }

    @Test
    void finishedBookingsKeepTheirDate() {
        Long rejected = request(task, pkg);
        vendorService.reject(vendorUser, rejected);
        Long cancelled = request(task, pkg);
        coupleService.cancel(couple, cancelled);

        saveDate(NEW_DATE);

        assertThat(weddingDate(rejected)).isEqualTo(OLD_DATE);
        assertThat(weddingDate(cancelled)).isEqualTo(OLD_DATE);
    }

    @Test
    void venueOnlyChangeLeavesAcceptedBookingsAlone() {
        Long id = request(task, pkg);
        vendorService.accept(vendorUser, id);

        weddingDetailsService.save(couple, new WeddingDetailsRequest(OLD_DATE, "Cinnamon Grand", "COLOMBO"));

        assertThat(data.bookingRow(id).get("status")).isEqualTo("ACCEPTED");
        assertThat(data.taskRow(task).get("status")).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void vendorCanAcceptAgainAfterTheDateChange() {
        Long id = request(task, pkg);
        vendorService.accept(vendorUser, id);
        saveDate(NEW_DATE);

        assertThat(vendorService.accept(vendorUser, id).weddingDate()).isEqualTo(NEW_DATE);
        assertThat(data.taskRow(task).get("status")).isEqualTo("AWAITING_PAYMENT");
    }

    // ---- clearing the date (LP Q2) ----

    @Test
    void clearingTheDateWithAPendingRequestIs409AndNothingIsSaved() {
        Long id = request(task, pkg);
        weddingDetailsService.save(couple, new WeddingDetailsRequest(OLD_DATE, "Old venue", null));

        assertThatThrownBy(() -> weddingDetailsService.save(couple, new WeddingDetailsRequest(null, "New venue", null)))
                .isInstanceOfSatisfying(DuplicateResourceException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(BookingErrorCodes.WEDDING_DATE_HAS_OPEN_REQUESTS);
                    assertThat(e.getMessage())
                            .isEqualTo("You have open booking requests. Cancel them before removing your wedding date.");
                });

        // The whole save was rolled back, venue included
        Map<String, Object> details = jdbc.queryForMap(
                "SELECT wedding_date, venue_name FROM wedding_details WHERE couple_user_id = ?", couple);
        assertThat(((Date) details.get("wedding_date")).toLocalDate()).isEqualTo(OLD_DATE);
        assertThat(details.get("venue_name")).isEqualTo("Old venue");
        assertThat(data.bookingRow(id).get("status")).isEqualTo("PENDING");
    }

    @Test
    void clearingTheDateWithAnAcceptedBookingIs409() {
        Long id = request(task, pkg);
        vendorService.accept(vendorUser, id);

        assertThatThrownBy(() -> saveDate(null))
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        e -> assertThat(e.getCode()).isEqualTo(BookingErrorCodes.WEDDING_DATE_HAS_OPEN_REQUESTS));
        assertThat(data.bookingRow(id).get("status")).isEqualTo("ACCEPTED");
        assertThat(data.taskRow(task).get("status")).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void clearingTheDateIsFineOnceTheRequestsAreFinished() {
        Long id = request(task, pkg);
        coupleService.cancel(couple, id);

        assertThat(saveDate(null)).isNull();
        assertThat(weddingDate(id)).isEqualTo(OLD_DATE);
    }

    @Test
    void anotherCouplesBookingsAreNotTouched() {
        Long theirs = request(task, pkg);
        Long other = data.coupleWithDate(OLD_DATE);
        weddingDetailsService.save(other, new WeddingDetailsRequest(NEW_DATE, null, null));

        assertThat(weddingDate(theirs)).isEqualTo(OLD_DATE);
    }

    // ---- a request and a date change at the same moment ----

    @Test
    void dateChangeWaitsForARequestAndThenMovesItToo() throws Exception {
        CountDownLatch firstSent = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // The request holds the wedding details row lock until we let it commit
        Future<BookingResponse> requestCall = pool.submit(() -> transaction.execute(status -> {
            BookingResponse sent = coupleService.request(couple, task, pkg);
            firstSent.countDown();
            awaitQuietly(releaseFirst);
            return sent;
        }));
        assertThat(firstSent.await(30, TimeUnit.SECONDS)).isTrue();

        Future<LocalDate> dateChange = pool.submit(() -> saveDate(NEW_DATE));

        Thread.sleep(1500);
        assertThat(dateChange.isDone()).isFalse();

        releaseFirst.countDown();
        Long id = requestCall.get(30, TimeUnit.SECONDS).id();
        assertThat(dateChange.get(30, TimeUnit.SECONDS)).isEqualTo(NEW_DATE);

        // The listener's locked read waited for the new booking, so it was moved too
        assertThat(weddingDate(id)).isEqualTo(NEW_DATE);
    }

    // The other way round: the wedding details row lock makes the request wait for a date change in progress
    @Test
    void requestWaitsForADateChangeInProgressAndUsesTheNewDate() throws Exception {
        CountDownLatch changing = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // A date change that hasn't committed yet: it holds the row lock, like save does
        Future<Integer> dateChange = pool.submit(() -> transaction.execute(status -> {
            int rows = jdbc.update("UPDATE wedding_details SET wedding_date = ? WHERE couple_user_id = ?", NEW_DATE,
                    couple);
            changing.countDown();
            awaitQuietly(releaseFirst);
            return rows;
        }));
        assertThat(changing.await(30, TimeUnit.SECONDS)).isTrue();

        Future<BookingResponse> requestCall = pool.submit(() -> coupleService.request(couple, task, pkg));

        Thread.sleep(1500);
        assertThat(requestCall.isDone()).isFalse();

        releaseFirst.countDown();
        assertThat(dateChange.get(30, TimeUnit.SECONDS)).isEqualTo(1);

        // Without the lock the request would have read the old date and kept it
        assertThat(requestCall.get(30, TimeUnit.SECONDS).weddingDate()).isEqualTo(NEW_DATE);
    }

    // ---- helpers ----

    private Long request(Long taskId, Long packageId) {
        return coupleService.request(couple, taskId, packageId).id();
    }

    private LocalDate saveDate(LocalDate date) {
        return weddingDetailsService.save(couple, new WeddingDetailsRequest(date, null, null)).weddingDate();
    }

    private LocalDate weddingDate(Long bookingId) {
        return ((Date) data.bookingRow(bookingId).get("wedding_date")).toLocalDate();
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
