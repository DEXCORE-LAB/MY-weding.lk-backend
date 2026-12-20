package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;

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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.response.UserResponse;

import jakarta.persistence.EntityManager;

// createCouple against a throwaway MySQL with all migrations (skipped if Docker isn't running).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, UserService.class, UserServiceCreateCoupleDbTest.FastPasswords.class })
@Testcontainers(disabledWithoutDocker = true)
class UserServiceCreateCoupleDbTest {

    private static final Instant ACCEPTED = Instant.parse("2026-12-20T05:30:00Z");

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
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Test
    void savesNamesPhoneTermsAndTheCombinedFullName() {
        UserResponse user = userService.createCouple("Nimali.Kasun@Example.com", "Secret123",
                "  Nimali ", " Kasun  ", "+94771234567", ACCEPTED);
        entityManager.clear();

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT email, role, full_name, bride_name, groom_name, phone, terms_accepted_at,
                       email_verified, vendor_status
                FROM users WHERE id = ?
                """, user.id());
        assertThat(row.get("email")).isEqualTo("nimali.kasun@example.com");
        assertThat(row.get("role")).isEqualTo("COUPLE");
        assertThat(row.get("full_name")).isEqualTo("Nimali & Kasun");
        assertThat(row.get("bride_name")).isEqualTo("Nimali");
        assertThat(row.get("groom_name")).isEqualTo("Kasun");
        assertThat(row.get("phone")).isEqualTo("+94771234567");
        assertThat(row.get("terms_accepted_at")).isNotNull();
        assertThat(row.get("email_verified")).isEqualTo(false);
        assertThat(row.get("vendor_status")).isNull();
    }

    @Test
    void responseCarriesTheCoupleNames() {
        UserResponse user = userService.createCouple("couple@example.com", "Secret123",
                "Nimali", "Kasun", "+94771234567", ACCEPTED);

        assertThat(user.role()).isEqualTo(Role.COUPLE);
        assertThat(user.fullName()).isEqualTo("Nimali & Kasun");
        assertThat(user.brideName()).isEqualTo("Nimali");
        assertThat(user.groomName()).isEqualTo("Kasun");
        assertThat(user.phone()).isEqualTo("+94771234567");
        assertThat(user.vendorStatus()).isNull();
    }

    @Test
    void takenEmailGivesTheSame409AsBefore() {
        userService.createUser("taken@example.com", "Secret123", "Saman Studio", null, Role.VENDOR);

        assertThatThrownBy(() -> userService.createCouple("TAKEN@example.com", "Secret123",
                "Nimali", "Kasun", "+94771234567", ACCEPTED))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessage(UserService.EMAIL_ALREADY_REGISTERED);
    }

    @Test
    void usersMadeWithCreateUserHaveNoCoupleNames() {
        UserResponse couple = userService.createUser("old.couple@example.com", "Secret123",
                "Old Couple", null, Role.COUPLE);
        UserResponse vendor = userService.createUser("vendor@example.com", "Secret123",
                "Saman Studio", null, Role.VENDOR);

        assertThat(couple.brideName()).isNull();
        assertThat(couple.groomName()).isNull();
        assertThat(vendor.brideName()).isNull();
        assertThat(vendor.groomName()).isNull();
    }
}
