package com.startmywedding.modules.user.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.entity.User;
import com.startmywedding.modules.user.entity.UserStatus;

// Runs the real Flyway migration in a throwaway MySQL (skipped if Docker isn't running).
// Hibernate's ddl-auto=validate also runs, so a mismatch between User and the table fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class UserRepositoryTest {

    // @ServiceConnection replaces spring.datasource.*, so the dev database is never used
    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private UserRepository userRepository;

    @Test
    void savesUserAndFindsItByEmail() {
        userRepository.saveAndFlush(newUser("couple@example.com"));

        User found = userRepository.findByEmail("couple@example.com").orElseThrow();

        assertThat(found.getId()).isNotNull();
        assertThat(found.getRole()).isEqualTo(Role.COUPLE);
        assertThat(found.getFullName()).isEqualTo("Nimal Perera");
        assertThat(found.getPhone()).isNull();
        assertThat(found.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(found.isEmailVerified()).isFalse();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void emailIsStoredTrimmedAndLowercase() {
        userRepository.saveAndFlush(newUser("  Couple@Example.COM "));

        assertThat(userRepository.existsByEmail("couple@example.com")).isTrue();
        assertThat(userRepository.findByEmail("couple@example.com"))
                .map(User::getEmail)
                .contains("couple@example.com");
    }

    @Test
    void existsByEmailIsFalseForUnknownEmail() {
        assertThat(userRepository.existsByEmail("nobody@example.com")).isFalse();
        assertThat(userRepository.findByEmail("nobody@example.com")).isEmpty();
    }

    @Test
    void duplicateEmailIsRejectedByTheDatabase() {
        userRepository.saveAndFlush(newUser("vendor@example.com"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(newUser("VENDOR@example.com")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static User newUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyha");
        user.setRole(Role.COUPLE);
        user.setFullName("Nimal Perera");
        return user;
    }
}
