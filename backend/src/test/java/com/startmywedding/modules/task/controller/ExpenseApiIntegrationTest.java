package com.startmywedding.modules.task.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.MvcResult;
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
import com.startmywedding.modules.task.service.PlanningSetupService;
import com.startmywedding.modules.task.service.TaskErrorCodes;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

/**
 * SMW-107 step 7 on a real MySQL with the real security, services and lazy defaults.
 * NO test-level @Transactional: ensureDefaults refuses to run inside a transaction, so every call
 * commits for real and the created users are deleted afterwards (their rows cascade).
 */
@WebMvcTest({ ExpenseController.class, BudgetCategoryController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorQueryService.class, PackageLookupService.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class ExpenseApiIntegrationTest {

    private static final String URL = "/api/v1/couple/budget/expenses";
    private static final String CATEGORIES_URL = "/api/v1/couple/budget/categories";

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
    private PlanningSetupService planningSetupService;

    private final ObjectMapper json = new ObjectMapper();
    private final List<Long> createdUsers = new ArrayList<>();
    private JdbcTemplate jdbc;
    private Long couple;
    private String token;
    private long venue;
    private long homecoming;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertCouple();
        token = tokenFor(couple);
        planningSetupService.ensureDefaults(couple);
        venue = categoryId(couple, "Venue & reception");
        homecoming = categoryId(couple, "Homecoming");
    }

    // Deleting the couples cascades to their categories, expenses and tasks
    @AfterEach
    void cleanUp() {
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    // ---- Create, get, update, delete ----

    @Test
    void createGetUpdateAndDelete() throws Exception {
        String created = create(body(venue, "  Hall deposit  ", "50000.50", "2027-01-10", "   "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.budgetCategoryId").value(venue))
                .andExpect(jsonPath("$.title").value("Hall deposit"))
                .andExpect(jsonPath("$.amount").value(50000.50))
                .andExpect(jsonPath("$.paidOn").value("2027-01-10"))
                .andExpect(jsonPath("$.note").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();

        Map<String, Object> row = expenseRow(id);
        assertThat(row.get("title")).isEqualTo("Hall deposit");
        assertThat(row.get("note")).isNull();
        assertThat(row.get("couple_user_id")).isEqualTo(couple);

        mockMvc.perform(get(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Hall deposit"));

        // Full replace: another of my categories, a note, a new amount
        update(id, body(homecoming, "Homecoming cake", "8000", null, "  From the bakery  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budgetCategoryId").value(homecoming))
                .andExpect(jsonPath("$.note").value("From the bakery"))
                .andExpect(jsonPath("$.paidOn").doesNotExist());
        row = expenseRow(id);
        assertThat(row.get("budget_category_id")).isEqualTo(homecoming);
        assertThat(row.get("paid_on")).isNull();
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("8000.00");

        // Fields left out are cleared
        update(id, body(homecoming, "Homecoming cake", "8000", null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.note").doesNotExist());
        assertThat(expenseRow(id).get("note")).isNull();

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Expense not found"));
        assertThat(expenseCount(couple)).isZero();
    }

    // LP 10.16: no date check
    @Test
    void futurePaidOnIsAccepted() throws Exception {
        String future = LocalDate.now().plusYears(2).toString();
        long id = createdId(body(venue, "Final hall payment", "150000", future, null));
        assertThat(expenseRow(id).get("paid_on").toString()).isEqualTo(future);
    }

    @Test
    void invalidBodiesAre400AndSaveNothing() throws Exception {
        create(body(venue, "   ", "100", null, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        create(body(venue, "Items", "0", null, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("amount"));
        create(body(venue, "Items", "1.005", null, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("amount"));
        assertThat(expenseCount(couple)).isZero();
    }

    @Test
    void unknownExpenseOrCategoryIs404() throws Exception {
        mockMvc.perform(get(URL + "/999999999").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
        create(body(999999999L, "Items", "100", null, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Budget category not found"));
        assertThat(expenseCount(couple)).isZero();
    }

    // ---- List ----

    @Test
    void listIsNewestFirstWithUndatedLastAndPages() throws Exception {
        long a = createdId(body(venue, "A", "100", "2027-01-10", null));
        long b = createdId(body(venue, "B", "100", null, null));
        long c = createdId(body(homecoming, "C", "100", "2027-03-01", null));
        long d = createdId(body(venue, "D", "100", "2027-03-01", null));
        long e = createdId(body(homecoming, "E", "100", null, null));

        // Same date: newest added first; undated last, newest added first
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) d, (int) c, (int) a, (int) e, (int) b)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.last").value(true));

        mockMvc.perform(get(URL).param("size", "2").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.content[*].id", contains((int) d, (int) c)))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.last").value(false));
        mockMvc.perform(get(URL).param("size", "2").param("page", "2").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.content[*].id", contains((int) b)))
                .andExpect(jsonPath("$.last").value(true));
        // Past the end: an empty page, not an error
        mockMvc.perform(get(URL).param("size", "2").param("page", "9").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        // Filter by category, same order
        mockMvc.perform(get(URL).param("categoryId", String.valueOf(homecoming)).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.content[*].id", contains((int) c, (int) e)))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void filterWithAnotherCouplesOrUnknownCategoryIs404() throws Exception {
        Long other = insertCouple();
        planningSetupService.ensureDefaults(other);

        for (long categoryId : List.of(categoryId(other, "Venue & reception"), 999999999L)) {
            mockMvc.perform(get(URL).param("categoryId", String.valueOf(categoryId))
                            .header(HttpHeaders.AUTHORIZATION, token))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Budget category not found"));
        }
    }

    // ---- Ownership (LP: create AND update) ----

    @Test
    void anotherCouplesCategoryIs404OnCreateAndUpdate() throws Exception {
        Long other = insertCouple();
        planningSetupService.ensureDefaults(other);
        long theirs = categoryId(other, "Venue & reception");

        create(body(theirs, "Sneaky", "100", null, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Budget category not found"));
        assertThat(expenseCount(couple)).isZero();
        assertThat(expenseCount(other)).isZero();

        long mine = createdId(body(venue, "Hall deposit", "50000", null, null));
        update(mine, body(theirs, "Moved", "1", null, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Budget category not found"));
        Map<String, Object> row = expenseRow(mine);
        assertThat(row.get("budget_category_id")).isEqualTo(venue);
        assertThat(row.get("title")).isEqualTo("Hall deposit");
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("50000.00");
    }

    @Test
    void anotherCouplesExpenseIs404AndStaysUnchanged() throws Exception {
        Long other = insertCouple();
        planningSetupService.ensureDefaults(other);
        long theirCategory = categoryId(other, "Venue & reception");
        long theirs = insertExpense(other, theirCategory, "Their deposit", "75000.00");

        mockMvc.perform(get(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Expense not found"));
        update(theirs, body(venue, "Hijacked", "1", null, null))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
        // Not in my list either
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.totalElements").value(0));

        Map<String, Object> row = expenseRow(theirs);
        assertThat(row.get("title")).isEqualTo("Their deposit");
        assertThat(row.get("couple_user_id")).isEqualTo(other);
        assertThat(row.get("budget_category_id")).isEqualTo(theirCategory);
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("75000.00");
    }

    // ---- Tie-in with step 6 ----

    @Test
    void categoryWithAnExpenseCanBeDeletedOnlyAfterTheExpenseIsGone() throws Exception {
        long id = createdId(body(homecoming, "Homecoming cake", "8000", null, null));

        mockMvc.perform(delete(CATEGORIES_URL + "/" + homecoming).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.CATEGORY_HAS_EXPENSES));
        assertThat(categoryExists(homecoming)).isTrue();

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete(CATEGORIES_URL + "/" + homecoming).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        assertThat(categoryExists(homecoming)).isFalse();
    }

    // ---- The race with a category delete ----

    // Another transaction holds the category's row lock, deletes it and commits: the POST waits, then 404
    @Test
    void expenseAddedWhileItsCategoryIsDeletedIs404() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.executeQuery("SELECT id FROM budget_category WHERE id = " + homecoming + " FOR UPDATE");

                String request = json.writeValueAsString(body(homecoming, "Homecoming cake", "8000", null, null));
                Future<MvcResult> post = pool.submit(() -> mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON).content(request)
                        .header(HttpHeaders.AUTHORIZATION, token)).andReturn());

                // Give the POST time to reach the lock; it must not finish while we hold it
                Thread.sleep(1000);
                assertThat(post.isDone()).isFalse();

                statement.executeUpdate("DELETE FROM budget_category WHERE id = " + homecoming);
                connection.commit();

                MvcResult result = post.get(30, TimeUnit.SECONDS);
                assertThat(result.getResponse().getStatus()).isEqualTo(404);
                assertThat(result.getResponse().getContentAsString()).contains("Budget category not found");
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(expenseCount(couple)).isZero();
        assertThat(categoryExists(homecoming)).isFalse();
    }

    // ---- Helpers ----

    private static Map<String, Object> body(long categoryId, String title, String amount, String paidOn, String note) {
        Map<String, Object> body = new HashMap<>();
        body.put("budgetCategoryId", categoryId);
        body.put("title", title);
        body.put("amount", new BigDecimal(amount));
        if (paidOn != null) {
            body.put("paidOn", paidOn);
        }
        if (note != null) {
            body.put("note", note);
        }
        return body;
    }

    private ResultActions create(Map<String, Object> body) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)).header(HttpHeaders.AUTHORIZATION, token));
    }

    private long createdId(Map<String, Object> body) throws Exception {
        String response = create(body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("id").asLong();
    }

    private ResultActions update(long id, Map<String, Object> body) throws Exception {
        return mockMvc.perform(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)).header(HttpHeaders.AUTHORIZATION, token));
    }

    private long insertExpense(Long coupleId, long categoryId, String title, String amount) {
        return insert("""
                INSERT INTO expense (couple_user_id, budget_category_id, title, amount, created_at, updated_at)
                VALUES (?, ?, ?, ?, now(6), now(6))
                """, coupleId, categoryId, title, new BigDecimal(amount));
    }

    private Long insertCouple() {
        Long id = insert("""
                INSERT INTO users (email, password_hash, role, full_name, created_at, updated_at)
                VALUES (concat(uuid(), '@example.com'), 'hash', 'COUPLE', 'Test User', now(6), now(6))
                """);
        createdUsers.add(id);
        return id;
    }

    private Long insert(String sql, Object... args) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, new String[] { "id" });
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    private String tokenFor(Long userId) {
        return "Bearer " + jwtService.generateAccessToken(userId, "couple" + userId + "@example.com", Role.COUPLE);
    }

    private long categoryId(Long coupleId, String name) {
        return jdbc.queryForObject("SELECT id FROM budget_category WHERE couple_user_id = ? AND name = ?",
                Long.class, coupleId, name);
    }

    private boolean categoryExists(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM budget_category WHERE id = ?", Integer.class, id) == 1;
    }

    private int expenseCount(Long coupleId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM expense WHERE couple_user_id = ?", Integer.class, coupleId);
    }

    private Map<String, Object> expenseRow(long id) {
        return jdbc.queryForMap("SELECT * FROM expense WHERE id = ?", id);
    }
}
