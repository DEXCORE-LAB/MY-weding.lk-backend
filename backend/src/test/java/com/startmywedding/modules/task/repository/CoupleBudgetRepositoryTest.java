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
import com.startmywedding.modules.task.entity.CoupleBudget;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so a mismatch between CoupleBudget and its table fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class CoupleBudgetRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private CoupleBudgetRepository coupleBudgetRepository;

    @Test
    void savesBudgetAndFindsItByCouple() {
        Long coupleId = insertUser();
        coupleBudgetRepository.saveAndFlush(newBudget(coupleId, "2500000.00"));
        entityManager.clear();

        CoupleBudget found = coupleBudgetRepository.findByCoupleUserId(coupleId).orElseThrow();
        assertThat(found.getTotalBudget()).isEqualByComparingTo("2500000.00");
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(coupleBudgetRepository.findByCoupleUserId(insertUser())).isEmpty();
    }

    @Test
    void secondBudgetForTheSameCoupleIsRejected() {
        Long coupleId = insertUser();
        coupleBudgetRepository.saveAndFlush(newBudget(coupleId, "1000000.00"));

        assertThatThrownBy(() -> coupleBudgetRepository.saveAndFlush(newBudget(coupleId, "2000000.00")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void negativeTotalIsRejected() {
        CoupleBudget budget = newBudget(insertUser(), "-1.00");

        assertThatThrownBy(() -> coupleBudgetRepository.saveAndFlush(budget))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void zeroTotalIsAllowed() {
        assertThat(coupleBudgetRepository.saveAndFlush(newBudget(insertUser(), "0.00")).getId()).isNotNull();
    }

    @Test
    void deletingTheUserDeletesTheirBudget() {
        Long coupleId = insertUser();
        coupleBudgetRepository.saveAndFlush(newBudget(coupleId, "1000000.00"));
        entityManager.clear();

        entityManager.createNativeQuery("delete from users where id = :id")
                .setParameter("id", coupleId)
                .executeUpdate();

        assertThat(coupleBudgetRepository.findByCoupleUserId(coupleId)).isEmpty();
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

    private CoupleBudget newBudget(Long coupleId, String total) {
        CoupleBudget budget = new CoupleBudget();
        budget.setCoupleUserId(coupleId);
        budget.setTotalBudget(new BigDecimal(total));
        return budget;
    }
}
