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
import com.startmywedding.modules.task.entity.BudgetCategoryTemplate;
import com.startmywedding.modules.task.entity.TaskTemplate;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations (incl. the template seeds) in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so a mismatch between the template entities and their tables fails here.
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

    @Autowired
    private BudgetCategoryTemplateRepository budgetCategoryTemplateRepository;

    @Test
    void seedHasAllTemplatesInDisplayOrder() {
        List<TaskTemplate> templates = taskTemplateRepository.findAllByOrderByDisplayOrderAsc();

        assertThat(templates).hasSize(25);
        assertThat(templates).extracting(TaskTemplate::getDisplayOrder)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 25).boxed().toList());
        assertThat(templates.get(0).getTitle()).isEqualTo("Book a reception hall");
        assertThat(templates.get(22).getTitle()).isEqualTo("Plan the honeymoon");
        assertThat(templates.get(23).getTitle()).isEqualTo("Plan the homecoming");
        assertThat(templates.get(24).getTitle()).isEqualTo("Order wedding cake boxes for guests");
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
        assertThat(templates.subList(16, 25)).allMatch(t -> t.getVendorCategoryId() == null);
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

    // ---- Budget categories (SMW-107) ----

    @Test
    void seedHasThirteenBudgetCategoriesInOrder() {
        List<BudgetCategoryTemplate> categories = budgetCategoryTemplateRepository.findAllByOrderByDisplayOrderAsc();

        assertThat(categories).extracting(BudgetCategoryTemplate::getCode).containsExactly(
                "VENUE", "CEREMONY", "PHOTO_VIDEO", "FOOD", "ATTIRE", "DECOR", "ENTERTAINMENT",
                "STATIONERY", "TRANSPORT", "JEWELLERY", "HOMECOMING", "HONEYMOON", "OTHER");
        assertThat(categories.get(1).getName()).isEqualTo("Poruwa ceremony & astrology");
        assertThat(categories.get(0).getCreatedAt()).isNotNull();
    }

    @Test
    void everyTemplateCodeExistsAsABudgetCategory() {
        List<String> knownCodes = budgetCategoryTemplateRepository.findAll().stream()
                .map(BudgetCategoryTemplate::getCode)
                .toList();

        List<TaskTemplate> templates = taskTemplateRepository.findAllByOrderByDisplayOrderAsc();
        assertThat(templates)
                .filteredOn(t -> t.getBudgetCategoryCode() != null)
                .hasSize(23)
                .allMatch(t -> knownCodes.contains(t.getBudgetCategoryCode()));
        // Only the two no-cost tasks have no budget category
        assertThat(templates)
                .filteredOn(t -> t.getBudgetCategoryCode() == null)
                .extracting(TaskTemplate::getTitle)
                .containsExactlyInAnyOrder("Prepare the guest list", "Plan the table seating");
    }

    @Test
    void templatesHaveTheApprovedBudgetCategories() {
        List<String> mapping = taskTemplateRepository.findAllByOrderByDisplayOrderAsc().stream()
                .map(t -> t.getDisplayOrder() + "=" + t.getBudgetCategoryCode())
                .toList();

        assertThat(mapping).containsExactly(
                "1=VENUE", "2=PHOTO_VIDEO", "3=PHOTO_VIDEO", "4=DECOR", "5=DECOR", "6=FOOD",
                "7=ATTIRE", "8=ATTIRE", "9=FOOD", "10=ENTERTAINMENT", "11=ENTERTAINMENT",
                "12=TRANSPORT", "13=STATIONERY", "14=CEREMONY", "15=JEWELLERY", "16=CEREMONY",
                "17=null", "18=ATTIRE", "19=JEWELLERY", "20=STATIONERY", "21=null", "22=OTHER",
                "23=HONEYMOON", "24=HOMECOMING", "25=FOOD");
    }
}
