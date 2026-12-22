package com.startmywedding.modules.guest.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;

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
import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.Household;
import com.startmywedding.modules.guest.entity.RsvpStatus;
import com.startmywedding.modules.guest.entity.RsvpUpdatedBy;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so any mismatch between the guest entities and their tables fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class GuestRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private HouseholdRepository householdRepository;

    @Autowired
    private GuestRepository guestRepository;

    @Test
    void savesHouseholdWithGuestsAndReadsThemBack() {
        Long coupleId = insertUser();
        Household household = newHousehold(coupleId, "Perera family");
        household.setContactEmail("perera@example.com");
        household.setContactPhone("+94771234567");
        household.setNotes("Arriving from Kandy");
        householdRepository.saveAndFlush(household);
        Instant changedAt = Instant.parse("2026-11-20T10:15:30.123456Z");
        Guest nimal = newGuest(household, "Nimal Perera", RsvpStatus.ACCEPTED);
        nimal.setRsvpUpdatedBy(RsvpUpdatedBy.GUEST);
        nimal.setRsvpUpdatedAt(changedAt);
        nimal.setTableLabel("Table 7");
        nimal.setEmail("nimal@example.com");
        guestRepository.saveAndFlush(nimal);
        guestRepository.saveAndFlush(newGuest(household, "Amali Perera", RsvpStatus.PENDING));
        entityManager.clear();

        Household found = householdRepository.findById(household.getId()).orElseThrow();
        assertThat(found.getCoupleUserId()).isEqualTo(coupleId);
        assertThat(found.getSide()).isEqualTo(GuestSide.BRIDE);
        assertThat(found.getContactEmail()).isEqualTo("perera@example.com");
        assertThat(found.getContactPhone()).isEqualTo("+94771234567");
        assertThat(found.getCreatedAt()).isNotNull();

        List<Guest> guests = guestRepository.findByHouseholdIdOrderByFullNameAsc(household.getId());
        assertThat(guests).extracting(Guest::getFullName).containsExactly("Amali Perera", "Nimal Perera");
        assertThat(guests.get(0).getRsvpStatus()).isEqualTo(RsvpStatus.PENDING);
        Guest foundNimal = guests.get(1);
        assertThat(foundNimal.getRsvpStatus()).isEqualTo(RsvpStatus.ACCEPTED);
        assertThat(foundNimal.getRsvpUpdatedBy()).isEqualTo(RsvpUpdatedBy.GUEST);
        assertThat(foundNimal.getRsvpUpdatedAt()).isEqualTo(changedAt);
        assertThat(foundNimal.getTableLabel()).isEqualTo("Table 7");
        assertThat(foundNimal.getEmail()).isEqualTo("nimal@example.com");
    }

    @Test
    void guestsWithTheSameNameKeepTheirOrderAfterAnAnswer() {
        Household household = householdRepository.saveAndFlush(newHousehold(insertUser(), "Perera family"));
        Guest first = guestRepository.saveAndFlush(newGuest(household, "Nimal Perera", RsvpStatus.PENDING));
        Guest second = guestRepository.saveAndFlush(newGuest(household, "Nimal Perera", RsvpStatus.PENDING));
        Guest amali = guestRepository.saveAndFlush(newGuest(household, "Amali Perera", RsvpStatus.PENDING));

        first.setRsvpStatus(RsvpStatus.ACCEPTED);
        guestRepository.saveAndFlush(first);
        entityManager.clear();

        assertThat(guestRepository.findByHouseholdIdOrderByFullNameAsc(household.getId()))
                .extracting(Guest::getId)
                .containsExactly(amali.getId(), first.getId(), second.getId());
    }

    @Test
    void newGuestStartsPending() {
        Household household = householdRepository.saveAndFlush(newHousehold(insertUser(), "Silva family"));
        Guest guest = new Guest();
        guest.setHousehold(household);
        guest.setFullName("Kamal Silva");
        guest.setSide(GuestSide.GROOM);
        guestRepository.saveAndFlush(guest);
        entityManager.clear();

        assertThat(guestRepository.findById(guest.getId()).orElseThrow().getRsvpStatus())
                .isEqualTo(RsvpStatus.PENDING);
    }

    @Test
    void householdsAreFoundByCoupleOnly() {
        Long coupleId = insertUser();
        householdRepository.saveAndFlush(newHousehold(coupleId, "Silva family"));
        householdRepository.saveAndFlush(newHousehold(coupleId, "Fernando family"));
        householdRepository.saveAndFlush(newHousehold(insertUser(), "Other couple family"));

        assertThat(householdRepository.findByCoupleUserIdOrderByNameAsc(coupleId))
                .extracting(Household::getName)
                .containsExactly("Fernando family", "Silva family");
    }

    @Test
    void guestsAreFoundByCoupleAndByStatus() {
        Long coupleId = insertUser();
        Household silva = householdRepository.saveAndFlush(newHousehold(coupleId, "Silva family"));
        Household fernando = householdRepository.saveAndFlush(newHousehold(coupleId, "Fernando family"));
        guestRepository.saveAndFlush(newGuest(silva, "Kamal Silva", RsvpStatus.ACCEPTED));
        guestRepository.saveAndFlush(newGuest(silva, "Anil Silva", RsvpStatus.DECLINED));
        guestRepository.saveAndFlush(newGuest(fernando, "Ruwan Fernando", RsvpStatus.ACCEPTED));
        Household other = householdRepository.saveAndFlush(newHousehold(insertUser(), "Other family"));
        guestRepository.saveAndFlush(newGuest(other, "Not Ours", RsvpStatus.ACCEPTED));
        entityManager.clear();

        List<Guest> all = guestRepository.findByCoupleUserId(coupleId);
        assertThat(all).extracting(Guest::getFullName)
                .containsExactly("Ruwan Fernando", "Anil Silva", "Kamal Silva");
        // Household came with the join fetch, so this needs no extra query.
        assertThat(all.get(0).getHousehold().getName()).isEqualTo("Fernando family");

        assertThat(guestRepository.findByCoupleUserIdAndRsvpStatus(coupleId, RsvpStatus.ACCEPTED))
                .extracting(Guest::getFullName)
                .containsExactly("Ruwan Fernando", "Kamal Silva");
        assertThat(guestRepository.findByCoupleUserIdAndRsvpStatus(coupleId, RsvpStatus.MAYBE)).isEmpty();
    }

    @Test
    void tableForANonAcceptedGuestIsRejected() {
        Household household = householdRepository.saveAndFlush(newHousehold(insertUser(), "Silva family"));
        Guest guest = newGuest(household, "Kamal Silva", RsvpStatus.MAYBE);
        guest.setTableLabel("Table 3");

        assertThatThrownBy(() -> guestRepository.saveAndFlush(guest))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void tableForAnAcceptedGuestIsAllowed() {
        Household household = householdRepository.saveAndFlush(newHousehold(insertUser(), "Silva family"));
        Guest guest = newGuest(household, "Kamal Silva", RsvpStatus.ACCEPTED);
        guest.setTableLabel("Table 3");

        assertThat(guestRepository.saveAndFlush(guest).getId()).isNotNull();
    }

    @Test
    void rsvpUpdatedByWithoutTimeIsRejected() {
        Household household = householdRepository.saveAndFlush(newHousehold(insertUser(), "Silva family"));
        Guest guest = newGuest(household, "Kamal Silva", RsvpStatus.DECLINED);
        guest.setRsvpUpdatedBy(RsvpUpdatedBy.COUPLE);

        assertThatThrownBy(() -> guestRepository.saveAndFlush(guest))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rsvpUpdatedTimeWithoutWhoIsRejected() {
        Household household = householdRepository.saveAndFlush(newHousehold(insertUser(), "Silva family"));
        Guest guest = newGuest(household, "Kamal Silva", RsvpStatus.DECLINED);
        guest.setRsvpUpdatedAt(Instant.now());

        assertThatThrownBy(() -> guestRepository.saveAndFlush(guest))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void householdForAnUnknownCoupleIsRejected() {
        Household household = newHousehold(999_999_999L, "Ghost family");

        assertThatThrownBy(() -> householdRepository.saveAndFlush(household))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingAHouseholdDeletesItsGuests() {
        Household household = householdRepository.saveAndFlush(newHousehold(insertUser(), "Silva family"));
        guestRepository.saveAndFlush(newGuest(household, "Kamal Silva", RsvpStatus.ACCEPTED));
        guestRepository.saveAndFlush(newGuest(household, "Nimali Silva", RsvpStatus.PENDING));
        entityManager.clear();

        householdRepository.deleteById(household.getId());
        householdRepository.flush();
        entityManager.clear();

        assertThat(householdRepository.findById(household.getId())).isEmpty();
        assertThat(guestRepository.findByHouseholdIdOrderByFullNameAsc(household.getId())).isEmpty();
    }

    // Plain SQL so this test doesn't depend on the user module.
    private Long insertUser() {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', 'COUPLE', 'Test Couple', now(6), now(6))
                """)
                .executeUpdate();
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }

    private Household newHousehold(Long coupleId, String name) {
        Household household = new Household();
        household.setCoupleUserId(coupleId);
        household.setName(name);
        household.setSide(GuestSide.BRIDE);
        return household;
    }

    private Guest newGuest(Household household, String fullName, RsvpStatus status) {
        Guest guest = new Guest();
        guest.setHousehold(household);
        guest.setFullName(fullName);
        guest.setSide(GuestSide.BRIDE);
        guest.setRsvpStatus(status);
        return guest;
    }
}
