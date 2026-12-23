package com.startmywedding.modules.booking.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.booking.entity.Booking;
import com.startmywedding.modules.booking.entity.BookingParty;
import com.startmywedding.modules.booking.entity.BookingStatus;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so a mismatch between Booking and its table fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class BookingRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private BookingRepository bookingRepository;

    @Test
    void savesBookingWithAllCopiesAndReadsItBack() {
        Fixture f = new Fixture();
        Booking booking = f.booking(f.taskId, BookingStatus.PENDING);
        booking.setPackageDescription("8 hours, two cameras");
        bookingRepository.saveAndFlush(booking);
        entityManager.clear();

        Booking found = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(found.getCoupleUserId()).isEqualTo(f.coupleId);
        assertThat(found.getTaskId()).isEqualTo(f.taskId);
        assertThat(found.getPackageId()).isEqualTo(f.packageId);
        assertThat(found.getVendorId()).isEqualTo(f.vendorId);
        assertThat(found.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(found.getPackageName()).isEqualTo("Gold package");
        assertThat(found.getPackageDescription()).isEqualTo("8 hours, two cameras");
        assertThat(found.getPrice()).isEqualByComparingTo("150000.00");
        assertThat(found.getBookingFeePercent()).isEqualTo(15);
        assertThat(found.getBookingFee()).isEqualByComparingTo("22500.00");
        assertThat(found.getVendorBusinessName()).isEqualTo("Test Vendor");
        assertThat(found.getCategoryCode()).isEqualTo("PHOTOGRAPHER");
        assertThat(found.getWeddingDate()).isEqualTo(LocalDate.of(2027, 6, 12));
        assertThat(found.getCancelledBy()).isNull();
        assertThat(found.getCreatedAt()).isNotNull();
    }

    @Test
    void statusIsStoredAsTextAndActiveFlagFollowsIt() {
        Fixture f = new Fixture();
        Booking booking = bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.ACCEPTED));
        assertThat(column("status", booking.getId())).isEqualTo("ACCEPTED");
        assertThat(((Number) column("active_flag", booking.getId())).intValue()).isEqualTo(1);

        booking.setStatus(BookingStatus.REJECTED);
        bookingRepository.saveAndFlush(booking);
        assertThat(column("active_flag", booking.getId())).isNull();
    }

    @Test
    void samePackageCantBeOnTwoActiveBookingsOfOneCouple() {
        Fixture f = new Fixture();
        bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.PENDING));

        Booking second = f.booking(f.newTask(), BookingStatus.PENDING);
        assertThatThrownBy(() -> bookingRepository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void samePackageIsFineAgainOnceTheOldBookingEnded() {
        Fixture f = new Fixture();
        Booking old = f.booking(f.taskId, BookingStatus.CANCELLED);
        old.setCancelledBy(BookingParty.COUPLE);
        bookingRepository.saveAndFlush(old);
        Booking rejected = f.booking(f.newTask(), BookingStatus.REJECTED);
        bookingRepository.saveAndFlush(rejected);

        assertThat(bookingRepository.saveAndFlush(f.booking(f.newTask(), BookingStatus.PENDING)).getId())
                .isNotNull();
    }

    @Test
    void anotherCoupleCanBookTheSamePackage() {
        Fixture f = new Fixture();
        bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.ACCEPTED));

        Fixture other = f.forOtherCouple();
        assertThat(bookingRepository.saveAndFlush(other.booking(other.taskId, BookingStatus.ACCEPTED)).getId())
                .isNotNull();
    }

    @Test
    void oneTaskCantHaveTwoActiveBookings() {
        Fixture f = new Fixture();
        bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.PENDING));

        Booking otherPackage = f.booking(f.taskId, BookingStatus.PENDING);
        otherPackage.setPackageId(f.newPackage());
        assertThatThrownBy(() -> bookingRepository.saveAndFlush(otherPackage))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aTaskCanGetANewBookingAfterTheOldOneEnded() {
        Fixture f = new Fixture();
        bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.REJECTED));

        Booking next = f.booking(f.taskId, BookingStatus.PENDING);
        next.setPackageId(f.newPackage());
        assertThat(bookingRepository.saveAndFlush(next).getId()).isNotNull();
    }

    @Test
    void deletingTheTaskKeepsTheBookingWithoutATask() {
        Fixture f = new Fixture();
        Booking booking = bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.REJECTED));

        entityManager.createNativeQuery("delete from task where id = :id")
                .setParameter("id", f.taskId)
                .executeUpdate();
        entityManager.clear();

        Booking found = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(found.getTaskId()).isNull();
        assertThat(found.getPackageName()).isEqualTo("Gold package");
    }

    @Test
    void cancelledNeedsWhoCancelledAndOthersMustNotHaveIt() {
        Fixture f = new Fixture();
        Booking noParty = f.booking(f.taskId, BookingStatus.CANCELLED);
        assertThatThrownBy(() -> bookingRepository.saveAndFlush(noParty))
                .isInstanceOf(DataIntegrityViolationException.class);
        entityManager.clear();

        Booking partyOnPending = f.booking(f.newTask(), BookingStatus.PENDING);
        partyOnPending.setCancelledBy(BookingParty.VENDOR);
        assertThatThrownBy(() -> bookingRepository.saveAndFlush(partyOnPending))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void feePercentOutside10To20IsRefused() {
        Fixture f = new Fixture();
        Booking booking = f.booking(f.taskId, BookingStatus.PENDING);
        booking.setBookingFeePercent(25);

        assertThatThrownBy(() -> bookingRepository.saveAndFlush(booking))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void ownerLookupsHideOtherPeoplesBookings() {
        Fixture f = new Fixture();
        Booking booking = bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.PENDING));
        Fixture other = f.forOtherCouple();

        assertThat(bookingRepository.findByIdAndCoupleUserId(booking.getId(), f.coupleId)).isPresent();
        assertThat(bookingRepository.findByIdAndCoupleUserId(booking.getId(), other.coupleId)).isEmpty();
        assertThat(bookingRepository.findByIdAndVendorId(booking.getId(), f.vendorId)).isPresent();
        assertThat(bookingRepository.findByIdAndVendorId(booking.getId(), f.vendorId + 999)).isEmpty();
    }

    @Test
    void vendorListFiltersByStatusNewestFirst() {
        Fixture f = new Fixture();
        Booking first = save(f.booking(f.taskId, BookingStatus.PENDING), "2026-12-20T10:00:00Z");
        Booking second = f.forOtherCouple().booking(null, BookingStatus.ACCEPTED);
        second = save(second, "2026-12-21T10:00:00Z");
        Booking third = save(f.forOtherCouple().booking(null, BookingStatus.PENDING), "2026-12-22T10:00:00Z");

        assertThat(bookingRepository.findForVendor(f.vendorId, PageRequest.of(0, 20)).getContent())
                .extracting(Booking::getId)
                .containsExactly(third.getId(), second.getId(), first.getId());
        assertThat(bookingRepository.findForVendorByStatuses(f.vendorId, List.of(BookingStatus.PENDING),
                PageRequest.of(0, 20)).getContent())
                .extracting(Booking::getId)
                .containsExactly(third.getId(), first.getId());
        assertThat(bookingRepository.findForVendorByStatuses(f.vendorId,
                List.of(BookingStatus.PENDING, BookingStatus.ACCEPTED, BookingStatus.CANCELLED),
                PageRequest.of(0, 20)).getContent())
                .extracting(Booking::getId)
                .containsExactly(third.getId(), second.getId(), first.getId());
        assertThat(bookingRepository.findForVendor(f.vendorId + 999, PageRequest.of(0, 20))).isEmpty();
    }

    @Test
    void coupleListIsNewestFirstAndOnlyTheirs() {
        Fixture f = new Fixture();
        Booking older = save(f.booking(f.taskId, BookingStatus.REJECTED), "2026-12-20T10:00:00Z");
        Booking newer = f.booking(f.newTask(), BookingStatus.PENDING);
        newer.setPackageId(f.newPackage());
        newer = save(newer, "2026-12-21T10:00:00Z");
        Fixture other = f.forOtherCouple();
        bookingRepository.saveAndFlush(other.booking(other.taskId, BookingStatus.PENDING));

        assertThat(bookingRepository.findByCoupleUserIdOrderByCreatedAtDescIdDesc(f.coupleId))
                .extracting(Booking::getId)
                .containsExactly(newer.getId(), older.getId());
    }

    @Test
    void activePackageCheckIgnoresEndedBookings() {
        Fixture f = new Fixture();
        bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.REJECTED));
        assertThat(bookingRepository.existsActiveForPackage(f.coupleId, f.packageId)).isFalse();

        bookingRepository.saveAndFlush(f.booking(f.newTask(), BookingStatus.ACCEPTED));
        assertThat(bookingRepository.existsActiveForPackage(f.coupleId, f.packageId)).isTrue();
        assertThat(bookingRepository.existsActiveForPackage(f.forOtherCouple().coupleId, f.packageId)).isFalse();
    }

    @Test
    void lockedLookupsFindByIdAndByCoupleAndStatus() {
        Fixture f = new Fixture();
        Booking pending = bookingRepository.saveAndFlush(f.booking(f.taskId, BookingStatus.PENDING));
        Booking accepted = f.booking(f.newTask(), BookingStatus.ACCEPTED);
        accepted.setPackageId(f.newPackage());
        accepted = bookingRepository.saveAndFlush(accepted);
        bookingRepository.saveAndFlush(f.booking(f.newTask(), BookingStatus.REJECTED));

        assertThat(bookingRepository.findByIdForUpdate(pending.getId())).isPresent();
        assertThat(bookingRepository.findByCoupleAndStatusForUpdate(f.coupleId,
                List.of(BookingStatus.PENDING, BookingStatus.ACCEPTED)))
                .extracting(Booking::getId)
                .containsExactly(pending.getId(), accepted.getId());
    }

    // createdAt is set by auditing, so set it afterwards in JPQL to get a known order
    private Booking save(Booking booking, String createdAt) {
        Booking saved = bookingRepository.saveAndFlush(booking);
        entityManager.createQuery("update Booking b set b.createdAt = :at where b.id = :id")
                .setParameter("at", Instant.parse(createdAt))
                .setParameter("id", saved.getId())
                .executeUpdate();
        entityManager.clear();
        return saved;
    }

    private Object column(String name, Long id) {
        return entityManager.createNativeQuery("select " + name + " from booking where id = :id")
                .setParameter("id", id)
                .getSingleResult();
    }

    private Long insertUser(String role) {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', :role, 'Test User', now(6), now(6))
                """)
                .setParameter("role", role)
                .executeUpdate();
        return lastInsertId();
    }

    private Long lastInsertId() {
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }

    // Plain SQL rows, so this test doesn't depend on the vendor or task modules
    private class Fixture {
        final Long coupleId;
        final Long vendorId;
        final Long packageId;
        final Long taskId;

        Fixture() {
            this(null, null);
        }

        private Fixture(Long vendorId, Long packageId) {
            this.coupleId = insertUser("COUPLE");
            this.vendorId = vendorId != null ? vendorId : newVendor();
            this.packageId = packageId != null ? packageId : newPackage();
            this.taskId = newTask();
        }

        // Same vendor and package, another couple
        Fixture forOtherCouple() {
            return new Fixture(vendorId, packageId);
        }

        Long newVendor() {
            Long userId = insertUser("VENDOR");
            entityManager.createNativeQuery("""
                    insert into vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                    values (:userId, (select id from vendor_category where code = 'PHOTOGRAPHER'),
                            'Test Vendor', 'COLOMBO', 'APPROVED', now(6), now(6))
                    """)
                    .setParameter("userId", userId)
                    .executeUpdate();
            return lastInsertId();
        }

        Long newPackage() {
            entityManager.createNativeQuery("""
                    insert into vendor_package (vendor_id, name, price, advance_percent, visibility, status,
                                                created_at, updated_at)
                    values (:vendorId, 'Gold package', 150000.00, 15, 'PUBLIC', 'PUBLISHED', now(6), now(6))
                    """)
                    .setParameter("vendorId", vendorId)
                    .executeUpdate();
            return lastInsertId();
        }

        Long newTask() {
            entityManager.createNativeQuery("""
                    insert into task (couple_user_id, title, created_at, updated_at)
                    values (:coupleId, 'Book a photographer', now(6), now(6))
                    """)
                    .setParameter("coupleId", coupleId)
                    .executeUpdate();
            return lastInsertId();
        }

        Booking booking(Long task, BookingStatus status) {
            Booking booking = new Booking();
            booking.setCoupleUserId(coupleId);
            booking.setTaskId(task);
            booking.setPackageId(packageId);
            booking.setVendorId(vendorId);
            booking.setStatus(status);
            booking.setPackageName("Gold package");
            booking.setPrice(new BigDecimal("150000.00"));
            booking.setBookingFeePercent(15);
            booking.setBookingFee(new BigDecimal("22500.00"));
            booking.setVendorBusinessName("Test Vendor");
            booking.setCategoryCode("PHOTOGRAPHER");
            booking.setWeddingDate(LocalDate.of(2027, 6, 12));
            return booking;
        }
    }
}
