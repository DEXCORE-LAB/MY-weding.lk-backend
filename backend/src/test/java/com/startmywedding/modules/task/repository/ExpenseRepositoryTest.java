package com.startmywedding.modules.task.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.entity.Expense;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so a mismatch between Expense and its table fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class ExpenseRepositoryTest {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("paidOn"), Sort.Order.desc("id"));

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private BudgetCategoryRepository budgetCategoryRepository;

    @Test
    void savesExpenseAndReadsItBack() {
        Long coupleId = insertUser();
        Long categoryId = category(coupleId, "Homecoming");
        Expense expense = newExpense(coupleId, categoryId, "12500.75");
        expense.setPaidOn(LocalDate.of(2027, 2, 10));
        expense.setNote("Paid in cash");
        expenseRepository.saveAndFlush(expense);
        entityManager.clear();

        Expense found = expenseRepository.findById(expense.getId()).orElseThrow();
        assertThat(found.getCoupleUserId()).isEqualTo(coupleId);
        assertThat(found.getBudgetCategoryId()).isEqualTo(categoryId);
        assertThat(found.getTitle()).isEqualTo("Homecoming clothes");
        assertThat(found.getAmount()).isEqualByComparingTo("12500.75");
        assertThat(found.getPaidOn()).isEqualTo(LocalDate.of(2027, 2, 10));
        assertThat(found.getNote()).isEqualTo("Paid in cash");
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void zeroAmountIsRejected() {
        Long coupleId = insertUser();
        Expense expense = newExpense(coupleId, category(coupleId, "Other"), "0.00");

        assertThatThrownBy(() -> expenseRepository.saveAndFlush(expense))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void negativeAmountIsRejected() {
        Long coupleId = insertUser();
        Expense expense = newExpense(coupleId, category(coupleId, "Other"), "-5.00");

        assertThatThrownBy(() -> expenseRepository.saveAndFlush(expense))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownCategoryIsRejected() {
        Expense expense = newExpense(insertUser(), 999_999_999L, "100.00");

        assertThatThrownBy(() -> expenseRepository.saveAndFlush(expense))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anotherCouplesExpenseIsNotFound() {
        Long coupleId = insertUser();
        Expense expense = expenseRepository.saveAndFlush(newExpense(coupleId, category(coupleId, "Other"), "100.00"));

        assertThat(expenseRepository.findByIdAndCoupleUserId(expense.getId(), coupleId)).isPresent();
        assertThat(expenseRepository.findByIdAndCoupleUserId(expense.getId(), insertUser())).isEmpty();
    }

    @Test
    void expensesArePagedPerCoupleNewestFirst() {
        Long coupleId = insertUser();
        Long categoryId = category(coupleId, "Other");
        expenseRepository.saveAndFlush(paidOn(coupleId, categoryId, "Old", LocalDate.of(2027, 1, 1)));
        expenseRepository.saveAndFlush(paidOn(coupleId, categoryId, "New", LocalDate.of(2027, 3, 1)));
        expenseRepository.saveAndFlush(paidOn(coupleId, categoryId, "Middle", LocalDate.of(2027, 2, 1)));
        Long otherCouple = insertUser();
        expenseRepository.saveAndFlush(paidOn(otherCouple, category(otherCouple, "Other"), "Not mine",
                LocalDate.of(2027, 4, 1)));

        Page<Expense> firstPage = expenseRepository.findByCoupleUserId(coupleId, PageRequest.of(0, 2, NEWEST_FIRST));

        assertThat(firstPage.getContent()).extracting(Expense::getTitle).containsExactly("New", "Middle");
        assertThat(firstPage.getTotalElements()).isEqualTo(3);
        assertThat(firstPage.getTotalPages()).isEqualTo(2);
    }

    @Test
    void expensesCanBeFilteredByCategory() {
        Long coupleId = insertUser();
        Long homecoming = category(coupleId, "Homecoming");
        Long honeymoon = category(coupleId, "Honeymoon");
        expenseRepository.saveAndFlush(paidOn(coupleId, homecoming, "Clothes", LocalDate.of(2027, 1, 1)));
        expenseRepository.saveAndFlush(paidOn(coupleId, honeymoon, "Hotel", LocalDate.of(2027, 1, 2)));

        Page<Expense> page = expenseRepository.findByCoupleUserIdAndBudgetCategoryId(coupleId, honeymoon,
                PageRequest.of(0, 20, NEWEST_FIRST));

        assertThat(page.getContent()).extracting(Expense::getTitle).containsExactly("Hotel");
    }

    @Test
    void knowsWhetherACategoryHasExpenses() {
        Long coupleId = insertUser();
        Long used = category(coupleId, "Homecoming");
        Long empty = category(coupleId, "Honeymoon");
        expenseRepository.saveAndFlush(newExpense(coupleId, used, "100.00"));

        assertThat(expenseRepository.existsByBudgetCategoryId(used)).isTrue();
        assertThat(expenseRepository.existsByBudgetCategoryId(empty)).isFalse();
    }

    @Test
    void amountsAreSummedPerCoupleAndPerCategory() {
        Long coupleId = insertUser();
        Long homecoming = category(coupleId, "Homecoming");
        Long honeymoon = category(coupleId, "Honeymoon");
        expenseRepository.saveAndFlush(newExpense(coupleId, homecoming, "1000.50"));
        expenseRepository.saveAndFlush(newExpense(coupleId, homecoming, "2000.00"));
        expenseRepository.saveAndFlush(newExpense(coupleId, honeymoon, "50000.00"));
        Long otherCouple = insertUser();
        expenseRepository.saveAndFlush(newExpense(otherCouple, category(otherCouple, "Other"), "777.00"));

        assertThat(expenseRepository.sumAmounts(coupleId)).isEqualByComparingTo("53000.50");
        assertThat(expenseRepository.sumAmounts(insertUser())).isEqualByComparingTo("0");

        List<CategoryAmount> perCategory = expenseRepository.sumAmountsByCategory(coupleId);
        assertThat(perCategory).hasSize(2);
        assertThat(totalFor(perCategory, homecoming)).isEqualByComparingTo("3000.50");
        assertThat(totalFor(perCategory, honeymoon)).isEqualByComparingTo("50000.00");
    }

    @Test
    void deletingTheUserDeletesTheirExpensesAndCategories() {
        Long coupleId = insertUser();
        Long categoryId = category(coupleId, "Other");
        Expense expense = expenseRepository.saveAndFlush(newExpense(coupleId, categoryId, "100.00"));
        entityManager.clear();

        entityManager.createNativeQuery("delete from users where id = :id")
                .setParameter("id", coupleId)
                .executeUpdate();

        assertThat(expenseRepository.findById(expense.getId())).isEmpty();
        assertThat(budgetCategoryRepository.findById(categoryId)).isEmpty();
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

    private Long category(Long coupleId, String name) {
        BudgetCategory category = new BudgetCategory();
        category.setCoupleUserId(coupleId);
        category.setName(name);
        return budgetCategoryRepository.saveAndFlush(category).getId();
    }

    private Expense newExpense(Long coupleId, Long categoryId, String amount) {
        Expense expense = new Expense();
        expense.setCoupleUserId(coupleId);
        expense.setBudgetCategoryId(categoryId);
        expense.setTitle("Homecoming clothes");
        expense.setAmount(new BigDecimal(amount));
        return expense;
    }

    private Expense paidOn(Long coupleId, Long categoryId, String title, LocalDate date) {
        Expense expense = newExpense(coupleId, categoryId, "100.00");
        expense.setTitle(title);
        expense.setPaidOn(date);
        return expense;
    }

    private static BigDecimal totalFor(List<CategoryAmount> amounts, Long categoryId) {
        return amounts.stream()
                .filter(a -> categoryId.equals(a.getBudgetCategoryId()))
                .findFirst()
                .orElseThrow()
                .getTotal();
    }
}
