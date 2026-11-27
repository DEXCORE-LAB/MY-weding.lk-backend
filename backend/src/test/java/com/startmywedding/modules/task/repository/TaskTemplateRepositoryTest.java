package com.startmywedding.modules.task.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.task.entity.TaskTemplate;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations (incl. the template seed) in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so a mismatch between TaskTemplate and its table fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class TaskTemplateRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TaskTemplateRepository taskTemplateRepository;

    @Test
    void seedHasAllTemplatesInDisplayOrder() {
        List<TaskTemplate> templates = taskTemplateRepository.findAllByOrderByDisplayOrderAsc();

        assertThat(templates).hasSize(23);
        assertThat(templates).extracting(TaskTemplate::getDisplayOrder)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 23).boxed().toList());
        assertThat(templates.get(0).getTitle()).isEqualTo("Book a reception hall");
        assertThat(templates.get(22).getTitle()).isEqualTo("Plan the honeymoon");
        assertThat(templates.get(0).getCreatedAt()).isNotNull();
    }

    @Test
    void sixteenVendorTasksEachHaveTheirOwnCategory() {
        List<TaskTemplate> templates = taskTemplateRepository.findAllByOrderByDisplayOrderAsc();

        List<Long> categoryIds = templates.stream()
                .map(TaskTemplate::getVendorCategoryId)
                .filter(id -> id != null)
                .toList();
        assertThat(categoryIds).hasSize(16).doesNotHaveDuplicates();
        assertThat(templates.subList(16, 23)).allMatch(t -> t.getVendorCategoryId() == null);
    }

    @Test
    void vendorTasksPointToTheRightCategoryCode() {
        // Plain SQL so this test doesn't depend on the vendor module.
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                select t.title, c.code from task_template t
                join vendor_category c on c.id = t.vendor_category_id
                where t.display_order in (1, 9, 16)
                order by t.display_order
                """)
                .getResultList();

        assertThat(rows).extracting(r -> r[0] + "=" + r[1]).containsExactly(
                "Book a reception hall=RECEPTION_HALL",
                "Order the wedding cake=WEDDING_CAKE",
                "Consult a wedding astrologer=WEDDING_ASTROLOGER");
    }
}
