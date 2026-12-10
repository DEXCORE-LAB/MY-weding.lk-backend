package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.service.EmailVerificationService.VerifyResult;
import com.startmywedding.modules.user.service.UserService;

/**
 * The transaction trap (SMW-89): a wrong try must stay counted even though the caller answers 400.
 * Real service, real transactions, real MySQL (skipped if Docker isn't running).
 * NOT_SUPPORTED: @DataJpaTest would otherwise wrap each test in one transaction and hide the trap.
 * Every read below goes through JdbcTemplate, so it only sees what was really committed.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, EmailVerificationService.class, EmailVerificationServiceDbTest.Config.class })
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class EmailVerificationServiceDbTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class Config {
        @Bean
        AuthProperties authProperties() {
            return new AuthProperties(Duration.ofDays(7), false, Duration.ofMinutes(30), Duration.ofMinutes(10), 5,
                    Duration.ofSeconds(60), EmailVerificationServiceTest.TEST_CODE_SECRET,
                    Duration.ofMinutes(60));
        }
    }

    @Autowired
    private EmailVerificationService service;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    // Only checked for calls; the users table is read directly
    @MockitoBean
    private UserService userService;

    private JdbcTemplate jdbc;
    private Long userId;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        // Nothing is rolled back between tests here, so every test gets its own user
        String email = "db-test-" + UUID.randomUUID() + "@example.com";
        jdbc.update("""
                INSERT INTO users (email, password_hash, role, full_name, status, email_verified, created_at, updated_at)
                VALUES (?, 'hash', 'COUPLE', 'Test User', 'ACTIVE', FALSE, NOW(6), NOW(6))
                """, email);
        userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    @Test
    void wrongTryIsReallySaved() {
        String code = service.createCode(userId);

        assertThat(service.verify(userId, wrongCode(code))).isEqualTo(VerifyResult.INVALID);

        assertThat(committedAttempts()).isEqualTo(1);
    }

    @Test
    void fiveWrongTriesLockTheCodeEvenForTheRightOne() {
        String code = service.createCode(userId);

        for (int i = 1; i <= 4; i++) {
            assertThat(service.verify(userId, wrongCode(code))).isEqualTo(VerifyResult.INVALID);
        }
        // 5th wrong try already says locked
        assertThat(service.verify(userId, wrongCode(code))).isEqualTo(VerifyResult.LOCKED);
        assertThat(committedAttempts()).isEqualTo(5);

        // Only possible because all 5 counts were committed
        assertThat(service.verify(userId, code)).isEqualTo(VerifyResult.LOCKED);
        assertThat(committedAttempts()).isEqualTo(5);
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void rightCodeIsUsedOnceAndVerifiesTheUser() {
        String code = service.createCode(userId);

        assertThat(service.verify(userId, code)).isEqualTo(VerifyResult.VERIFIED);

        verify(userService).markEmailVerified(userId);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM email_verification_token WHERE user_id = ? AND used_at IS NOT NULL",
                Integer.class, userId)).isEqualTo(1);
        // Same code again: no open code left
        assertThat(service.verify(userId, code)).isEqualTo(VerifyResult.INVALID);
    }

    @Test
    void aNewCodeMakesTheOldOneUnusable() {
        String first = service.createCode(userId);
        String second;
        // 1 in a million both codes are equal; then the test would prove nothing
        do {
            second = service.createCode(userId);
        } while (second.equals(first));

        assertThat(service.verify(userId, first)).isEqualTo(VerifyResult.INVALID);
        assertThat(service.verify(userId, second)).isEqualTo(VerifyResult.VERIFIED);
    }

    @Test
    void newCodeStartsTheResendCooldown() {
        assertThat(service.secondsUntilResendAllowed(userId)).isZero();

        service.createCode(userId);

        assertThat(service.secondsUntilResendAllowed(userId)).isBetween(55L, 60L);
    }

    @Test
    void theTrapAnExceptionInTheSameTransactionUndoesTheCount() {
        // Why AuthService must NOT be @Transactional around verify(): the 400 would roll the count back
        String code = service.createCode(userId);
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> outer.executeWithoutResult(status -> {
            service.verify(userId, wrongCode(code));
            throw new BadRequestException("Invalid or expired code");
        })).isInstanceOf(BadRequestException.class);

        assertThat(committedAttempts()).isZero();
    }

    private int committedAttempts() {
        return jdbc.queryForObject("""
                SELECT attempts FROM email_verification_token
                WHERE user_id = ? ORDER BY id DESC LIMIT 1
                """, Integer.class, userId);
    }

    // Any code except the right one
    private static String wrongCode(String code) {
        return code.equals("000000") ? "000001" : "000000";
    }
}
