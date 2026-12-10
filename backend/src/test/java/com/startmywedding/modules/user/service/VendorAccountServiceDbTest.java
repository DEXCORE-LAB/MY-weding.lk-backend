package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.exception.InvalidVendorStatusTransitionException;

import jakarta.persistence.EntityManager;

// Vendor statuses against a throwaway MySQL with all migrations (skipped if Docker isn't running).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, UserService.class, VendorAccountService.class, VendorAccountServiceDbTest.FastPasswords.class })
@Testcontainers(disabledWithoutDocker = true)
class VendorAccountServiceDbTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class FastPasswords {
        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Autowired
    private UserService userService;

    @Autowired
    private VendorAccountService vendorAccountService;

    @Autowired
    private EntityManager entityManager;

    @Test
    void newVendorStartsWithEmailNotVerifiedAndCoupleHasNoStatus() {
        Long vendorId = create("vendor@example.com", Role.VENDOR);
        Long coupleId = create("couple@example.com", Role.COUPLE);

        assertThat(statusColumn(vendorId)).isEqualTo("EMAIL_NOT_VERIFIED");
        assertThat(statusColumn(coupleId)).isNull();
    }

    @Test
    void vendorWalksAllTheWayToApproved() {
        Long id = create("vendor@example.com", Role.VENDOR);

        userService.markEmailVerified(id);
        clear();
        assertThat(statusColumn(id)).isEqualTo("APPLICATION_NOT_SUBMITTED");

        vendorAccountService.submitApplication(id);
        clear();
        assertThat(statusColumn(id)).isEqualTo("PENDING_REVIEW");

        vendorAccountService.approve(id);
        clear();
        assertThat(vendorAccountService.getStatus(id)).contains(VendorAccountStatus.APPROVED);
    }

    @Test
    void refusedMoveLeavesTheDatabaseUnchanged() {
        Long id = create("vendor@example.com", Role.VENDOR);

        assertThatThrownBy(() -> vendorAccountService.approve(id))
                .isInstanceOf(InvalidVendorStatusTransitionException.class);
        clear();

        assertThat(statusColumn(id)).isEqualTo("EMAIL_NOT_VERIFIED");
    }

    @Test
    void rejectedVendorReappliesAndCanVerifyAgain() {
        Long id = create("vendor@example.com", Role.VENDOR);
        userService.markEmailVerified(id);
        vendorAccountService.submitApplication(id);
        vendorAccountService.reject(id);
        clear();

        userService.restartVendorRegistration(id, "NewPassword1", "New Name", null);
        clear();

        assertThat(statusColumn(id)).isEqualTo("EMAIL_NOT_VERIFIED");
        assertThat(userService.getById(id).emailVerified()).isFalse();
        assertThat(userService.getById(id).fullName()).isEqualTo("New Name");

        // The new code's verify works again, because email_verified was reset
        assertThat(userService.markEmailVerified(id)).isTrue();
        clear();
        assertThat(statusColumn(id)).isEqualTo("APPLICATION_NOT_SUBMITTED");
    }

    @Test
    void databaseRefusesAVendorStatusOnACouple() {
        Long coupleId = create("couple@example.com", Role.COUPLE);

        assertThatThrownBy(() -> entityManager
                .createNativeQuery("UPDATE users SET vendor_status = 'APPROVED' WHERE id = ?1")
                .setParameter(1, coupleId)
                .executeUpdate())
                .rootCause()
                .hasMessageContaining("ck_users_vendor_status_only_vendors");
    }

    private Long create(String email, Role role) {
        Long id = userService.createUser(email, "Password123", "Test User", null, role).id();
        clear();
        return id;
    }

    // Read straight from the table, not through the entity
    private String statusColumn(Long id) {
        return (String) entityManager.createNativeQuery("SELECT vendor_status FROM users WHERE id = ?1")
                .setParameter(1, id)
                .getSingleResult();
    }

    private void clear() {
        entityManager.flush();
        entityManager.clear();
    }
}
