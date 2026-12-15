package com.startmywedding.modules.task.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.security.JwtService;
import com.startmywedding.common.security.Role;
import com.startmywedding.common.security.SecurityConfig;
import com.startmywedding.common.security.SecurityErrorHandler;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.ExpenseRepository;
import com.startmywedding.modules.task.repository.TaskRepository;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

/**
 * SMW-107 step 8 on a real MySQL: the budget summary against numbers worked out by hand.
 * NO test-level @Transactional: ensureDefaults refuses to run inside a transaction, so every call
 * commits for real and the created rows are deleted afterwards.
 */
@WebMvcTest({ BudgetController.class, BudgetCategoryController.class, ExpenseController.class,
        TaskController.class })
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorQueryService.class, PackageLookupService.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class BudgetSummaryApiIntegrationTest {

    private static final String SUMMARY_URL = "/api/v1/couple/budget/summary";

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
    private TaskRepository taskRepository;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private BudgetCategoryRepository categoryRepository;

    // Exact big decimals, so "0.00" stays "0.00" (the tree strips trailing zeros by default)
    private final ObjectMapper json = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .setNodeFactory(JsonNodeFactory.withExactBigDecimals(true));
    private final List<Long> createdUsers = new ArrayList<>();
    private final List<Long> createdPackages = new ArrayList<>();
    private final List<Long> createdVendors = new ArrayList<>();
    private JdbcTemplate jdbc;
    private Long couple;
    private String token;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertUser("COUPLE");
        token = tokenFor(couple);
    }

    // Couples first (their tasks point at the packages), then packages, vendors, the rest
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE role = 'COUPLE' AND id IN (" + ids(createdUsers) + ")");
        createdPackages.forEach(id -> jdbc.update("DELETE FROM vendor_package WHERE id = ?", id));
        createdVendors.forEach(id -> jdbc.update("DELETE FROM vendor WHERE id = ?", id));
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    // ---- A brand new couple ----

    @Test
    void brandNewCoupleGets13CategoriesWithZeros() throws Exception {
        JsonNode summary = summary(token);

        assertThat(summary.get("totalBudget").isNull()).isTrue();
        assertThat(summary.get("remaining").isNull()).isTrue();
        assertThat(summary.get("unallocated").isNull()).isTrue();
        for (String field : List.of("spent", "packageCommitments", "externalVendorCommitments", "commitments",
                "plannedTotal", "uncategorisedCommitted")) {
            assertMoney(summary, field, "0.00");
        }
        assertThat(summary.get("overBudget").asBoolean()).isFalse();
        assertThat(summary.get("overAllocated").asBoolean()).isFalse();

        JsonNode categories = summary.get("categories");
        assertThat(categories).hasSize(13);
        assertThat(categories.get(0).get("name").asText()).isEqualTo("Venue & reception");
        assertThat(categories.get(12).get("name").asText()).isEqualTo("Other");
        for (JsonNode category : categories) {
            for (String field : List.of("planned", "spent", "committed", "remaining")) {
                assertMoney(category, field, "0.00");
            }
        }
    }

    // ---- The full mixed data set ----

    @Test
    void mixedDataSetMatchesTheHandWorkedNumbers() throws Exception {
        // Another couple with data of every kind, which must never show up in mine
        Long other = insertUser("COUPLE");
        busyOtherCouple(other);

        summary(token); // defaults
        putBudget(token, "1000000");
        plan("Venue & reception", "500000");
        plan("Decoration & flowers", "200000");
        plan("Photography & video", "300000");

        // Expenses: 50,000 on venue, 20,000 on homecoming paid next year (LP: counts now)
        addExpense("Venue & reception", "50000", "2027-01-10");
        addExpense("Homecoming", "20000", LocalDate.now().plusYears(1).toString());

        // Packages: hall 400,000 active; photographer 150,000 CANCELLED (never counts); videographer 100,000
        withPackage("Book a reception hall", "AWAITING_PAYMENT", "400000.00");
        withPackage("Book a photographer", "CANCELLED", "150000.00");
        withPackage("Book a videographer", "CONFIRMED", "100000.00");

        // External: florist 40,000 kept after COMPLETED; decorator 30,000 dropped by going back to NO_VENDOR
        long florist = taskId(couple, "Book a florist");
        moveTo(florist, "{\"status\":\"EXTERNAL_VENDOR\",\"externalVendorName\":\"Nimal Flowers\",\"externalPrice\":40000}");
        moveTo(florist, "{\"status\":\"COMPLETED\"}");
        long decorator = taskId(couple, "Book a decorator");
        moveTo(decorator, "{\"status\":\"EXTERNAL_VENDOR\",\"externalVendorName\":\"Lotus Decor\",\"externalPrice\":30000}");
        moveTo(decorator, "{\"status\":\"NO_VENDOR\"}");

        // No category: caterer 25,000 external, dancing troupe 60,000 package
        long caterer = taskId(couple, "Book a caterer");
        jdbc.update("UPDATE task SET budget_category_id = NULL WHERE id = ?", caterer);
        moveTo(caterer, "{\"status\":\"EXTERNAL_VENDOR\",\"externalVendorName\":\"Ruchi Caterers\",\"externalPrice\":25000}");
        long troupe = withPackage("Book a dancing troupe", "AWAITING_VENDOR", "60000.00");
        jdbc.update("UPDATE task SET budget_category_id = NULL WHERE id = ?", troupe);

        JsonNode summary = summary(token);

        assertMoney(summary, "totalBudget", "1000000.00");
        assertMoney(summary, "spent", "70000.00");                      // 50,000 + 20,000
        assertMoney(summary, "packageCommitments", "560000.00");        // 400,000 + 100,000 + 60,000
        assertMoney(summary, "externalVendorCommitments", "65000.00");  // 40,000 + 25,000
        assertMoney(summary, "commitments", "625000.00");
        assertMoney(summary, "remaining", "305000.00");                 // 1,000,000 - 70,000 - 625,000
        assertMoney(summary, "plannedTotal", "1000000.00");             // 500,000 + 200,000 + 300,000
        assertMoney(summary, "unallocated", "0.00");
        assertThat(summary.get("overBudget").asBoolean()).isFalse();
        assertThat(summary.get("overAllocated").asBoolean()).isFalse();  // planned == total
        assertMoney(summary, "uncategorisedCommitted", "85000.00");     // 25,000 + 60,000

        Map<String, JsonNode> byName = categoriesByName(summary);
        assertThat(byName).hasSize(13);
        assertCategory(byName, "Venue & reception", "500000.00", "50000.00", "400000.00", "50000.00");
        assertCategory(byName, "Photography & video", "300000.00", "0.00", "100000.00", "200000.00");
        assertCategory(byName, "Decoration & flowers", "200000.00", "0.00", "40000.00", "160000.00");
        // Spent with nothing planned: the category goes negative
        assertCategory(byName, "Homecoming", "0.00", "20000.00", "0.00", "-20000.00");
        // The caterer moved out of Catering & cake, so nothing is left there
        assertCategory(byName, "Catering & cake", "0.00", "0.00", "0.00", "0.00");
        assertCategory(byName, "Music & dancing", "0.00", "0.00", "0.00", "0.00");

        // Same totals as the existing repository sums
        assertThat(taskRepository.sumSelectedPrices(couple)).isEqualByComparingTo("560000.00");
        assertThat(taskRepository.sumExternalPrices(couple)).isEqualByComparingTo("65000.00");
        assertThat(expenseRepository.sumAmounts(couple)).isEqualByComparingTo("70000.00");
        assertThat(categoryRepository.sumPlannedAmounts(couple)).isEqualByComparingTo("1000000.00");
    }

    // ---- Negatives and the two flags ----

    @Test
    void remainingAndUnallocatedGoNegativeWithBothFlags() throws Exception {
        summary(token);
        putBudget(token, "100000");
        plan("Venue & reception", "150000");           // planned 150,000 > total 100,000 (LP)
        addExpense("Venue & reception", "60000", null);
        withPackage("Book a reception hall", "CONFIRMED", "80000.00");

        JsonNode summary = summary(token);

        assertMoney(summary, "spent", "60000.00");
        assertMoney(summary, "commitments", "80000.00");
        assertMoney(summary, "remaining", "-40000.00");   // 100,000 - 60,000 - 80,000
        assertMoney(summary, "plannedTotal", "150000.00");
        assertMoney(summary, "unallocated", "-50000.00"); // 100,000 - 150,000
        assertThat(summary.get("overBudget").asBoolean()).isTrue();
        assertThat(summary.get("overAllocated").asBoolean()).isTrue();
        assertCategory(categoriesByName(summary), "Venue & reception", "150000.00", "60000.00", "80000.00",
                "10000.00");
    }

    @Test
    void plannedBelowTheTotalIsNotOverAllocated() throws Exception {
        summary(token);
        putBudget(token, "2000000");
        plan("Venue & reception", "500000");

        JsonNode summary = summary(token);

        assertMoney(summary, "unallocated", "1500000.00");
        assertMoney(summary, "remaining", "2000000.00");
        assertThat(summary.get("overAllocated").asBoolean()).isFalse();
        assertThat(summary.get("overBudget").asBoolean()).isFalse();
    }

    // ---- No total yet ----

    @Test
    void withoutATotalOnlyTheTotalBasedValuesAreNull() throws Exception {
        summary(token);
        plan("Venue & reception", "150000");
        addExpense("Venue & reception", "60000", null);
        withPackage("Book a reception hall", "AWAITING_PAYMENT", "80000.00");

        JsonNode summary = summary(token);

        assertThat(summary.get("totalBudget").isNull()).isTrue();
        assertThat(summary.get("remaining").isNull()).isTrue();
        assertThat(summary.get("unallocated").isNull()).isTrue();
        // Planned > 0 and money spent, but nothing to be over without a total
        assertThat(summary.get("overBudget").asBoolean()).isFalse();
        assertThat(summary.get("overAllocated").asBoolean()).isFalse();
        assertMoney(summary, "spent", "60000.00");
        assertMoney(summary, "packageCommitments", "80000.00");
        assertMoney(summary, "externalVendorCommitments", "0.00");
        assertMoney(summary, "commitments", "80000.00");
        assertMoney(summary, "plannedTotal", "150000.00");
        assertMoney(summary, "uncategorisedCommitted", "0.00");
        assertCategory(categoriesByName(summary), "Venue & reception", "150000.00", "60000.00", "80000.00",
                "10000.00");
    }

    // ---- Other couples ----

    @Test
    void anotherCouplesDataNeverShowsUp() throws Exception {
        Long other = insertUser("COUPLE");
        busyOtherCouple(other);

        JsonNode mine = summary(token);
        for (String field : List.of("spent", "packageCommitments", "externalVendorCommitments", "commitments",
                "plannedTotal", "uncategorisedCommitted")) {
            assertMoney(mine, field, "0.00");
        }
        assertThat(mine.get("totalBudget").isNull()).isTrue();
        assertThat(mine.get("categories")).hasSize(13);
        assertThat(mine.toString()).doesNotContain("Their own");

        // Their summary does have the numbers, so the data really was there
        JsonNode theirs = summary(tokenFor(other));
        assertMoney(theirs, "spent", "90000.00");
        assertMoney(theirs, "packageCommitments", "250000.00");
        assertMoney(theirs, "externalVendorCommitments", "35000.00");
        assertMoney(theirs, "plannedTotal", "999999.00");
        assertThat(theirs.get("categories")).hasSize(14);
    }

    // ---- Helpers ----

    // Budget, planned amount, a category of their own, an expense, a package and an external vendor
    private void busyOtherCouple(Long other) throws Exception {
        String theirToken = tokenFor(other);
        summary(theirToken);
        putBudget(theirToken, "500000");
        mockMvc.perform(post("/api/v1/couple/budget/categories").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Their own\",\"plannedAmount\":999999}")
                        .header(HttpHeaders.AUTHORIZATION, theirToken))
                .andExpect(status().isCreated());
        long theirVenue = categoryId(other, "Venue & reception");
        jdbc.update("""
                INSERT INTO expense (couple_user_id, budget_category_id, title, amount, created_at, updated_at)
                VALUES (?, ?, 'Their deposit', 90000.00, now(6), now(6))
                """, other, theirVenue);
        long theirHall = taskId(other, "Book a reception hall");
        jdbc.update("UPDATE task SET status = 'CONFIRMED', selected_vendor_package_id = ?, selected_price = 250000.00 "
                + "WHERE id = ?", insertPackage(), theirHall);
        jdbc.update("""
                UPDATE task SET status = 'EXTERNAL_VENDOR', external_vendor_name = 'Their florist',
                external_price = 35000.00 WHERE id = ?
                """, taskId(other, "Book a florist"));
    }

    private JsonNode summary(String bearer) throws Exception {
        String body = mockMvc.perform(get(SUMMARY_URL).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private void putBudget(String bearer, String total) throws Exception {
        mockMvc.perform(put("/api/v1/couple/budget").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"totalBudget\":" + total + "}").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
    }

    private void plan(String category, String planned) throws Exception {
        mockMvc.perform(put("/api/v1/couple/budget/categories/" + categoryId(couple, category))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", category, "plannedAmount", new BigDecimal(planned))))
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
    }

    private void addExpense(String category, String amount, String paidOn) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("budgetCategoryId", categoryId(couple, category));
        body.put("title", "Expense");
        body.put("amount", new BigDecimal(amount));
        if (paidOn != null) {
            body.put("paidOn", paidOn);
        }
        mockMvc.perform(post("/api/v1/couple/budget/expenses").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isCreated());
    }

    private void moveTo(long taskId, String body) throws Exception {
        mockMvc.perform(patch("/api/v1/couple/tasks/" + taskId + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content(body).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
    }

    // Booking isn't built yet, so the package state is set by SQL
    private long withPackage(String title, String status, String price) {
        long id = taskId(couple, title);
        jdbc.update("UPDATE task SET status = ?, selected_vendor_package_id = ?, selected_price = ? WHERE id = ?",
                status, insertPackage(), new BigDecimal(price), id);
        return id;
    }

    private long insertPackage() {
        Long vendorUser = insertUser("VENDOR");
        long categoryId = jdbc.queryForObject("SELECT id FROM vendor_category WHERE code = 'PHOTOGRAPHER'", Long.class);
        Long vendor = insert("""
                INSERT INTO vendor (user_id, category_id, business_name, district, created_at, updated_at)
                VALUES (?, ?, 'Test Vendor', 'COLOMBO', now(6), now(6))
                """, vendorUser, categoryId);
        createdVendors.add(vendor);
        Long packageId = insert("""
                INSERT INTO vendor_package (vendor_id, name, price, advance_percent, visibility, created_at, updated_at)
                VALUES (?, 'Test Package', 150000.00, 10, 'PUBLIC', now(6), now(6))
                """, vendor);
        createdPackages.add(packageId);
        return packageId;
    }

    private static Map<String, JsonNode> categoriesByName(JsonNode summary) {
        Map<String, JsonNode> byName = new HashMap<>();
        summary.get("categories").forEach(category -> byName.put(category.get("name").asText(), category));
        return byName;
    }

    private static void assertCategory(Map<String, JsonNode> byName, String name, String planned, String spent,
            String committed, String remaining) {
        JsonNode category = byName.get(name);
        assertThat(category).as(name).isNotNull();
        assertMoney(category, "planned", planned);
        assertMoney(category, "spent", spent);
        assertMoney(category, "committed", committed);
        assertMoney(category, "remaining", remaining);
    }

    // Exact text, so the 2 decimals are checked too
    private static void assertMoney(JsonNode node, String field, String expected) {
        JsonNode value = node.get(field);
        assertThat(value).as(field).isNotNull();
        assertThat(value.isNull()).as(field + " is null").isFalse();
        assertThat(value.decimalValue().toPlainString()).as(field).isEqualTo(expected);
    }

    private Long insertUser(String role) {
        Long id = insert("""
                INSERT INTO users (email, password_hash, role, full_name, created_at, updated_at)
                VALUES (concat(uuid(), '@example.com'), 'hash', ?, 'Test User', now(6), now(6))
                """, role);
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

    private long taskId(Long coupleId, String title) {
        return jdbc.queryForObject("SELECT id FROM task WHERE couple_user_id = ? AND title = ?",
                Long.class, coupleId, title);
    }

    private static String ids(List<Long> ids) {
        return ids.isEmpty() ? "0" : String.join(",", ids.stream().map(String::valueOf).toList());
    }
}
