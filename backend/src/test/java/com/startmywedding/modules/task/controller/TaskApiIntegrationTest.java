package com.startmywedding.modules.task.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
import com.startmywedding.modules.task.service.TaskErrorCodes;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

/**
 * SMW-107 step 4 on a real MySQL with the real security, services and lazy defaults.
 * NO test-level @Transactional: ensureDefaults refuses to run inside a transaction, so every call
 * commits for real and the created users are deleted afterwards (their rows cascade).
 */
@WebMvcTest(TaskController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorQueryService.class, PackageLookupService.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class TaskApiIntegrationTest {

    private static final String URL = "/api/v1/couple/tasks";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    // TaskService, PlanningSetupService and the package-private DefaultPlanningCreator (picked up automatically)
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

    private final ObjectMapper json = new ObjectMapper();
    private final List<Long> createdUsers = new ArrayList<>();
    private final List<Long> createdPackages = new ArrayList<>();
    private final List<Long> createdVendors = new ArrayList<>();
    private final List<Long> createdCategories = new ArrayList<>();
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
        createdCategories.forEach(id -> jdbc.update("DELETE FROM vendor_category WHERE id = ?", id));
    }

    // ---- Lazy defaults ----

    @Test
    void firstListReturnsThe25DefaultsInOrder() throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(25)))
                .andExpect(jsonPath("$[0].title").value("Book a reception hall"))
                .andExpect(jsonPath("$[0].status").value("NO_VENDOR"))
                .andExpect(jsonPath("$[0].budgetCategoryId").value(budgetCategoryId(couple, "Venue & reception")))
                .andExpect(jsonPath("$[24].title").value("Order wedding cake boxes for guests"))
                .andExpect(jsonPath("$[*].defaultTask", everyItem(is(true))));

        // A second call adds nothing
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(25)));
        assertThat(taskCount(couple)).isEqualTo(25);
    }

    @Test
    void anyEndpointCreatesTheDefaultsFirst() throws Exception {
        // The very first call is a create: the defaults are already there, the new task goes after them
        create(Map.of("title", "Book a henna artist"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayOrder").value(26));
        assertThat(taskCount(couple)).isEqualTo(26);
    }

    // ---- List order and status filter ----

    @Test
    void listIsOrderedByDisplayOrderThenIdAndFiltersByStatus() throws Exception {
        long first = createdId(Map.of("title", "First of two", "displayOrder", 0));
        long second = createdId(Map.of("title", "Second of two", "displayOrder", 0));
        long external = taskId(couple, "Book a florist");
        jdbc.update("UPDATE task SET status = 'EXTERNAL_VENDOR', external_vendor_name = 'Nimal Flowers' WHERE id = ?",
                external);

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(27)))
                .andExpect(jsonPath("$[0].id").value(first))
                .andExpect(jsonPath("$[1].id").value(second))
                .andExpect(jsonPath("$[2].title").value("Book a reception hall"));

        mockMvc.perform(get(URL).param("status", "EXTERNAL_VENDOR").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(external))
                .andExpect(jsonPath("$[0].externalVendorName").value("Nimal Flowers"));

        mockMvc.perform(get(URL).param("status", "COMPLETED").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get(URL).param("status", "NOPE").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
    }

    // ---- Create, get, update, delete ----

    @Test
    void createGetUpdateAndDelete() throws Exception {
        createDefaults();
        long florist = vendorCategoryId("FLORIST");
        long decor = budgetCategoryId(couple, "Decoration & flowers");

        String body = """
                {"title":"  Order poruwa flowers  ","vendorCategoryId":%d,"budgetCategoryId":%d,
                 "estimatedCost":15000.50,"dueDate":"2027-03-01"}
                """.formatted(florist, decor);
        String created = mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Order poruwa flowers"))
                .andExpect(jsonPath("$.vendorCategoryId").value(florist))
                .andExpect(jsonPath("$.budgetCategoryId").value(decor))
                .andExpect(jsonPath("$.status").value("NO_VENDOR"))
                .andExpect(jsonPath("$.estimatedCost").value(15000.50))
                .andExpect(jsonPath("$.dueDate").value("2027-03-01"))
                .andExpect(jsonPath("$.displayOrder").value(26))
                .andExpect(jsonPath("$.defaultTask").value(false))
                .andExpect(jsonPath("$.selectedVendorPackageId").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();

        mockMvc.perform(get(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Order poruwa flowers"));

        // Fields left out are cleared, displayOrder left out keeps its place
        update(id, Map.of("title", "Order jasmine flowers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Order jasmine flowers"))
                .andExpect(jsonPath("$.vendorCategoryId").doesNotExist())
                .andExpect(jsonPath("$.budgetCategoryId").doesNotExist())
                .andExpect(jsonPath("$.estimatedCost").doesNotExist())
                .andExpect(jsonPath("$.dueDate").doesNotExist())
                .andExpect(jsonPath("$.displayOrder").value(26));
        Map<String, Object> row = taskRow(id);
        assertThat(row.get("title")).isEqualTo("Order jasmine flowers");
        assertThat(row.get("vendor_category_id")).isNull();
        assertThat(row.get("estimated_cost")).isNull();
        assertThat(row.get("display_order")).isEqualTo(26);

        update(id, Map.of("title", "Order jasmine flowers", "displayOrder", 3))
                .andExpect(jsonPath("$.displayOrder").value(3));

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Task not found"));
    }

    @Test
    void defaultTaskCanBeDeleted() throws Exception {
        createDefaults();
        long id = taskId(couple, "Book a dancing troupe");

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        assertThat(taskCount(couple)).isEqualTo(24);
    }

    @Test
    void unknownTaskIs404() throws Exception {
        mockMvc.perform(get(URL + "/999999999").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());
    }

    // ---- Validation ----

    @Test
    void invalidBodiesAre400WithFieldErrors() throws Exception {
        create(Map.of("title", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        create(Map.of("title", "x".repeat(121)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        create(Map.of("title", "Cake", "estimatedCost", -1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("estimatedCost"));
        create(Map.of("title", "Cake", "estimatedCost", new BigDecimal("10.555")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("estimatedCost"));
        // Exactly 120 is fine
        create(Map.of("title", "x".repeat(120))).andExpect(status().isCreated());
    }

    @Test
    void unknownOrInactiveVendorCategoryIs400() throws Exception {
        create(Map.of("title", "Cake", "vendorCategoryId", 999999999))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.UNKNOWN_VENDOR_CATEGORY));

        long inactive = insertInactiveVendorCategory();
        create(Map.of("title", "Cake", "vendorCategoryId", inactive))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.UNKNOWN_VENDOR_CATEGORY));

        long id = createdId(Map.of("title", "Cake"));
        update(id, Map.of("title", "Cake", "vendorCategoryId", inactive))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.UNKNOWN_VENDOR_CATEGORY));
        assertThat(taskRow(id).get("vendor_category_id")).isNull();
    }

    @Test
    void unchangedInactiveVendorCategoryCanStillBeEdited() throws Exception {
        long inactive = insertInactiveVendorCategory();
        long id = createdId(Map.of("title", "Cake"));
        // Category switched off after the task got it
        jdbc.update("UPDATE task SET vendor_category_id = ? WHERE id = ?", inactive, id);

        update(id, Map.of("title", "Wedding cake", "vendorCategoryId", inactive))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Wedding cake"));
    }

    // ---- Ownership ----

    @Test
    void anotherCouplesTaskIs404AndStaysUnchanged() throws Exception {
        Long other = insertUser("COUPLE");
        createDefaultsFor(other);
        long theirs = taskId(other, "Book a photographer");

        mockMvc.perform(get(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Task not found"));
        update(theirs, Map.of("title", "Hijacked"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(URL + "/" + theirs).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound());

        assertThat(taskRow(theirs).get("title")).isEqualTo("Book a photographer");
        assertThat(taskCount(other)).isEqualTo(25);
    }

    // Required by LP: create AND update
    @Test
    void anotherCouplesBudgetCategoryIs404OnCreateAndUpdate() throws Exception {
        Long other = insertUser("COUPLE");
        createDefaultsFor(other);
        long theirCategory = budgetCategoryId(other, "Venue & reception");

        create(Map.of("title", "Sneaky task", "budgetCategoryId", theirCategory))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Budget category not found"));
        assertThat(taskCount(couple)).isEqualTo(25);

        long mine = taskId(couple, "Book a reception hall");
        long myCategory = budgetCategoryId(couple, "Venue & reception");
        update(mine, Map.of("title", "Book a reception hall", "vendorCategoryId", vendorCategoryId("RECEPTION_HALL"),
                "budgetCategoryId", theirCategory))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Budget category not found"));
        assertThat(taskRow(mine).get("budget_category_id")).isEqualTo(myCategory);
    }

    // ---- Package rules (LP's final decisions 7 and 8) ----

    @Test
    void taskWithActivePackageCantBeDeleted() throws Exception {
        long id = taskWithPackage("Book a photographer", "AWAITING_PAYMENT");

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.TASK_DELETE_NOT_ALLOWED))
                .andExpect(jsonPath("$.message").value("Cancel the booking request first."));
        assertThat(taskCount(couple)).isEqualTo(25);
    }

    @Test
    void cancelledTaskWithPackageCanBeDeleted() throws Exception {
        long id = taskWithPackage("Book a photographer", "CANCELLED");

        mockMvc.perform(delete(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        assertThat(taskCount(couple)).isEqualTo(24);
    }

    @Test
    void vendorCategoryIsLockedWhileThePackageIsActive() throws Exception {
        long id = ownTaskWithPackage("Book a photographer for the homecoming", "CONFIRMED");
        long photographer = vendorCategoryId("PHOTOGRAPHER");

        update(id, Map.of("title", "Book a photographer", "vendorCategoryId", vendorCategoryId("VIDEOGRAPHER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.TASK_CATEGORY_LOCKED))
                .andExpect(jsonPath("$.message").value(TaskErrorCodes.CATEGORY_LOCKED_MESSAGE));
        // Leaving it out is a change too
        update(id, Map.of("title", "Book a photographer"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.TASK_CATEGORY_LOCKED));
        Map<String, Object> row = taskRow(id);
        assertThat(row.get("vendor_category_id")).isEqualTo(photographer);
        assertThat(row.get("title")).isEqualTo("Book a photographer for the homecoming");

        update(id, Map.of("title", "Book the photographer", "vendorCategoryId", photographer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Book the photographer"));
    }

    @Test
    void ownCancelledTaskWithPackageCanChangeCategory() throws Exception {
        long id = ownTaskWithPackage("Book a photographer for the homecoming", "CANCELLED");
        long videographer = vendorCategoryId("VIDEOGRAPHER");

        update(id, Map.of("title", "Book a videographer", "vendorCategoryId", videographer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vendorCategoryId").value(videographer));
        assertThat(taskRow(id).get("vendor_category_id")).isEqualTo(videographer);
    }

    // ---- Default tasks keep their vendor category (SMW-143) ----

    @Test
    void defaultTaskCategoryCantChange() throws Exception {
        createDefaults();
        long florist = vendorCategoryId("FLORIST");
        long photographer = taskId(couple, "Book a photographer");
        long guestList = taskId(couple, "Prepare the guest list");

        // Another category, none at all, and one on a default task without a vendor
        assertDefaultCategoryLocked(photographer, Map.of("title", "Changed", "vendorCategoryId", florist));
        assertDefaultCategoryLocked(photographer, Map.of("title", "Changed"));
        assertDefaultCategoryLocked(guestList, Map.of("title", "Changed", "vendorCategoryId", florist));
    }

    @Test
    void otherFieldsOfADefaultTaskCanChange() throws Exception {
        createDefaults();
        long id = taskId(couple, "Book a photographer");
        long photographer = vendorCategoryId("PHOTOGRAPHER");
        long decor = budgetCategoryId(couple, "Decoration & flowers");

        update(id, Map.of("title", "Book our photographer", "vendorCategoryId", photographer,
                "budgetCategoryId", decor, "estimatedCost", 90000, "dueDate", "2027-03-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Book our photographer"))
                .andExpect(jsonPath("$.vendorCategoryId").value(photographer))
                .andExpect(jsonPath("$.budgetCategoryId").value(decor))
                .andExpect(jsonPath("$.estimatedCost").value(90000))
                .andExpect(jsonPath("$.dueDate").value("2027-03-01"));

        // Without a vendor: leaving the category out is no change
        update(taskId(couple, "Prepare the guest list"), Map.of("title", "Write the guest list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Write the guest list"));
    }

    @Test
    void defaultTaskChangedBeforeTheRuleCanStillBeEdited() throws Exception {
        createDefaults();
        long id = taskId(couple, "Book a photographer");
        long florist = vendorCategoryId("FLORIST");
        jdbc.update("UPDATE task SET vendor_category_id = ? WHERE id = ?", florist, id);

        update(id, Map.of("title", "Book the flowers", "vendorCategoryId", florist))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Book the flowers"));
    }

    @Test
    void ownTaskCategoryCanChange() throws Exception {
        long florist = vendorCategoryId("FLORIST");
        long id = createdId(Map.of("title", "Order the cake", "vendorCategoryId", vendorCategoryId("WEDDING_CAKE")));

        update(id, Map.of("title", "Order the flowers", "vendorCategoryId", florist))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vendorCategoryId").value(florist));
    }

    // Required by LP: PUT never touches package, price or status, even when the body sends them
    @Test
    void updateNeverChangesPackagePriceOrStatus() throws Exception {
        long id = taskWithPackage("Book a photographer", "AWAITING_PAYMENT");
        long photographer = vendorCategoryId("PHOTOGRAPHER");
        Map<String, Object> before = taskRow(id);

        update(id, Map.of("title", "Book a photographer", "vendorCategoryId", photographer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.selectedPrice").value(150000.00));
        assertPackageUnchanged(id, before);

        String sneaky = """
                {"title":"Book a photographer","vendorCategoryId":%d,"selectedVendorPackageId":null,
                 "status":"NO_VENDOR","selectedPrice":0,"externalVendorName":"Someone"}
                """.formatted(photographer);
        mockMvc.perform(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(sneaky)
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"));
        assertPackageUnchanged(id, before);
        assertThat(taskRow(id).get("external_vendor_name")).isNull();
    }

    @Test
    void updateKeepsTheExternalVendor() throws Exception {
        createDefaults();
        long id = taskId(couple, "Book a florist");
        jdbc.update("""
                UPDATE task SET status = 'EXTERNAL_VENDOR', external_vendor_name = 'Nimal Flowers',
                external_vendor_contact = '0771234567', external_price = 40000.00 WHERE id = ?
                """, id);

        update(id, Map.of("title", "Book the florist", "vendorCategoryId", vendorCategoryId("FLORIST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalVendorName").value("Nimal Flowers"));
        Map<String, Object> row = taskRow(id);
        assertThat(row.get("status")).isEqualTo("EXTERNAL_VENDOR");
        assertThat(row.get("external_vendor_contact")).isEqualTo("0771234567");
        assertThat((BigDecimal) row.get("external_price")).isEqualByComparingTo("40000.00");
    }

    // ---- Helpers ----

    private void assertPackageUnchanged(long id, Map<String, Object> before) {
        Map<String, Object> after = taskRow(id);
        assertThat(after.get("selected_vendor_package_id")).isEqualTo(before.get("selected_vendor_package_id"));
        assertThat((BigDecimal) after.get("selected_price"))
                .isEqualByComparingTo((BigDecimal) before.get("selected_price"));
        assertThat(after.get("status")).isEqualTo(before.get("status"));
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

    // Through the API, so the real lazy defaults run
    private void createDefaults() throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
    }

    private void createDefaultsFor(Long coupleId) throws Exception {
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, tokenFor(coupleId))).andExpect(status().isOk());
    }

    // A default task with a real package row (vendor_package is on dev since SMW-60, no SN code needed)
    private long taskWithPackage(String title, String status) throws Exception {
        createDefaults();
        return withPackage(taskId(couple, title), status);
    }

    // The same on a photographer task the couple added
    private long ownTaskWithPackage(String title, String status) throws Exception {
        long id = createdId(Map.of("title", title, "vendorCategoryId", vendorCategoryId("PHOTOGRAPHER")));
        return withPackage(id, status);
    }

    private long withPackage(long id, String status) {
        long packageId = insertPackage(vendorCategoryId("PHOTOGRAPHER"));
        jdbc.update("UPDATE task SET status = ?, selected_vendor_package_id = ?, selected_price = 150000.00 WHERE id = ?",
                status, packageId, id);
        return id;
    }

    private void assertDefaultCategoryLocked(long id, Map<String, Object> body) throws Exception {
        Map<String, Object> before = taskRow(id);
        update(id, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.TASK_CATEGORY_LOCKED))
                .andExpect(jsonPath("$.message").value(TaskErrorCodes.DEFAULT_CATEGORY_LOCKED_MESSAGE));
        assertThat(taskRow(id)).isEqualTo(before);
    }

    private long insertPackage(long categoryId) {
        Long vendorUser = insertUser("VENDOR");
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

    private long insertInactiveVendorCategory() {
        Long id = insert("""
                INSERT INTO vendor_category (code, name, display_order, active, created_at, updated_at)
                VALUES (?, 'Old category', 99, FALSE, now(6), now(6))
                """, "TEST_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        createdCategories.add(id);
        return id;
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

    private long vendorCategoryId(String code) {
        return jdbc.queryForObject("SELECT id FROM vendor_category WHERE code = ?", Long.class, code);
    }

    private long budgetCategoryId(Long coupleId, String name) {
        return jdbc.queryForObject("SELECT id FROM budget_category WHERE couple_user_id = ? AND name = ?",
                Long.class, coupleId, name);
    }

    private long taskId(Long coupleId, String title) {
        return jdbc.queryForObject("SELECT id FROM task WHERE couple_user_id = ? AND title = ?",
                Long.class, coupleId, title);
    }

    private int taskCount(Long coupleId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM task WHERE couple_user_id = ?", Integer.class, coupleId);
    }

    private Map<String, Object> taskRow(long id) {
        return jdbc.queryForMap("SELECT * FROM task WHERE id = ?", id);
    }

    private static String ids(List<Long> ids) {
        return ids.isEmpty() ? "0" : String.join(",", ids.stream().map(String::valueOf).toList());
    }
}
