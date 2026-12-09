package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;

/**
 * The SMW-96 contract on a real MySQL (skipped if Docker isn't running): submit uses the token and
 * moves the vendor, and a failure in the caller's transaction undoes both.
 * NOT_SUPPORTED so each service call really commits; reads go through JdbcTemplate.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, UserService.class, VendorAccountService.class, VendorApplicationTokenService.class,
        VendorApplicationService.class, VendorApplicationFlowDbTest.Config.class })
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class VendorApplicationFlowDbTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class Config {
        @Bean
        AuthProperties authProperties() {
            return new AuthProperties(Duration.ofDays(7), false, Duration.ofMinutes(30), Duration.ofMinutes(10), 5,
                    Duration.ofSeconds(60), EmailVerificationServiceTest.TEST_CODE_SECRET, Duration.ofMinutes(60));
        }

        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Autowired
    private UserService userService;

    @Autowired
    private VendorApplicationTokenService tokenService;

    @Autowired
    private VendorApplicationService applicationService;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private JdbcTemplate jdbc;
    private Long vendorId;
    private String token;

    // Nothing is rolled back between tests here, so every test gets its own verified vendor + token
    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        String email = "vendor-" + UUID.randomUUID() + "@example.com";
        vendorId = userService.createUser(email, "Password123", "Test Vendor", null, Role.VENDOR).id();
        userService.markEmailVerified(vendorId);
        token = tokenService.createToken(vendorId);
    }

    @Test
    void submitUsesTheTokenAndMovesTheVendorToReview() {
        assertThat(applicationService.requireApplicant(token)).isEqualTo(vendorId);

        assertThat(applicationService.submitApplication(token)).isEqualTo(vendorId);

        assertThat(vendorStatus()).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM vendor_application_token WHERE user_id = ? AND used_at IS NULL",
                Integer.class, vendorId)).isZero();
        // Second try with the same token
        assertThatThrownBy(() -> applicationService.submitApplication(token))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void failureInTheCallersTransactionUndoesTheSubmit() {
        TransactionTemplate callersTransaction = new TransactionTemplate(transactionManager);

        // Like Sadani's method: submit first, then saving the application fails
        assertThatThrownBy(() -> callersTransaction.executeWithoutResult(status -> {
            applicationService.submitApplication(token);
            throw new IllegalStateException("saving the vendor row failed");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(vendorStatus()).isEqualTo("APPLICATION_NOT_SUBMITTED");
        // The vendor can simply try again with the same token
        assertThat(applicationService.submitApplication(token)).isEqualTo(vendorId);
        assertThat(vendorStatus()).isEqualTo("PENDING_REVIEW");
    }

    @Test
    void storedHashIsNotTheToken() {
        String stored = jdbc.queryForObject("SELECT token_hash FROM vendor_application_token WHERE user_id = ?",
                String.class, vendorId);

        assertThat(stored).hasSize(64).isNotEqualTo(token);
    }

    @Test
    void reapplyClosesTheOpenToken() {
        userService.restartVendorRegistration(vendorId, "NewPassword1", "Test Vendor", null);
        tokenService.closeAll(vendorId);

        assertThatThrownBy(() -> applicationService.requireApplicant(token))
                .isInstanceOf(UnauthorizedException.class);
    }

    private String vendorStatus() {
        return jdbc.queryForObject("SELECT vendor_status FROM users WHERE id = ?", String.class, vendorId);
    }
}
