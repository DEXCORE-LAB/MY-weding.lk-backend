package com.startmywedding.modules.user.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

// SMW-94 migration: old users keep working, names are couples only, "Bride & Groom" fits.
// Plain Flyway + JDBC, no Spring context (skipped if Docker isn't running).
@Testcontainers(disabledWithoutDocker = true)
class CoupleSignupMigrationTest {

    private static final String BEFORE_SMW94 = "202612131705";

    @Container
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    private JdbcTemplate jdbc;
    private DriverManagerDataSource dataSource;

    @BeforeEach
    void setUp() {
        dataSource = new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        // Fresh schema for each test
        flyway(null).clean();
        flyway(BEFORE_SMW94).migrate();
    }

    @Test
    void existingUsersKeepTheirDataAndGetNoNamesOrTerms() {
        long couple = user("couple@example.com", "COUPLE", "Old Couple");
        long admin = user("admin@example.com", "ADMIN", "Dev Admin");

        flyway(null).migrate();

        for (long id : new long[] { couple, admin }) {
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT bride_name, groom_name, terms_accepted_at FROM users WHERE id = ?", id);
            assertThat(row.values()).containsOnlyNulls();
        }
        assertThat(jdbc.queryForObject("SELECT full_name FROM users WHERE id = ?", String.class, couple))
                .isEqualTo("Old Couple");
    }

    @Test
    void coupleCanHaveTwoSixtyCharacterNamesAndTheLongFullName() {
        flyway(null).migrate();
        String bride = "B".repeat(60);
        String groom = "G".repeat(60);

        jdbc.update("""
                INSERT INTO users (email, password_hash, role, full_name, bride_name, groom_name,
                                   status, email_verified, terms_accepted_at, created_at, updated_at)
                VALUES ('couple@example.com', 'hash', 'COUPLE', ?, ?, ?, 'ACTIVE', FALSE, NOW(6), NOW(6), NOW(6))
                """, bride + " & " + groom, bride, groom);

        assertThat(jdbc.queryForObject("SELECT CHAR_LENGTH(full_name) FROM users", Integer.class)).isEqualTo(123);
    }

    @Test
    void vendorsAndAdminsCannotHaveCoupleNames() {
        flyway(null).migrate();
        long vendor = user("vendor@example.com", "VENDOR", "Vendor");
        long admin = user("admin@example.com", "ADMIN", "Admin");

        for (long id : new long[] { vendor, admin }) {
            // Plain JdbcTemplate reports MySQL's CHECK error (3819) as a general DataAccessException
            assertThatThrownBy(() -> jdbc.update("UPDATE users SET bride_name = 'Nimali' WHERE id = ?", id))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("ck_users_couple_names_only_couples");
        }
    }

    @Test
    void anyRoleCanHaveATermsTimestamp() {
        flyway(null).migrate();
        long vendor = user("vendor@example.com", "VENDOR", "Vendor");

        jdbc.update("UPDATE users SET terms_accepted_at = NOW(6) WHERE id = ?", vendor);

        assertThat(jdbc.queryForObject("SELECT terms_accepted_at FROM users WHERE id = ?", Object.class, vendor))
                .isNotNull();
    }

    private Flyway flyway(String target) {
        var config = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .cleanDisabled(false);
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    // vendor_status stays NULL: the one-way SMW-90 CHECK allows it, same as Member 2's test helpers
    private long user(String email, String role, String fullName) {
        jdbc.update("""
                INSERT INTO users (email, password_hash, role, full_name, status, email_verified, created_at, updated_at)
                VALUES (?, 'hash', ?, ?, 'ACTIVE', TRUE, NOW(6), NOW(6))
                """, email, role, fullName);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }
}
