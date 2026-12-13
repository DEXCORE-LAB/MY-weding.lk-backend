package com.startmywedding.modules.task.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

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
import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.entity.Task;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so a mismatch between BudgetCategory and its table fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class BudgetCategoryRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private BudgetCategoryRepository budgetCategoryRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Test
    void savesCategoryAndReadsItBack() {
        Long coupleId = insertUser();
        BudgetCategory category = newCategory(coupleId, "Venue & reception", "750000.00");
        category.setDisplayOrder(1);
        budgetCategoryRepository.saveAndFlush(category);
        entityManager.clear();

        BudgetCategory found = budgetCategoryRepository.findById(category.getId()).orElseThrow();
        assertThat(found.getCoupleUserId()).isEqualTo(coupleId);
        assertThat(found.getName()).isEqualTo("Venue & reception");
        assertThat(found.getPlannedAmount()).isEqualByComparingTo("750000.00");
        assertThat(found.getDisplayOrder()).isEqualTo(1);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void plannedAmountStartsAtZero() {
        BudgetCategory category = new BudgetCategory();
        category.setCoupleUserId(insertUser());
        category.setName("Transport");
        budgetCategoryRepository.saveAndFlush(category);
        entityManager.clear();

        assertThat(budgetCategoryRepository.findById(category.getId()).orElseThrow().getPlannedAmount())
                .isEqualByComparingTo("0");
    }

    @Test
    void negativePlannedAmountIsRejected() {
        BudgetCategory category = newCategory(insertUser(), "Transport", "-0.01");

        assertThatThrownBy(() -> budgetCategoryRepository.saveAndFlush(category))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameNameTwiceForOneCoupleIsRejected() {
        Long coupleId = insertUser();
        budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Homecoming", "0"));

        assertThatThrownBy(() -> budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Homecoming", "0")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameNameInAnotherCaseIsRejected() {
        Long coupleId = insertUser();
        budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Homecoming", "0"));

        assertThatThrownBy(() -> budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "HOMECOMING", "0")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void twoCouplesMayUseTheSameName() {
        budgetCategoryRepository.saveAndFlush(newCategory(insertUser(), "Homecoming", "0"));

        BudgetCategory other = budgetCategoryRepository.saveAndFlush(newCategory(insertUser(), "Homecoming", "0"));

        assertThat(other.getId()).isNotNull();
    }

    @Test
    void nameCheckIgnoresCaseAndOnlyLooksAtThatCouple() {
        Long coupleId = insertUser();
        Long otherCoupleId = insertUser();
        BudgetCategory saved = budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Homecoming", "0"));

        assertThat(budgetCategoryRepository.existsByCoupleUserIdAndNameIgnoreCase(coupleId, "homecoming")).isTrue();
        assertThat(budgetCategoryRepository.existsByCoupleUserIdAndNameIgnoreCase(coupleId, "Honeymoon")).isFalse();
        assertThat(budgetCategoryRepository.existsByCoupleUserIdAndNameIgnoreCase(otherCoupleId, "Homecoming"))
                .isFalse();
        // Renaming a category to its own name isn't a clash
        assertThat(budgetCategoryRepository.existsByCoupleUserIdAndNameIgnoreCaseAndIdNot(
                coupleId, "HOMECOMING", saved.getId())).isFalse();
        assertThat(budgetCategoryRepository.existsByCoupleUserIdAndNameIgnoreCaseAndIdNot(
                coupleId, "HOMECOMING", saved.getId() + 1)).isTrue();
    }

    @Test
    void anotherCouplesCategoryIsNotFound() {
        Long coupleId = insertUser();
        BudgetCategory category = budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Transport", "0"));

        assertThat(budgetCategoryRepository.findByIdAndCoupleUserId(category.getId(), coupleId)).isPresent();
        assertThat(budgetCategoryRepository.findByIdAndCoupleUserId(category.getId(), insertUser())).isEmpty();
    }

    @Test
    void categoriesAreFoundByCoupleInDisplayOrder() {
        Long coupleId = insertUser();
        budgetCategoryRepository.saveAndFlush(ordered(coupleId, "Honeymoon", 12));
        budgetCategoryRepository.saveAndFlush(ordered(coupleId, "Venue & reception", 1));
        budgetCategoryRepository.saveAndFlush(ordered(insertUser(), "Other couple's category", 0));

        assertThat(budgetCategoryRepository.findByCoupleUserIdOrderByDisplayOrderAscIdAsc(coupleId))
                .extracting(BudgetCategory::getName)
                .containsExactly("Venue & reception", "Honeymoon");
    }

    @Test
    void plannedAmountsAreSummedPerCouple() {
        Long coupleId = insertUser();
        budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Venue & reception", "750000.00"));
        budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Transport", "50000.50"));
        budgetCategoryRepository.saveAndFlush(newCategory(insertUser(), "Transport", "99999.00"));

        assertThat(budgetCategoryRepository.sumPlannedAmounts(coupleId)).isEqualByComparingTo("800000.50");
        assertThat(budgetCategoryRepository.sumPlannedAmounts(insertUser())).isEqualByComparingTo("0");
    }

    @Test
    void deletingACategoryLeavesItsTasksUncategorised() {
        Long coupleId = insertUser();
        BudgetCategory category = budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Transport", "0"));
        Task task = new Task();
        task.setCoupleUserId(coupleId);
        task.setTitle("Book wedding transport");
        task.setBudgetCategoryId(category.getId());
        taskRepository.saveAndFlush(task);
        entityManager.clear();

        budgetCategoryRepository.deleteById(category.getId());
        budgetCategoryRepository.flush();
        entityManager.clear();

        Task found = taskRepository.findById(task.getId()).orElseThrow();
        assertThat(found.getBudgetCategoryId()).isNull();
    }

    @Test
    void unknownBudgetCategoryOnATaskIsRejected() {
        Task task = new Task();
        task.setCoupleUserId(insertUser());
        task.setTitle("Book wedding transport");
        task.setBudgetCategoryId(999_999_999L);

        assertThatThrownBy(() -> taskRepository.saveAndFlush(task))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingTheUserDeletesTheirCategories() {
        Long coupleId = insertUser();
        budgetCategoryRepository.saveAndFlush(newCategory(coupleId, "Transport", "0"));
        entityManager.clear();

        entityManager.createNativeQuery("delete from users where id = :id")
                .setParameter("id", coupleId)
                .executeUpdate();

        assertThat(budgetCategoryRepository.findByCoupleUserIdOrderByDisplayOrderAscIdAsc(coupleId)).isEmpty();
    }

    // Plain SQL so this test doesn't depend on the user module.
    private Long insertUser() {
        entityManager.createNativeQuery("""
                insert into users (email, password_hash, role, full_name, created_at, updated_at)
                values (concat(uuid(), '@example.com'), 'hash', 'COUPLE', 'Test User', now(6), now(6))
                """)
                .executeUpdate();
        return ((Number) entityManager.createNativeQuery("select last_insert_id()").getSingleResult()).longValue();
    }

    private BudgetCategory newCategory(Long coupleId, String name, String planned) {
        BudgetCategory category = new BudgetCategory();
        category.setCoupleUserId(coupleId);
        category.setName(name);
        category.setPlannedAmount(new BigDecimal(planned));
        return category;
    }

    private BudgetCategory ordered(Long coupleId, String name, int displayOrder) {
        BudgetCategory category = newCategory(coupleId, name, "0");
        category.setDisplayOrder(displayOrder);
        return category;
    }
}
