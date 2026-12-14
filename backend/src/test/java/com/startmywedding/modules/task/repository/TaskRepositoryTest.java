package com.startmywedding.modules.task.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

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
import com.startmywedding.modules.task.entity.Task;
import com.startmywedding.modules.task.entity.TaskStatus;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so a mismatch between Task and its table fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class TaskRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TaskRepository taskRepository;

    @Test
    void savesTaskWithAllFieldsAndReadsItBack() {
        Long coupleId = insertUser("COUPLE");
        Long categoryId = categoryId("PHOTOGRAPHER");
        Long packageId = insertPackage(categoryId);
        Task task = newTask(coupleId, "Book a photographer", TaskStatus.AWAITING_PAYMENT);
        task.setVendorCategoryId(categoryId);
        task.setSelectedVendorPackageId(packageId);
        task.setSelectedPrice(new BigDecimal("150000.00"));
        task.setEstimatedCost(new BigDecimal("175000.50"));
        task.setDueDate(LocalDate.of(2027, 3, 15));
        task.setDisplayOrder(2);
        task.setDefaultTask(true);
        taskRepository.saveAndFlush(task);
        entityManager.clear();

        Task found = taskRepository.findById(task.getId()).orElseThrow();
        assertThat(found.getCoupleUserId()).isEqualTo(coupleId);
        assertThat(found.getTitle()).isEqualTo("Book a photographer");
        assertThat(found.getVendorCategoryId()).isEqualTo(categoryId);
        assertThat(found.getStatus()).isEqualTo(TaskStatus.AWAITING_PAYMENT);
        assertThat(found.getSelectedVendorPackageId()).isEqualTo(packageId);
        assertThat(found.getSelectedPrice()).isEqualByComparingTo("150000.00");
        assertThat(found.getEstimatedCost()).isEqualByComparingTo("175000.50");
        assertThat(found.getDueDate()).isEqualTo(LocalDate.of(2027, 3, 15));
        assertThat(found.getDisplayOrder()).isEqualTo(2);
        assertThat(found.isDefaultTask()).isTrue();
        assertThat(found.getExternalVendorName()).isNull();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void newTaskStartsWithNoVendor() {
        Task task = new Task();
        task.setCoupleUserId(insertUser("COUPLE"));
        task.setTitle("Buy the rings");
        taskRepository.saveAndFlush(task);
        entityManager.clear();

        Task found = taskRepository.findById(task.getId()).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(TaskStatus.NO_VENDOR);
        assertThat(found.isDefaultTask()).isFalse();
    }

    @Test
    void statusIsStoredAsText() {
        Task task = taskRepository.saveAndFlush(
                newTask(insertUser("COUPLE"), "Book a caterer", TaskStatus.AWAITING_PAYMENT));

        Object stored = entityManager.createNativeQuery("select status from task where id = :id")
                .setParameter("id", task.getId())
                .getSingleResult();

        assertThat(stored).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void tasksAreFoundByCoupleInDisplayOrder() {
        Long coupleId = insertUser("COUPLE");
        taskRepository.saveAndFlush(ordered(coupleId, "Send invitations", 20));
        taskRepository.saveAndFlush(ordered(coupleId, "Book a reception hall", 1));
        taskRepository.saveAndFlush(ordered(coupleId, "Buy the rings", 19));
        taskRepository.saveAndFlush(ordered(insertUser("COUPLE"), "Other couple's task", 0));

        assertThat(taskRepository.findByCoupleUserIdOrderByDisplayOrderAscIdAsc(coupleId))
                .extracting(Task::getTitle)
                .containsExactly("Book a reception hall", "Buy the rings", "Send invitations");
    }

    @Test
    void externalVendorWithoutNameIsRejected() {
        Task task = newTask(insertUser("COUPLE"), "Book wedding transport", TaskStatus.EXTERNAL_VENDOR);
        task.setExternalPrice(new BigDecimal("25000.00"));

        assertThatThrownBy(() -> taskRepository.saveAndFlush(task))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void externalFieldsOnANoVendorTaskAreRejected() {
        Task task = newTask(insertUser("COUPLE"), "Book wedding transport", TaskStatus.NO_VENDOR);
        task.setExternalPrice(new BigDecimal("25000.00"));

        assertThatThrownBy(() -> taskRepository.saveAndFlush(task))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void externalVendorTaskIsAllowed() {
        Task task = external(insertUser("COUPLE"), TaskStatus.EXTERNAL_VENDOR, "25000.00");

        assertThat(taskRepository.saveAndFlush(task).getId()).isNotNull();
    }

    @Test
    void completedTaskKeepsItsExternalVendor() {
        Task task = external(insertUser("COUPLE"), TaskStatus.COMPLETED, "25000.00");
        taskRepository.saveAndFlush(task);
        entityManager.clear();

        Task found = taskRepository.findById(task.getId()).orElseThrow();
        assertThat(found.getExternalVendorName()).isEqualTo("Lanka Wedding Cars");
        assertThat(found.getExternalPrice()).isEqualByComparingTo("25000.00");
    }

    @Test
    void negativePriceIsRejected() {
        Task task = newTask(insertUser("COUPLE"), "Book a florist", TaskStatus.NO_VENDOR);
        task.setEstimatedCost(new BigDecimal("-1.00"));

        assertThatThrownBy(() -> taskRepository.saveAndFlush(task))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownCategoryIsRejected() {
        Task task = newTask(insertUser("COUPLE"), "Book a florist", TaskStatus.NO_VENDOR);
        task.setVendorCategoryId(999_999_999L);

        assertThatThrownBy(() -> taskRepository.saveAndFlush(task))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownPackageIsRejected() {
        Task task = newTask(insertUser("COUPLE"), "Book a florist", TaskStatus.AWAITING_VENDOR);
        task.setSelectedVendorPackageId(999_999_999L);

        assertThatThrownBy(() -> taskRepository.saveAndFlush(task))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownCoupleIsRejected() {
        Task task = newTask(999_999_999L, "Buy the rings", TaskStatus.NO_VENDOR);

        assertThatThrownBy(() -> taskRepository.saveAndFlush(task))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void budgetSumsFollowTheBudgetRules() {
        Long coupleId = insertUser("COUPLE");
        Long packageId = insertPackage(categoryId("CATERER"));
        taskRepository.saveAndFlush(selected(coupleId, packageId, TaskStatus.AWAITING_VENDOR, "100000.00"));
        taskRepository.saveAndFlush(selected(coupleId, packageId, TaskStatus.CONFIRMED, "200000.00"));
        taskRepository.saveAndFlush(selected(coupleId, packageId, TaskStatus.COMPLETED, "300000.00"));
        // Cancelled bookings don't count
        taskRepository.saveAndFlush(selected(coupleId, packageId, TaskStatus.CANCELLED, "400000.00"));
        taskRepository.saveAndFlush(external(coupleId, TaskStatus.EXTERNAL_VENDOR, "25000.00"));
        taskRepository.saveAndFlush(external(coupleId, TaskStatus.COMPLETED, "5000.00"));
        // Estimated cost is planning only
        Task planned = newTask(coupleId, "Buy the rings", TaskStatus.NO_VENDOR);
        planned.setEstimatedCost(new BigDecimal("90000.00"));
        taskRepository.saveAndFlush(planned);

        assertThat(taskRepository.sumSelectedPrices(coupleId)).isEqualByComparingTo("600000.00");
        assertThat(taskRepository.sumExternalPrices(coupleId)).isEqualByComparingTo("30000.00");
    }

    @Test
    void budgetSumsOnlyCountThatCouplesTasks() {
        Long packageId = insertPackage(categoryId("DECORATOR"));
        Long first = insertUser("COUPLE");
        Long second = insertUser("COUPLE");
        taskRepository.saveAndFlush(selected(first, packageId, TaskStatus.CONFIRMED, "100000.00"));
        taskRepository.saveAndFlush(external(first, TaskStatus.EXTERNAL_VENDOR, "10000.00"));
        taskRepository.saveAndFlush(selected(second, packageId, TaskStatus.CONFIRMED, "250000.00"));
        taskRepository.saveAndFlush(external(second, TaskStatus.COMPLETED, "40000.00"));

        assertThat(taskRepository.sumSelectedPrices(first)).isEqualByComparingTo("100000.00");
        assertThat(taskRepository.sumExternalPrices(first)).isEqualByComparingTo("10000.00");
        assertThat(taskRepository.sumSelectedPrices(second)).isEqualByComparingTo("250000.00");
        assertThat(taskRepository.sumExternalPrices(second)).isEqualByComparingTo("40000.00");
    }

    @Test
    void budgetSumsAreZeroWithoutTasks() {
        Long coupleId = insertUser("COUPLE");

        assertThat(taskRepository.sumSelectedPrices(coupleId)).isEqualByComparingTo("0");
        assertThat(taskRepository.sumExternalPrices(coupleId)).isEqualByComparingTo("0");
    }

    @Test
    void anotherCouplesTaskIsNotFound() {
        Long coupleId = insertUser("COUPLE");
        Task task = taskRepository.saveAndFlush(newTask(coupleId, "Buy the rings", TaskStatus.NO_VENDOR));

        assertThat(taskRepository.findByIdAndCoupleUserId(task.getId(), coupleId)).isPresent();
        assertThat(taskRepository.findByIdAndCoupleUserId(task.getId(), insertUser("COUPLE"))).isEmpty();
    }

    @Test
    void budgetSumsPerCategoryFollowTheBudgetRules() {
        Long coupleId = insertUser("COUPLE");
        Long food = insertBudgetCategory(coupleId, "Catering & cake");
        Long transport = insertBudgetCategory(coupleId, "Transport");
        Long packageId = insertPackage(categoryId("CATERER"));
        taskRepository.saveAndFlush(inCategory(selected(coupleId, packageId, TaskStatus.CONFIRMED, "200000.00"), food));
        taskRepository.saveAndFlush(inCategory(selected(coupleId, packageId, TaskStatus.AWAITING_VENDOR, "50000.00"), food));
        // Cancelled bookings don't count
        taskRepository.saveAndFlush(inCategory(selected(coupleId, packageId, TaskStatus.CANCELLED, "90000.00"), food));
        // No category: shows up under a null id
        taskRepository.saveAndFlush(selected(coupleId, packageId, TaskStatus.CONFIRMED, "10000.00"));
        taskRepository.saveAndFlush(inCategory(external(coupleId, TaskStatus.EXTERNAL_VENDOR, "25000.00"), transport));
        taskRepository.saveAndFlush(inCategory(external(coupleId, TaskStatus.COMPLETED, "5000.00"), transport));
        // Another couple's tasks don't count
        Long otherCouple = insertUser("COUPLE");
        taskRepository.saveAndFlush(selected(otherCouple, packageId, TaskStatus.CONFIRMED, "999.00"));

        List<CategoryAmount> selected = taskRepository.sumSelectedPricesByCategory(coupleId);
        assertThat(selected).hasSize(2);
        assertThat(totalFor(selected, food)).isEqualByComparingTo("250000.00");
        assertThat(totalFor(selected, null)).isEqualByComparingTo("10000.00");

        List<CategoryAmount> external = taskRepository.sumExternalPricesByCategory(coupleId);
        assertThat(external).hasSize(1);
        assertThat(totalFor(external, transport)).isEqualByComparingTo("30000.00");
    }

    @Test
    void deletingTheUserDeletesTheirTasks() {
        Long coupleId = insertUser("COUPLE");
        taskRepository.saveAndFlush(newTask(coupleId, "Buy the rings", TaskStatus.NO_VENDOR));
        taskRepository.saveAndFlush(newTask(coupleId, "Send invitations", TaskStatus.NO_VENDOR));
        entityManager.clear();

        entityManager.createNativeQuery("delete from users where id = :id")
                .setParameter("id", coupleId)
                .executeUpdate();

        assertThat(taskRepository.findByCoupleUserIdOrderByDisplayOrderAscIdAsc(coupleId)).isEmpty();
    }

    // Plain SQL so this test doesn't depend on the user module.
    private Long insertUser(String role) {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', :role, 'Test User', now(6), now(6))
                """)
                .setParameter("role", role)
                .executeUpdate();
        return lastInsertId();
    }

    // Seeded by Flyway, found by code.
    private Long categoryId(String code) {
        return ((Number) entityManager.createNativeQuery("select id from vendor_category where code = :code")
                .setParameter("code", code)
                .getSingleResult()).longValue();
    }

    // Plain SQL so this test doesn't depend on the vendor module.
    private Long insertPackage(Long categoryId) {
        Long vendorUserId = insertUser("VENDOR");
        entityManager.createNativeQuery("""
                insert into vendor (user_id, category_id, business_name, district, created_at, updated_at)
                values (:userId, :categoryId, 'Test Vendor', 'COLOMBO', now(6), now(6))
                """)
                .setParameter("userId", vendorUserId)
                .setParameter("categoryId", categoryId)
                .executeUpdate();
        Long vendorId = lastInsertId();
        entityManager.createNativeQuery("""
                insert into vendor_package (vendor_id, name, price, advance_percent, visibility, created_at, updated_at)
                values (:vendorId, 'Test Package', 150000.00, 10, 'PUBLIC', now(6), now(6))
                """)
                .setParameter("vendorId", vendorId)
                .executeUpdate();
        return lastInsertId();
    }

    private Long lastInsertId() {
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }

    private Task newTask(Long coupleId, String title, TaskStatus status) {
        Task task = new Task();
        task.setCoupleUserId(coupleId);
        task.setTitle(title);
        task.setStatus(status);
        return task;
    }

    private Task ordered(Long coupleId, String title, int displayOrder) {
        Task task = newTask(coupleId, title, TaskStatus.NO_VENDOR);
        task.setDisplayOrder(displayOrder);
        return task;
    }

    private Task selected(Long coupleId, Long packageId, TaskStatus status, String price) {
        Task task = newTask(coupleId, "Booked task", status);
        task.setSelectedVendorPackageId(packageId);
        task.setSelectedPrice(new BigDecimal(price));
        return task;
    }

    // Plain SQL keeps this test about the task table.
    private Long insertBudgetCategory(Long coupleId, String name) {
        entityManager.createNativeQuery("""
                insert into budget_category (couple_user_id, name, created_at, updated_at)
                values (:coupleId, :name, now(6), now(6))
                """)
                .setParameter("coupleId", coupleId)
                .setParameter("name", name)
                .executeUpdate();
        return lastInsertId();
    }

    private static Task inCategory(Task task, Long budgetCategoryId) {
        task.setBudgetCategoryId(budgetCategoryId);
        return task;
    }

    private static BigDecimal totalFor(List<CategoryAmount> amounts, Long budgetCategoryId) {
        return amounts.stream()
                .filter(a -> Objects.equals(a.getBudgetCategoryId(), budgetCategoryId))
                .findFirst()
                .orElseThrow()
                .getTotal();
    }

    private Task external(Long coupleId, TaskStatus status, String price) {
        Task task = newTask(coupleId, "Book wedding transport", status);
        task.setExternalVendorName("Lanka Wedding Cars");
        task.setExternalVendorContact("+94771234567");
        task.setExternalPrice(new BigDecimal(price));
        return task;
    }
}
