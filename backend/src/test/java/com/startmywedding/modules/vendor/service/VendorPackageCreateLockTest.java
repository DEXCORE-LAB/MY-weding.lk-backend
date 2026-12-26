package com.startmywedding.modules.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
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
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.booking.service.BookingCouplesAdapter;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.request.PackageCreateRequest;
import com.startmywedding.modules.vendor.dto.response.VendorPackageResponse;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.service.adapter.FreePlanPackageLimit;

// Two creates at the same moment for a vendor with 2 public packages: the vendor row lock makes the second
// one wait for the first to commit, so it sees 3 and gets 400. No test transaction: every call really commits.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(ValidationAutoConfiguration.class)
@Import({ JpaConfig.class, VendorPackageService.class, PackageAttributeValidator.class, FreePlanPackageLimit.class,
        UserService.class, BookingCouplesAdapter.class, VendorPackageCreateLockTest.Beans.class })
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class VendorPackageCreateLockTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class Beans {
        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Autowired
    private VendorPackageService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Long userId;
    private Long vendorId;
    private final CountDownLatch releaseFirst = new CountDownLatch(1);
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @BeforeEach
    void setUp() {
        userId = insert("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@lock-test.local'), 'hash', 'VENDOR', 'Lock Test', now(6), now(6))
                """);
        vendorId = insert("""
                insert into vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                select %d, id, 'Lock Test Vendor', 'COLOMBO', 'APPROVED', now(6), now(6)
                from vendor_category where code = 'PHOTOGRAPHER'
                """.formatted(userId));
        for (int i = 0; i < 2; i++) {
            jdbc.update("""
                    insert into vendor_package (vendor_id, name, price, advance_percent, visibility, status,
                                                locked, display_order, created_at, updated_at)
                    values (?, 'Existing', 50000, 15, 'PUBLIC', 'PUBLISHED', false, ?, now(6), now(6))
                    """, vendorId, i);
        }
    }

    @AfterEach
    void cleanUp() {
        releaseFirst.countDown();
        pool.shutdownNow();
        jdbc.update("""
                delete v from package_attribute_value v join vendor_package p on p.id = v.package_id
                where p.vendor_id = ?
                """, vendorId);
        jdbc.update("delete from vendor_package where vendor_id = ?", vendorId);
        jdbc.update("delete from vendor where id = ?", vendorId);
        jdbc.update("delete from users where id = ?", userId);
    }

    @Test
    void secondCreateWaitsForTheFirstAndThenHitsTheLimit() throws Exception {
        CountDownLatch firstCreated = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // First create runs inside a transaction we keep open, so its vendor row lock stays held
        Future<VendorPackageResponse> first = pool.submit(() -> transaction.execute(status -> {
            VendorPackageResponse created = service.create(userId, request("First"));
            firstCreated.countDown();
            awaitQuietly(releaseFirst);
            return created;
        }));
        assertThat(firstCreated.await(30, TimeUnit.SECONDS)).isTrue();

        Future<VendorPackageResponse> second = pool.submit(() -> service.create(userId, request("Second")));

        // Still blocked on the lock, not finished and not failed
        Thread.sleep(1500);
        assertThat(second.isDone()).isFalse();

        releaseFirst.countDown();
        assertThat(first.get(30, TimeUnit.SECONDS).status()).isEqualTo(PackageStatus.DRAFT);
        ExecutionException ex = catchThrowableOfType(ExecutionException.class, () -> second.get(30, TimeUnit.SECONDS));
        assertThat(ex.getCause()).isInstanceOf(BadRequestException.class);
        assertThat(((BadRequestException) ex.getCause()).getCode()).isEqualTo(PackageErrorCodes.PACKAGE_LIMIT_REACHED);

        Integer publicPackages = jdbc.queryForObject("""
                select count(*) from vendor_package
                where vendor_id = ? and visibility = 'PUBLIC' and deleted_at is null
                """, Integer.class, vendorId);
        assertThat(publicPackages).isEqualTo(3);
    }

    private static PackageCreateRequest request(String name) {
        return new PackageCreateRequest(name, null, new BigDecimal("60000"), 15, PackageVisibility.PUBLIC, null,
                Map.of("coverage_hours", "8"));
    }

    private Long insert(String sql) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
