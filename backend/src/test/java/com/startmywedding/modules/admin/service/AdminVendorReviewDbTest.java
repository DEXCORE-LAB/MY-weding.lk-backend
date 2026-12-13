package com.startmywedding.modules.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.email.EmailService;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.user.service.VendorAccountService;
import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.service.VendorApplicationReviewService;
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;

/**
 * Approve and reject on a real MySQL (skipped if Docker isn't running): the three statuses always agree.
 * NOT_SUPPORTED so each service call really commits; reads go through JdbcTemplate.
 * The real email listener runs too (EmailService mocked): one email per review, only after the commit.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, UserService.class, VendorAccountService.class, VendorApplicationReviewService.class,
        AdminVendorApplicationService.class, VendorReviewEmailListener.class, AdminVendorReviewDbTest.Config.class })
@TestPropertySource(properties = "app.frontend-url=http://localhost:5173")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class AdminVendorReviewDbTest {

    private static final String ALREADY_REVIEWED = "APPLICATION_ALREADY_REVIEWED";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TestConfiguration
    static class Config {
        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Autowired
    private AdminVendorApplicationService service;

    @Autowired
    private UserService userService;

    @Autowired
    private VendorAccountService vendorAccountService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    @MockitoBean
    private ApplicationProofStorage proofStorage;

    @MockitoBean
    private EmailService emailService;

    private final ExecutorService threads = Executors.newFixedThreadPool(2);
    private JdbcTemplate jdbc;
    private Long firstAdmin;
    private Long secondAdmin;
    private Long userId;
    private Long applicationId;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        firstAdmin = newUser(Role.ADMIN);
        secondAdmin = newUser(Role.ADMIN);
        userId = newUser(Role.VENDOR);
        userService.markEmailVerified(userId);
        vendorAccountService.submitApplication(userId);
        jdbc.update("""
                INSERT INTO vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                SELECT ?, id, 'Lotus Studio', 'COLOMBO', 'PENDING', NOW(6), NOW(6)
                FROM vendor_category WHERE code = 'PHOTOGRAPHER'""", userId);
        jdbc.update("""
                INSERT INTO vendor_application (vendor_id, submitted_at, social_link, status, created_at, updated_at)
                SELECT id, NOW(6), 'https://facebook.com/lotus', 'PENDING', NOW(6), NOW(6)
                FROM vendor WHERE user_id = ?""", userId);
        applicationId = jdbc.queryForObject("""
                SELECT a.id FROM vendor_application a JOIN vendor v ON v.id = a.vendor_id
                WHERE v.user_id = ?""", Long.class, userId);
    }

    @AfterEach
    void stopThreads() {
        threads.shutdownNow();
    }

    @Test
    void approveChangesAllThreeStatuses() {
        service.approve(applicationId, firstAdmin);

        assertAllStatuses("APPROVED");
        Map<String, Object> row = applicationRow();
        assertThat(((Number) row.get("reviewed_by")).longValue()).isEqualTo(firstAdmin);
        assertThat(row.get("reviewed_at")).isNotNull();
        assertThat(row.get("rejection_reason")).isNull();
        assertThat(row.get("rejection_note")).isNull();
        verify(emailService).send(eq(vendorEmail()), eq(VendorReviewEmailListener.APPROVED_SUBJECT),
                eq("vendor-approved"), anyMap());
    }

    @Test
    void rejectChangesAllThreeStatusesAndSavesTheReasons() {
        service.reject(applicationId, firstAdmin, Set.of(RejectionReason.OTHER, RejectionReason.DOCUMENT_UNCLEAR),
                "  Please rename the page  ");

        assertAllStatuses("REJECTED");
        Map<String, Object> row = applicationRow();
        assertThat(row.get("rejection_reason")).isEqualTo("DOCUMENT_UNCLEAR,OTHER");
        assertThat(row.get("rejection_note")).isEqualTo("Please rename the page");
        assertThat(((Number) row.get("reviewed_by")).longValue()).isEqualTo(firstAdmin);

        // The email has what was saved: reasons in enum order, the trimmed note
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService).send(eq(vendorEmail()), eq(VendorReviewEmailListener.REJECTED_SUBJECT),
                eq("vendor-rejected"), model.capture());
        assertThat(model.getValue()).containsEntry("reasons", List.of(RejectionReason.DOCUMENT_UNCLEAR.emailText(),
                RejectionReason.OTHER.emailText())).containsEntry("note", "Please rename the page");
    }

    @Test
    void allReasonsAndTheLongestNoteFit() {
        service.reject(applicationId, firstAdmin, List.of(RejectionReason.values()), "x".repeat(500));

        assertThat((String) applicationRow().get("rejection_note")).hasSize(500);
        assertThat(RejectionReason.fromColumn((String) applicationRow().get("rejection_reason")))
                .containsExactly(RejectionReason.values());
    }

    @Test
    void secondReviewIsRefusedAndChangesNothing() {
        service.approve(applicationId, firstAdmin);

        assertConflict(() -> service.reject(applicationId, secondAdmin, Set.of(RejectionReason.DOCUMENT_INVALID),
                null), ALREADY_REVIEWED);
        assertConflict(() -> service.approve(applicationId, secondAdmin), ALREADY_REVIEWED);

        assertAllStatuses("APPROVED");
        assertThat(((Number) applicationRow().get("reviewed_by")).longValue()).isEqualTo(firstAdmin);
        assertThat(applicationRow().get("rejection_reason")).isNull();
        // Only the first review's email
        verify(emailService, times(1)).send(anyString(), anyString(), anyString(), anyMap());
    }

    // One approves and one rejects at the same moment; who wins is random
    @RepeatedTest(5)
    void twoAdminsAtOnceExactlyOneWins() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        Future<String> approve = threads.submit(outcome(start, () -> service.approve(applicationId, firstAdmin)));
        Future<String> reject = threads.submit(outcome(start, () -> service.reject(applicationId, secondAdmin,
                Set.of(RejectionReason.DOCUMENT_INVALID), null)));
        start.countDown();

        String approveResult = approve.get(30, TimeUnit.SECONDS);
        String rejectResult = reject.get(30, TimeUnit.SECONDS);

        assertThat(List.of(approveResult, rejectResult)).containsExactlyInAnyOrder("OK", ALREADY_REVIEWED);
        boolean approved = approveResult.equals("OK");
        assertAllStatuses(approved ? "APPROVED" : "REJECTED");
        assertThat(((Number) applicationRow().get("reviewed_by")).longValue())
                .isEqualTo(approved ? firstAdmin : secondAdmin);
        // The vendor gets the winner's email only
        verify(emailService, times(1)).send(anyString(), anyString(), anyString(), anyMap());
        verify(emailService).send(eq(vendorEmail()), eq(approved
                ? VendorReviewEmailListener.APPROVED_SUBJECT
                : VendorReviewEmailListener.REJECTED_SUBJECT), anyString(), anyMap());
    }

    // The first admin's transaction is still open, so the overlap is certain here
    @Test
    void secondAdminWaitsForTheFirstAndThenGets409() throws Exception {
        CountDownLatch start = new CountDownLatch(0);
        Future<String> second = new TransactionTemplate(transactionManager).execute(status -> {
            service.approve(applicationId, firstAdmin);
            // Not committed yet, so no email yet
            verifyNoInteractions(emailService);
            Future<String> waiting = threads.submit(outcome(start, () -> service.reject(applicationId, secondAdmin,
                    Set.of(RejectionReason.DOCUMENT_INVALID), null)));
            assertThatThrownBy(() -> waiting.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
            return waiting;
        });

        assertThat(second.get(30, TimeUnit.SECONDS)).isEqualTo(ALREADY_REVIEWED);
        assertAllStatuses("APPROVED");
        verify(emailService, times(1)).send(anyString(), anyString(), anyString(), anyMap());
        verify(emailService).send(any(), eq(VendorReviewEmailListener.APPROVED_SUBJECT), any(), any());
    }

    @Test
    void accountNotPendingRollsEverythingBack() {
        jdbc.update("UPDATE users SET vendor_status = 'REJECTED' WHERE id = ?", userId);

        assertConflict(() -> service.approve(applicationId, firstAdmin), "VENDOR_STATUS_CONFLICT");

        assertThat(applicationRow().get("status")).isEqualTo("PENDING");
        assertThat(applicationRow().get("reviewed_by")).isNull();
        assertThat(vendorStatus()).isEqualTo("PENDING");
        assertThat(accountStatus()).isEqualTo("REJECTED");
        verifyNoInteractions(emailService);
    }

    @Test
    void vendorRowNotPendingRollsEverythingBack() {
        jdbc.update("UPDATE vendor SET status = 'SUSPENDED' WHERE user_id = ?", userId);

        assertConflict(() -> service.approve(applicationId, firstAdmin), "VENDOR_STATUS_CONFLICT");

        assertThat(applicationRow().get("status")).isEqualTo("PENDING");
        assertThat(vendorStatus()).isEqualTo("SUSPENDED");
        assertThat(accountStatus()).isEqualTo("PENDING_REVIEW");
        verifyNoInteractions(emailService);
    }

    @Test
    void unknownApplicationIsNotFound() {
        assertThatThrownBy(() -> service.approve(999_999L, firstAdmin))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Application not found");
        verifyNoInteractions(emailService);
    }

    // ---- Helpers ----

    // "OK", or the 409 code; any other error fails the test through Future.get
    private static Callable<String> outcome(CountDownLatch start, Runnable review) {
        return () -> {
            start.await();
            try {
                review.run();
                return "OK";
            } catch (DuplicateResourceException ex) {
                return ex.getCode();
            }
        };
    }

    private static void assertConflict(Runnable review, String code) {
        assertThatThrownBy(review::run).isInstanceOfSatisfying(DuplicateResourceException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(code));
    }

    private void assertAllStatuses(String expected) {
        assertThat(applicationRow().get("status")).isEqualTo(expected);
        assertThat(vendorStatus()).isEqualTo(expected);
        assertThat(accountStatus()).isEqualTo(expected);
    }

    private Map<String, Object> applicationRow() {
        return jdbc.queryForMap("SELECT * FROM vendor_application WHERE id = ?", applicationId);
    }

    private String vendorStatus() {
        return jdbc.queryForObject("SELECT status FROM vendor WHERE user_id = ?", String.class, userId);
    }

    private String vendorEmail() {
        return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
    }

    private String accountStatus() {
        return jdbc.queryForObject("SELECT vendor_status FROM users WHERE id = ?", String.class, userId);
    }

    private Long newUser(Role role) {
        return userService.createUser(UUID.randomUUID() + "@example.com", "Password123", "Test User", null, role)
                .id();
    }
}
