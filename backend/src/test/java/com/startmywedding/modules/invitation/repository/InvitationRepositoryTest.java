package com.startmywedding.modules.invitation.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;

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
import com.startmywedding.modules.invitation.entity.Invitation;
import com.startmywedding.modules.invitation.entity.InvitationStatus;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// Users and households are inserted with plain SQL, so this test doesn't use the user or guest module.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class InvitationRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private InvitationRepository invitationRepository;

    @Test
    void savesInvitationWithRsvpFieldsAndReadsItBack() {
        Long householdId = insertHousehold();
        Instant sentAt = Instant.parse("2026-11-20T08:00:00.123456Z");
        Instant firstAnswer = Instant.parse("2026-11-21T09:30:00Z");
        Instant lastAnswer = Instant.parse("2026-11-22T18:45:10.5Z");
        Invitation invitation = newInvitation(householdId, newToken());
        invitation.setStatus(InvitationStatus.SENT);
        invitation.setSentAt(sentAt);
        invitation.setRsvpDeadline(LocalDate.of(2026, 12, 15));
        invitation.setRsvpMessage("We will be there!");
        invitation.setFirstRespondedAt(firstAnswer);
        invitation.setLastRespondedAt(lastAnswer);
        invitationRepository.saveAndFlush(invitation);
        entityManager.clear();

        Invitation found = invitationRepository.findByHouseholdId(householdId).orElseThrow();
        assertThat(found.getToken()).isEqualTo(invitation.getToken());
        assertThat(found.getStatus()).isEqualTo(InvitationStatus.SENT);
        assertThat(found.getSentAt()).isEqualTo(sentAt);
        assertThat(found.getRsvpDeadline()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(found.getRsvpMessage()).isEqualTo("We will be there!");
        assertThat(found.getFirstRespondedAt()).isEqualTo(firstAnswer);
        assertThat(found.getLastRespondedAt()).isEqualTo(lastAnswer);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(invitationRepository.findByToken(invitation.getToken())).isPresent();
        assertThat(invitationRepository.existsByHouseholdId(householdId)).isTrue();
        assertThat(invitationRepository.existsByHouseholdId(999_999_999L)).isFalse();
    }

    @Test
    void newInvitationStartsAsDraft() {
        Invitation saved = invitationRepository.saveAndFlush(newInvitation(insertHousehold(), newToken()));
        entityManager.clear();

        Invitation found = invitationRepository.findById(saved.getId()).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(InvitationStatus.DRAFT);
        assertThat(found.getSentAt()).isNull();
    }

    @Test
    void tokenLookupIsCaseSensitive() {
        String token = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_AbCdE";
        invitationRepository.saveAndFlush(newInvitation(insertHousehold(), token));
        entityManager.clear();

        assertThat(invitationRepository.findByToken(token)).isPresent();
        assertThat(invitationRepository.findByToken(token.toLowerCase())).isEmpty();
        assertThat(invitationRepository.findByToken(token.toUpperCase())).isEmpty();
    }

    @Test
    void duplicateTokenIsRejected() {
        String token = newToken();
        invitationRepository.saveAndFlush(newInvitation(insertHousehold(), token));
        Invitation copy = newInvitation(insertHousehold(), token);

        assertThatThrownBy(() -> invitationRepository.saveAndFlush(copy))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void secondInvitationForTheSameHouseholdIsRejected() {
        Long householdId = insertHousehold();
        invitationRepository.saveAndFlush(newInvitation(householdId, newToken()));
        Invitation second = newInvitation(householdId, newToken());

        assertThatThrownBy(() -> invitationRepository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void invitationForAnUnknownHouseholdIsRejected() {
        Invitation invitation = newInvitation(999_999_999L, newToken());

        assertThatThrownBy(() -> invitationRepository.saveAndFlush(invitation))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sentWithoutSentAtIsRejected() {
        Invitation invitation = newInvitation(insertHousehold(), newToken());
        invitation.setStatus(InvitationStatus.SENT);

        assertThatThrownBy(() -> invitationRepository.saveAndFlush(invitation))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void draftWithSentAtIsRejected() {
        Invitation invitation = newInvitation(insertHousehold(), newToken());
        invitation.setSentAt(Instant.now());

        assertThatThrownBy(() -> invitationRepository.saveAndFlush(invitation))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void onlyOneResponseDateIsRejected() {
        Invitation invitation = newInvitation(insertHousehold(), newToken());
        invitation.setFirstRespondedAt(Instant.now());

        assertThatThrownBy(() -> invitationRepository.saveAndFlush(invitation))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void firstResponseAfterLastResponseIsRejected() {
        Invitation invitation = newInvitation(insertHousehold(), newToken());
        invitation.setFirstRespondedAt(Instant.parse("2026-11-22T10:00:00Z"));
        invitation.setLastRespondedAt(Instant.parse("2026-11-21T10:00:00Z"));

        assertThatThrownBy(() -> invitationRepository.saveAndFlush(invitation))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingAHouseholdDeletesItsInvitation() {
        Long householdId = insertHousehold();
        invitationRepository.saveAndFlush(newInvitation(householdId, newToken()));
        entityManager.clear();

        entityManager.createNativeQuery("delete from household where id = ?1")
                .setParameter(1, householdId)
                .executeUpdate();
        entityManager.clear();

        assertThat(invitationRepository.findByHouseholdId(householdId)).isEmpty();
        assertThat(invitationRepository.existsByHouseholdId(householdId)).isFalse();
    }

    // Same format as the real token: 32 random bytes, URL-safe Base64, no padding.
    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // Plain SQL so this test doesn't depend on the user or guest module.
    private Long insertHousehold() {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', 'COUPLE', 'Test Couple', now(6), now(6))
                """)
                .executeUpdate();
        entityManager.createNativeQuery("""
                insert into household (couple_user_id, name, side, created_at, updated_at)
                values (last_insert_id(), 'Test family', 'BOTH', now(6), now(6))
                """)
                .executeUpdate();
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }

    private Invitation newInvitation(Long householdId, String token) {
        Invitation invitation = new Invitation();
        invitation.setHouseholdId(householdId);
        invitation.setToken(token);
        return invitation;
    }
}
