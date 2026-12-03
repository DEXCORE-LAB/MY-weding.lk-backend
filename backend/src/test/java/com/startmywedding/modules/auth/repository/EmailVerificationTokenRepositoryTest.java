package com.startmywedding.modules.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.auth.entity.EmailVerificationToken;

// Real Flyway migration in a throwaway MySQL (skipped if Docker isn't running).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class EmailVerificationTokenRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    // MySQL keeps microseconds, so compare at that precision
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Autowired
    private EmailVerificationTokenRepository repository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void savesTokenAndFindsItByHash() {
        Long userId = insertUser("couple@example.com");
        repository.saveAndFlush(newToken(userId, hash('a')));

        EmailVerificationToken found = repository.findByTokenHash(hash('a')).orElseThrow();

        assertThat(found.getUserId()).isEqualTo(userId);
        assertThat(found.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        assertThat(found.isUsed()).isFalse();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
        assertThat(repository.findByTokenHash(hash('b'))).isEmpty();
    }

    @Test
    void duplicateHashIsRejected() {
        Long userId = insertUser("couple@example.com");
        repository.saveAndFlush(newToken(userId, hash('a')));

        assertThatThrownBy(() -> repository.saveAndFlush(newToken(userId, hash('a'))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownUserIsRejectedByTheForeignKey() {
        assertThatThrownBy(() -> repository.saveAndFlush(newToken(999_999L, hash('a'))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void markUsedWorksOnlyOnce() {
        Long userId = insertUser("couple@example.com");
        Long id = repository.saveAndFlush(newToken(userId, hash('a'))).getId();

        assertThat(repository.markUsed(id, NOW)).isEqualTo(1);
        // Second click on the same link
        assertThat(repository.markUsed(id, NOW.plusSeconds(1))).isZero();

        EmailVerificationToken token = repository.findById(id).orElseThrow();
        assertThat(token.getUsedAt()).isEqualTo(NOW);
    }

    @Test
    void markAllUnusedAsUsedOnlyTouchesThatUsersOpenTokens() {
        Long userId = insertUser("couple@example.com");
        Long otherUserId = insertUser("other@example.com");
        EmailVerificationToken alreadyUsed = newToken(userId, hash('a'));
        alreadyUsed.setUsedAt(NOW.minusSeconds(60));
        repository.saveAndFlush(alreadyUsed);
        repository.saveAndFlush(newToken(userId, hash('b')));
        repository.saveAndFlush(newToken(userId, hash('c')));
        repository.saveAndFlush(newToken(otherUserId, hash('d')));

        assertThat(repository.markAllUnusedAsUsed(userId, NOW)).isEqualTo(2);

        // The old used_at isn't overwritten, and the other user's link stays open
        assertThat(repository.findByTokenHash(hash('a')).orElseThrow().getUsedAt()).isEqualTo(NOW.minusSeconds(60));
        assertThat(repository.findByTokenHash(hash('b')).orElseThrow().getUsedAt()).isEqualTo(NOW);
        assertThat(repository.findByTokenHash(hash('c')).orElseThrow().getUsedAt()).isEqualTo(NOW);
        assertThat(repository.findByTokenHash(hash('d')).orElseThrow().isUsed()).isFalse();
    }

    @Test
    void deletingTheUserDeletesTheirTokens() {
        Long userId = insertUser("couple@example.com");
        repository.saveAndFlush(newToken(userId, hash('a')));

        entityManager.getEntityManager().createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();
        entityManager.clear();

        assertThat(repository.findByTokenHash(hash('a'))).isEmpty();
    }

    @Test
    void isExpiredAtAndAfterExpiry() {
        EmailVerificationToken token = newToken(1L, hash('a'));
        Instant expiresAt = token.getExpiresAt();

        assertThat(token.isExpired(expiresAt.minusSeconds(1))).isFalse();
        assertThat(token.isExpired(expiresAt)).isTrue();
        assertThat(token.isExpired(expiresAt.plusSeconds(1))).isTrue();
    }

    // Plain SQL, so this test doesn't need the user module's entity
    private Long insertUser(String email) {
        var em = entityManager.getEntityManager();
        em.createNativeQuery("""
                INSERT INTO users (email, password_hash, role, full_name, status, email_verified, created_at, updated_at)
                VALUES (:email, 'hash', 'COUPLE', 'Test User', 'ACTIVE', FALSE, NOW(6), NOW(6))
                """)
                .setParameter("email", email)
                .executeUpdate();
        return ((Number) em.createNativeQuery("SELECT id FROM users WHERE email = :email")
                .setParameter("email", email)
                .getSingleResult()).longValue();
    }

    private static EmailVerificationToken newToken(Long userId, String tokenHash) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUserId(userId);
        token.setTokenHash(tokenHash);
        token.setExpiresAt(NOW.plus(Duration.ofHours(24)));
        return token;
    }

    // Fake 64-character hash, e.g. "aaaa...a"
    private static String hash(char c) {
        return String.valueOf(c).repeat(64);
    }
}
