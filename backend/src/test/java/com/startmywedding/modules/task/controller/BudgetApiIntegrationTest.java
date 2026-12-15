package com.startmywedding.modules.task.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.AutoConfigureDataJpa;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.task.service.BudgetService;
import com.startmywedding.modules.task.service.PlanningSetupService;
import com.startmywedding.modules.task.service.TaskErrorCodes;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

/**
 * SMW-107 step 6 on a real MySQL with the real security, services and lazy defaults.
 * NO test-level @Transactional: ensureDefaults refuses to run inside a transaction, so every call
 * commits for real and the created users are deleted afterwards (their rows cascade).
 */
@WebMvcTest({ BudgetController.class, BudgetCategoryController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorQueryService.class, PackageLookupService.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class BudgetApiIntegrationTest {

    private static final String BUDGET_URL = "/api/v1/couple/budget";
    private static final String URL = "/api/v1/couple/budget/categories";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    // The task module's services, incl. the package-private DefaultPlanningCreator
    @TestConfiguration
    @ComponentScan("com.startmywedding.modules.task.service")
    static class TaskServices {
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private PlanningSetupService planningSetupService;

    private final ObjectMapper json = new ObjectMapper();
    private final List<Long> createdUsers = new ArrayList<>();
    private JdbcTemplate jdbc;
    private Long couple;
    private String token;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertCouple();
        token = tokenFor(couple);
    }

    // Deleting the couples cascades to their budget, categories, expenses and tasks
    @AfterEach
    void cleanUp() {
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    // ---- Lazy defaults ----

    @Test
    void firstListReturnsThe13DefaultsInOrder() throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(13)))
                .andExpect(jsonPath("$[0].name").value("Venue & reception"))
                .andExpect(jsonPath("$[0].displayOrder").value(1))
                .andExpect(jsonPath("$[2].name").value("Photography & video"))
                .andExpect(jsonPath("$[12].name").value("Other"))
                .andExpect(jsonPath("$[12].displayOrder").value(13))
                .andExpect(jsonPath("$[*].plannedAmount", everyItem(is(0.0))));

        // A second call adds nothing
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token)).andExpect(jsonPath("$", hasSize(13)));
        assertThat(categoryCount(couple)).isEqualTo(13);
    }

    // ---- Total budget ----

    @Test
    void budgetIsNullUntilSetThenCreatedThenUpdated() throws Exception {
        mockMvc.perform(get(BUDGET_URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"totalBudget\":null}"));
        assertThat(budgetRows(couple)).isZero();

        putBudget("{\"totalBudget\":2500000.50}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalBudget").value(2500000.50));
        assertThat(budgetRows(couple)).isEqualTo(1);

        putBudget("{\"totalBudget\":3000000}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalBudget").value(3000000));
        assertThat(budgetRows(couple)).isEqualTo(1);
        assertThat(totalBudget(couple)).isEqualByComparingTo("3000000.00");

        mockMvc.perform(get(BUDGET_URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.totalBudget").value(3000000.00));

        // Down to 0 is fine; back to "not set" isn't (LP)
        putBudget("{\"totalBudget\":0}").andExpect(status().isOk());
        putBudget("{\"totalBudget\":null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("totalBudget"));
        assertThat(totalBudget(couple)).isEqualByComparingTo("0.00");
    }

    @Test
    void invalidTotalsAre400AndChangeNothing() throws Exception {
        putBudget("{\"totalBudget\":100}").andExpect(status().isOk());
        for (String body : List.of("{\"totalBudget\":-1}", "{\"totalBudget\":10.555}", "{}")) {
            putBudget(body).andExpect(status().isBadRequest());
        }
        assertThat(totalBudget(couple)).isEqualByComparingTo("100.00");
    }

    // Two PUTs for a couple without a row: one inserts, the other updates that row
    @Test
    void twoPutsAtOnceLeaveOneRow() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // A few rounds, since one round may not really overlap
            for (int round = 0; round < 5; round++) {
                Long coupleId = insertCouple();
                planningSetupService.ensureDefaults(coupleId);
                CountDownLatch start = new CountDownLatch(1);
                Future<?> first = pool.submit(() -> awaitThenSet(start, coupleId, "1000.00"));
                Future<?> second = pool.submit(() -> awaitThenSet(start, coupleId, "2000.00"));
                start.countDown();

                first.get(30, TimeUnit.SECONDS);
                second.get(30, TimeUnit.SECONDS);
                assertThat(budgetRows(coupleId)).isEqualTo(1);
                assertThat(totalBudget(coupleId).toPlainString()).isIn("1000.00", "2000.00");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- Category create, update, delete ----

    @Test
    void createUpdateAndDeleteACategory() throws Exception {
        // Trimmed, planned 0, at the end
        String created = create(Map.of("name", "  Henna  "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Henna"))
                .andExpect(jsonPath("$.plannedAmount").value(0))
                .andExpect(jsonPath("$.displayOrder").value(14))
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();
        assertThat(categoryRow(id).get("name")).isEqualTo("Henna");

        create(Map.of("name", "Poruwa flowers", "plannedAmount", new BigDecimal("15000.50"), "displayOrder", 0))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.plannedAmount").value(15000.50))
                .andExpect(jsonPath("$.displayOrder").value(0));

        // The new ones are in the list: order 0 first, Henna last
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(15)))
                .andExpect(jsonPath("$[0].name").value("Poruwa flowers"))
                .andExpect(jsonPath("$[14].name").value("Henna"));

        // displayOrder left out keeps its place
        update(id, Map.of("name", " Henna & mehendi ", "plannedAmount", 35000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Henna & mehendi"))
                .andExpect(jsonPath("$.plannedAmount").value(35000))
                .andExpect(jsonPath("$.displayOrder").value(14));
        Map<String, Object> row = categoryRow(id);
        assertThat(row.get("name")).isEqualTo("Henna & mehendi");
        assertThat((BigDecimal) row.get("planned_amount")).isEqualByComparingTo("35000.00");

        update(id, Map.of("name", "Henna & mehendi", "plannedAmount", 35000, "displayOrder", 5))
                .andExpect(jsonPath("$.displayOrder").value(5));

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        assertThat(categoryCount(couple)).isEqualTo(14);
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$[*].name", not(hasItem("Henna & mehendi"))));
    }

    @Test
    void unknownCategoryIs404() throws Exception {
        update(999999999L, Map.of("name", "Nope", "plannedAmount", 0))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Budget category not found"));
        mockMvc.perform(delete(URL + "/999999999").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
    }

    // ---- Names ----

    @Test
    void duplicateNamesAre409IgnoringCaseAndSpaces() throws Exception {
        for (String name : List.of("Transport", "transport", "  TRANSPORT  ")) {
            create(Map.of("name", name))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(TaskErrorCodes.BUDGET_CATEGORY_NAME_TAKEN))
                    .andExpect(jsonPath("$.message").value(TaskErrorCodes.NAME_TAKEN_MESSAGE));
        }
        assertThat(categoryCount(couple)).isEqualTo(13);

        // Renaming another category to a taken name
        long honeymoon = categoryId(couple, "Honeymoon");
        update(honeymoon, Map.of("name", " venue & RECEPTION ", "plannedAmount", 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.BUDGET_CATEGORY_NAME_TAKEN));
        assertThat(categoryRow(honeymoon).get("name")).isEqualTo("Honeymoon");
    }

    @Test
    void renamingToItsOwnNameIsFine() throws Exception {
        long honeymoon = categoryId(couple, "Honeymoon");

        update(honeymoon, Map.of("name", "Honeymoon", "plannedAmount", 100))
                .andExpect(status().isOk());
        update(honeymoon, Map.of("name", "  HONEYMOON ", "plannedAmount", 100))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("HONEYMOON"));
        assertThat(categoryRow(honeymoon).get("name")).isEqualTo("HONEYMOON");
    }

    @Test
    void anotherCoupleMayUseTheSameName() throws Exception {
        create(Map.of("name", "Henna")).andExpect(status().isCreated());

        Long other = insertCouple();
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"henna\"}")
                        .header(HttpHeaders.AUTHORIZATION, tokenFor(other)))
                .andExpect(status().isCreated());
    }

    // ---- Planned amounts and the total (LP: never blocked) ----

    @Test
    void plannedAmountsMayExceedTheTotal() throws Exception {
        putBudget("{\"totalBudget\":100000}").andExpect(status().isOk());

        update(categoryId(couple, "Venue & reception"), Map.of("name", "Venue & reception", "plannedAmount", 90000))
                .andExpect(status().isOk());
        update(categoryId(couple, "Honeymoon"), Map.of("name", "Honeymoon", "plannedAmount", 9999999999.99))
                .andExpect(status().isOk());
        create(Map.of("name", "Henna", "plannedAmount", 50000)).andExpect(status().isCreated());

        BigDecimal planned = jdbc.queryForObject(
                "SELECT SUM(planned_amount) FROM budget_category WHERE couple_user_id = ?", BigDecimal.class, couple);
        assertThat(planned).isGreaterThan(new BigDecimal("100000"));
    }

    // ---- Delete rules ----

    @Test
    void categoryWithExpensesCantBeDeleted() throws Exception {
        createDefaults();
        long venue = categoryId(couple, "Venue & reception");
        jdbc.update("""
                INSERT INTO expense (couple_user_id, budget_category_id, title, amount, created_at, updated_at)
                VALUES (?, ?, 'Hall deposit', 50000.00, now(6), now(6))
                """, couple, venue);

        mockMvc.perform(delete(URL + "/" + venue).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.CATEGORY_HAS_EXPENSES))
                .andExpect(jsonPath("$.message").value(TaskErrorCodes.HAS_EXPENSES_MESSAGE));

        assertThat(categoryCount(couple)).isEqualTo(13);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM expense WHERE budget_category_id = ?", Integer.class,
                venue)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task WHERE budget_category_id = ?", Integer.class,
                venue)).isEqualTo(1);
    }

    @Test
    void deletingACategoryLeavesItsTasksUncategorised() throws Exception {
        createDefaults();
        long decor = categoryId(couple, "Decoration & flowers");
        List<Long> linked = jdbc.queryForList("SELECT id FROM task WHERE budget_category_id = ?", Long.class, decor);
        assertThat(linked).hasSize(2);

        mockMvc.perform(delete(URL + "/" + decor).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());

        assertThat(categoryCount(couple)).isEqualTo(12);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task WHERE couple_user_id = ?", Integer.class, couple))
                .isEqualTo(25);
        for (Long taskId : linked) {
            assertThat(jdbc.queryForMap("SELECT budget_category_id FROM task WHERE id = ?", taskId)
                    .get("budget_category_id")).isNull();
        }
    }

    // ---- Ownership ----

    @Test
    void anotherCouplesCategoryIs404AndStaysUnchanged() throws Exception {
        createDefaults();
        Long other = insertCouple();
        planningSetupService.ensureDefaults(other);
        long theirs = categoryId(other, "Honeymoon");

        update(theirs, Map.of("name", "Hijacked", "plannedAmount", 1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Budget category not found"));
        mockMvc.perform(delete(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
        // Not in my list either
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$[*].id", not(hasItem((int) theirs))));

        Map<String, Object> row = categoryRow(theirs);
        assertThat(row.get("name")).isEqualTo("Honeymoon");
        assertThat((BigDecimal) row.get("planned_amount")).isEqualByComparingTo("0");
        assertThat(categoryCount(other)).isEqualTo(13);
    }

    // ---- Helpers ----

    private void awaitThenSet(CountDownLatch start, Long coupleId, String total) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        budgetService.setTotal(coupleId, new BigDecimal(total));
    }

    private ResultActions putBudget(String body) throws Exception {
        return mockMvc.perform(put(BUDGET_URL).contentType(MediaType.APPLICATION_JSON).content(body)
                .header(HttpHeaders.AUTHORIZATION, token));
    }

    private ResultActions create(Map<String, Object> body) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)).header(HttpHeaders.AUTHORIZATION, token));
    }

    private ResultActions update(long id, Map<String, Object> body) throws Exception {
        return mockMvc.perform(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)).header(HttpHeaders.AUTHORIZATION, token));
    }

    // Through the API, so the real lazy defaults run
    private void createDefaults() throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
    }

    private Long insertCouple() {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO users (email, password_hash, role, full_name, created_at, updated_at)
                    VALUES (concat(uuid(), '@example.com'), 'hash', 'COUPLE', 'Test User', now(6), now(6))
                    """, new String[] { "id" });
            return statement;
        }, key);
        Long id = key.getKey().longValue();
        createdUsers.add(id);
        return id;
    }

    private String tokenFor(Long userId) {
        return "Bearer " + jwtService.generateAccessToken(userId, "couple" + userId + "@example.com", Role.COUPLE);
    }

    private long categoryId(Long coupleId, String name) throws Exception {
        if (coupleId.equals(couple)) {
            createDefaults();
        }
        return jdbc.queryForObject("SELECT id FROM budget_category WHERE couple_user_id = ? AND name = ?",
                Long.class, coupleId, name);
    }

    private int categoryCount(Long coupleId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM budget_category WHERE couple_user_id = ?", Integer.class,
                coupleId);
    }

    private Map<String, Object> categoryRow(long id) {
        return jdbc.queryForMap("SELECT * FROM budget_category WHERE id = ?", id);
    }

    private int budgetRows(Long coupleId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM couple_budget WHERE couple_user_id = ?", Integer.class,
                coupleId);
    }

    private BigDecimal totalBudget(Long coupleId) {
        return jdbc.queryForObject("SELECT total_budget FROM couple_budget WHERE couple_user_id = ?", BigDecimal.class,
                coupleId);
    }
}
