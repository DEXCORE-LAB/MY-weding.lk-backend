package com.startmywedding.modules.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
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
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.booking.dto.response.BookingResponse;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.task.service.TaskErrorCodes;
import com.startmywedding.modules.task.service.TaskService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// LP: two requests on the same task at the same moment (different packages). The second one must wait for
// the first to commit and then be refused, so the task never gets two active bookings.
// No test transaction: every call really commits.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, CoupleBookingService.class, TaskService.class, VendorQueryService.class,
        PackageLookupService.class, WeddingDetailsService.class, BookingRequestLockTest.TaskRules.class })
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BookingRequestLockTest {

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
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private BookingTestData data;
    private Long couple;
    private Long task;
    private Long firstPackage;
    private Long secondPackage;
    private final CountDownLatch releaseFirst = new CountDownLatch(1);
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new BookingTestData(jdbc);
        couple = data.coupleWithDate(LocalDate.now(WeddingDetailsService.SRI_LANKA).plusYears(1));
        Long vendor = data.vendor("PHOTOGRAPHER");
        firstPackage = data.publishedPackage(vendor);
        secondPackage = data.publishedPackage(vendor);
        task = data.task(couple, "PHOTOGRAPHER");
    }

    @AfterEach
    void cleanUp() {
        releaseFirst.countDown();
        pool.shutdownNow();
        data.cleanUp();
    }

    @Test
    void secondRequestOnTheSameTaskWaitsAndIsThenRefused() throws Exception {
        CountDownLatch firstSent = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // First request inside a transaction we keep open, so its rows stay uncommitted and locked
        Future<BookingResponse> first = pool.submit(() -> transaction.execute(status -> {
            BookingResponse sent = service.request(couple, task, firstPackage);
            firstSent.countDown();
            awaitQuietly(releaseFirst);
            return sent;
        }));
        assertThat(firstSent.await(30, TimeUnit.SECONDS)).isTrue();

        Future<BookingResponse> second = pool.submit(() -> service.request(couple, task, secondPackage));

        // Still waiting for the first one, not finished and not failed
        Thread.sleep(1500);
        assertThat(second.isDone()).isFalse();

        releaseFirst.countDown();
        assertThat(first.get(30, TimeUnit.SECONDS).status()).isEqualTo(BookingStatus.PENDING);
        ExecutionException ex = catchThrowableOfType(ExecutionException.class, () -> second.get(30, TimeUnit.SECONDS));
        assertThat(ex.getCause()).isInstanceOf(BadRequestException.class);
        assertThat(((BadRequestException) ex.getCause()).getCode())
                .isEqualTo(TaskErrorCodes.TASK_PACKAGE_CHANGE_NOT_ALLOWED);

        // One booking, and the task still has the first package
        assertThat(data.bookingCount(couple)).isEqualTo(1);
        assertThat(data.taskRow(task).get("status")).isEqualTo("AWAITING_VENDOR");
        assertThat(data.taskRow(task).get("selected_vendor_package_id")).isEqualTo(firstPackage);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
