package com.startmywedding.modules.guest.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * SMW-159: both migrations on a database that already has households, guests and invitations.
 */
@Testcontainers(disabledWithoutDocker = true)
class GuestMigrationTest {

    // The newest migration before SMW-159
    private static final String BEFORE = "202612261000";

    @Container
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Test
    void existingHouseholdsAndGuestsStayAndBecomeTypeHousehold() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(),
                mysql.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        FluentConfiguration flyway = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration");

        flyway.target(BEFORE).load().migrate();
        jdbc.update("INSERT INTO users (id, email, password_hash, role, full_name, created_at, updated_at) "
                + "VALUES (9001, 'old@example.com', 'hash', 'COUPLE', 'Test User', now(6), now(6))");
        jdbc.update("INSERT INTO household (id, couple_user_id, name, side, contact_phone, created_at, updated_at) VALUES "
                + "(1, 9001, 'Perera family', 'BRIDE', '+94771234567', now(6), now(6)), "
                + "(2, 9001, 'Empty family', 'BOTH', NULL, now(6), now(6))");
        jdbc.update("INSERT INTO guest (household_id, full_name, phone, side, created_at, updated_at) VALUES "
                + "(1, 'Nimal Perera', '+94770000001', 'BRIDE', now(6), now(6)), "
                + "(1, 'Kamala Perera', NULL, 'BRIDE', now(6), now(6))");
        jdbc.update("INSERT INTO invitation (household_id, token, created_at, updated_at) "
                + "VALUES (1, 'AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde', now(6), now(6))");
        List<Map<String, Object>> guests = jdbc.queryForList("SELECT * FROM guest ORDER BY id");
        List<Map<String, Object>> invitations = jdbc.queryForList("SELECT * FROM invitation");
        List<Map<String, Object>> households = jdbc.queryForList("SELECT * FROM household ORDER BY id");

        flyway.target("latest").load().migrate();

        assertThat(jdbc.queryForList("SELECT * FROM guest ORDER BY id")).isEqualTo(guests);
        assertThat(jdbc.queryForList("SELECT * FROM invitation")).isEqualTo(invitations);
        List<Map<String, Object>> after = jdbc.queryForList("SELECT * FROM household ORDER BY id");
        assertThat(after).extracting(row -> row.remove("type")).containsExactly("HOUSEHOLD", "HOUSEHOLD");
        assertThat(after).isEqualTo(households);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guest_settings", Integer.class)).isZero();
    }
}
