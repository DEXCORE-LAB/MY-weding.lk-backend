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

// Real Flyway migrations (incl. the SMW-89 code change) in a throwaway MySQL (skipped if Docker isn't running).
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
    private static final int MAX_ATTEMPTS = 5;

    @Autowired
    private EmailVerificationTokenRepository repository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void savesACodeWithZeroAttempts() {
        Long userId = insertUser("couple@example.com");
        Long id = repository.saveAndFlush(newCode(userId, hash('a'))).getId();
        entityManager.clear();

        EmailVerificationToken found = repository.findById(id).orElseThrow();

        assertThat(found.getUserId()).isEqualTo(userId);
        assertThat(found.getCodeHash()).isEqualTo(hash('a'));
        assertThat(found.getAttempts()).isZero();
        assertThat(found.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(found.isUsed()).isFalse();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void sameHashTwiceIsAllowed() {
        // Codes can repeat, so the old unique index on the hash must be gone
        Long userId = insertUser("couple@example.com");
        repository.saveAndFlush(newCode(userId, hash('a')));

        repository.saveAndFlush(newCode(userId, hash('a')));

        assertThat(repository.count()).isEqualTo(2);
    }

    @Test
    void unknownUserIsRejectedByTheForeignKey() {
        assertThatThrownBy(() -> repository.saveAndFlush(newCode(999_999L, hash('a'))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsTheUsersOpenCodeOnly() {
        Long userId = insertUser("couple@example.com");
        Long otherUserId = insertUser("other@example.com");
        EmailVerificationToken used = newCode(userId, hash('a'));
        used.setUsedAt(NOW.minusSeconds(60));
        repository.saveAndFlush(used);
        Long openId = repository.saveAndFlush(newCode(userId, hash('b'))).getId();
        repository.saveAndFlush(newCode(otherUserId, hash('c')));

        assertThat(repository.findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(userId))
                .map(EmailVerificationToken::getId).contains(openId);
    }

    @Test
    void noOpenCodeWhenAllAreUsed() {
        Long userId = insertUser("couple@example.com");
        EmailVerificationToken used = newCode(userId, hash('a'));
        used.setUsedAt(NOW);
        repository.saveAndFlush(used);

        assertThat(repository.findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(userId)).isEmpty();
    }

    @Test
    void newestCodeIsFoundEvenWhenUsed() {
        // The resend cooldown counts from the last code sent, used or not
        Long userId = insertUser("couple@example.com");
        repository.saveAndFlush(newCode(userId, hash('a')));
        EmailVerificationToken newest = newCode(userId, hash('b'));
        newest.setUsedAt(NOW);
        Long newestId = repository.saveAndFlush(newest).getId();

        assertThat(repository.findFirstByUserIdOrderByIdDesc(userId))
                .map(EmailVerificationToken::getId).contains(newestId);
        assertThat(repository.findFirstByUserIdOrderByIdDesc(999_999L)).isEmpty();
    }

    @Test
    void recordAttemptCountsUpToTheMaxThenStops() {
        Long userId = insertUser("couple@example.com");
        Long id = repository.saveAndFlush(newCode(userId, hash('a'))).getId();

        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            assertThat(repository.recordAttempt(id, MAX_ATTEMPTS, NOW)).isEqualTo(1);
        }
        // Locked: the 6th try isn't counted and gets 0
        assertThat(repository.recordAttempt(id, MAX_ATTEMPTS, NOW)).isZero();

        EmailVerificationToken code = repository.findById(id).orElseThrow();
        assertThat(code.getAttempts()).isEqualTo(MAX_ATTEMPTS);
        assertThat(code.isLocked(MAX_ATTEMPTS)).isTrue();
    }

    @Test
    void recordAttemptOnAUsedCodeDoesNothing() {
        Long userId = insertUser("couple@example.com");
        EmailVerificationToken used = newCode(userId, hash('a'));
        used.setUsedAt(NOW);
        Long id = repository.saveAndFlush(used).getId();

        assertThat(repository.recordAttempt(id, MAX_ATTEMPTS, NOW)).isZero();
        assertThat(repository.findById(id).orElseThrow().getAttempts()).isZero();
    }

    @Test
    void markUsedWorksOnlyOnce() {
        Long userId = insertUser("couple@example.com");
        Long id = repository.saveAndFlush(newCode(userId, hash('a'))).getId();

        assertThat(repository.markUsed(id, NOW)).isEqualTo(1);
        // Second try with the same code
        assertThat(repository.markUsed(id, NOW.plusSeconds(1))).isZero();

        assertThat(repository.findById(id).orElseThrow().getUsedAt()).isEqualTo(NOW);
    }

    @Test
    void markAllUnusedAsUsedOnlyTouchesThatUsersOpenCodes() {
        Long userId = insertUser("couple@example.com");
        Long otherUserId = insertUser("other@example.com");
        EmailVerificationToken alreadyUsed = newCode(userId, hash('a'));
        alreadyUsed.setUsedAt(NOW.minusSeconds(60));
        Long usedId = repository.saveAndFlush(alreadyUsed).getId();
        Long openId1 = repository.saveAndFlush(newCode(userId, hash('b'))).getId();
        Long openId2 = repository.saveAndFlush(newCode(userId, hash('c'))).getId();
        Long otherId = repository.saveAndFlush(newCode(otherUserId, hash('d'))).getId();

        assertThat(repository.markAllUnusedAsUsed(userId, NOW)).isEqualTo(2);

        // The old used_at isn't overwritten, and the other user's code stays open
        assertThat(repository.findById(usedId).orElseThrow().getUsedAt()).isEqualTo(NOW.minusSeconds(60));
        assertThat(repository.findById(openId1).orElseThrow().getUsedAt()).isEqualTo(NOW);
        assertThat(repository.findById(openId2).orElseThrow().getUsedAt()).isEqualTo(NOW);
        assertThat(repository.findById(otherId).orElseThrow().isUsed()).isFalse();
    }

    @Test
    void deletingTheUserDeletesTheirCodes() {
        Long userId = insertUser("couple@example.com");
        Long id = repository.saveAndFlush(newCode(userId, hash('a'))).getId();

        entityManager.getEntityManager().createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();
        entityManager.clear();

        assertThat(repository.findById(id)).isEmpty();
    }

    @Test
    void isExpiredAtAndAfterExpiry() {
        EmailVerificationToken code = newCode(1L, hash('a'));
        Instant expiresAt = code.getExpiresAt();

        assertThat(code.isExpired(expiresAt.minusSeconds(1))).isFalse();
        assertThat(code.isExpired(expiresAt)).isTrue();
        assertThat(code.isExpired(expiresAt.plusSeconds(1))).isTrue();
    }

    @Test
    void isLockedFromTheMaxAttempts() {
        EmailVerificationToken code = newCode(1L, hash('a'));

        code.setAttempts(MAX_ATTEMPTS - 1);
        assertThat(code.isLocked(MAX_ATTEMPTS)).isFalse();
        code.setAttempts(MAX_ATTEMPTS);
        assertThat(code.isLocked(MAX_ATTEMPTS)).isTrue();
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

    private static EmailVerificationToken newCode(Long userId, String codeHash) {
        EmailVerificationToken code = new EmailVerificationToken();
        code.setUserId(userId);
        code.setCodeHash(codeHash);
        code.setExpiresAt(NOW.plus(Duration.ofMinutes(10)));
        return code;
    }

    // Fake 64-character hash, e.g. "aaaa...a"
    private static String hash(char c) {
        return String.valueOf(c).repeat(64);
    }
}
