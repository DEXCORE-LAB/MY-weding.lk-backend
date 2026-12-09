package com.startmywedding.modules.user.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

// SMW-90 backfill: migrate to the version before it, add old-style users, then run it.
// Plain Flyway + JDBC, no Spring context (skipped if Docker isn't running).
@Testcontainers(disabledWithoutDocker = true)
class VendorStatusMigrationTest {

    private static final String BEFORE_SMW90 = "202612081200";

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
        flyway(BEFORE_SMW90).migrate();
    }

    @Test
    void backfillsVendorsFromTheirVendorRowOrEmailVerified() {
        long approved = vendorWithRow("approved@example.com", "APPROVED");
        long pending = vendorWithRow("pending@example.com", "PENDING");
        long rejected = vendorWithRow("rejected@example.com", "REJECTED");
        long suspended = vendorWithRow("suspended@example.com", "SUSPENDED");
        long verified = user("verified@example.com", "VENDOR", true);
        long unverified = user("unverified@example.com", "VENDOR", false);
        long couple = user("couple@example.com", "COUPLE", true);
        long admin = user("admin@example.com", "ADMIN", true);

        flyway(null).migrate();

        assertThat(status(approved)).isEqualTo("APPROVED");
        assertThat(status(pending)).isEqualTo("PENDING_REVIEW");
        assertThat(status(rejected)).isEqualTo("REJECTED");
        // The listing hides it through vendor.status; the account itself stays approved
        assertThat(status(suspended)).isEqualTo("APPROVED");
        assertThat(status(verified)).isEqualTo("APPLICATION_NOT_SUBMITTED");
        assertThat(status(unverified)).isEqualTo("EMAIL_NOT_VERIFIED");
        assertThat(status(couple)).isNull();
        assertThat(status(admin)).isNull();
    }

    @Test
    void vendorRowsAreNotChanged() {
        long id = vendorWithRow("pending@example.com", "PENDING");

        flyway(null).migrate();

        assertThat(jdbc.queryForObject("SELECT status FROM vendor WHERE user_id = ?", String.class, id))
                .isEqualTo("PENDING");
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

    private long user(String email, String role, boolean emailVerified) {
        jdbc.update("""
                INSERT INTO users (email, password_hash, role, full_name, status, email_verified, created_at, updated_at)
                VALUES (?, 'hash', ?, 'Test User', 'ACTIVE', ?, NOW(6), NOW(6))
                """, email, role, emailVerified);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private long vendorWithRow(String email, String vendorStatus) {
        long userId = user(email, "VENDOR", true);
        // Categories are seeded by a migration, any one will do
        Long categoryId = jdbc.queryForObject("SELECT MIN(id) FROM vendor_category", Long.class);
        jdbc.update("""
                INSERT INTO vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                VALUES (?, ?, 'Test Vendor', 'COLOMBO', ?, NOW(6), NOW(6))
                """, userId, categoryId, vendorStatus);
        return userId;
    }

    private String status(long userId) {
        return jdbc.queryForObject("SELECT vendor_status FROM users WHERE id = ?", String.class, userId);
    }
}
