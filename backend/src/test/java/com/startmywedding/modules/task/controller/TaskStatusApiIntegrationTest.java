package com.startmywedding.modules.task.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
import com.startmywedding.modules.task.entity.TaskStatus;
import com.startmywedding.modules.task.repository.TaskRepository;
import com.startmywedding.modules.task.service.TaskErrorCodes;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

/**
 * SMW-107 step 5: PATCH /api/v1/couple/tasks/{id}/status on a real MySQL.
 * Not transactional (ensureDefaults refuses to run inside a transaction); users are deleted afterwards.
 * Start states are set with SQL, the way booking will leave them later.
 */
@WebMvcTest(TaskController.class)
@AutoConfigureDataJpa
@Import({ SecurityConfig.class, JwtService.class, SecurityErrorHandler.class, JpaConfig.class,
        VendorQueryService.class, PackageLookupService.class })
@TestPropertySource(properties = "jwt.secret=" + TaskControllerTest.TEST_SECRET)
@Testcontainers(disabledWithoutDocker = true)
class TaskStatusApiIntegrationTest {

    private static final String URL = "/api/v1/couple/tasks";
    // The columns a status change may touch
    private static final String STATE_COLUMNS = "status, selected_vendor_package_id, selected_price, "
            + "external_vendor_name, external_vendor_contact, external_price";

    // The 9 couple moves of task-model.md section 3, from the realistic start states below
    private static final Set<String> ALLOWED = Set.of(
            "NO_VENDOR>EXTERNAL_VENDOR", "NO_VENDOR>COMPLETED",
            "EXTERNAL_VENDOR>EXTERNAL_VENDOR", "EXTERNAL_VENDOR>NO_VENDOR", "EXTERNAL_VENDOR>COMPLETED",
            "CONFIRMED>COMPLETED", "COMPLETED>NO_VENDOR", "COMPLETED>EXTERNAL_VENDOR", "CANCELLED>NO_VENDOR");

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
    private TaskRepository taskRepository;

    @Autowired
    private DataSource dataSource;

    private final ObjectMapper json = new ObjectMapper();
    private final List<Long> createdUsers = new ArrayList<>();
    private final List<Long> createdPackages = new ArrayList<>();
    private final List<Long> createdVendors = new ArrayList<>();
    private JdbcTemplate jdbc;
    private Long couple;
    private String token;
    private long task;
    private Long packageId;

    @BeforeEach
    void setUp() throws Exception {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertUser("COUPLE");
        token = tokenFor(couple);
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
        task = taskId(couple, "Book a florist");
    }

    // Couples first (their tasks point at the packages), then packages, vendors, the rest
    @AfterEach
    void cleanUp() {
        createdUsers.stream().filter(id -> isCouple(id)).forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
        createdPackages.forEach(id -> jdbc.update("DELETE FROM vendor_package WHERE id = ?", id));
        createdVendors.forEach(id -> jdbc.update("DELETE FROM vendor WHERE id = ?", id));
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    // ---- The 9 allowed moves ----

    @Test
    void noVendorToExternalVendor() throws Exception {
        change(Map.of("status", "EXTERNAL_VENDOR", "externalVendorName", "  Nimal Flowers ",
                "externalVendorContact", " 0771234567 ", "externalPrice", 40000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXTERNAL_VENDOR"))
                .andExpect(jsonPath("$.externalVendorName").value("Nimal Flowers"));

        Map<String, Object> row = state();
        assertThat(row.get("status")).isEqualTo("EXTERNAL_VENDOR");
        assertThat(row.get("external_vendor_name")).isEqualTo("Nimal Flowers");
        assertThat(row.get("external_vendor_contact")).isEqualTo("0771234567");
        assertThat(externalCommitments()).isEqualByComparingTo("40000.00");
    }

    @Test
    void externalVendorEditReplacesAllThreeFields() throws Exception {
        startAs("EXTERNAL_VENDOR", false);

        change(Map.of("status", "EXTERNAL_VENDOR", "externalVendorName", "Lotus Flowers", "externalPrice", 35000))
                .andExpect(status().isOk());

        Map<String, Object> row = state();
        assertThat(row.get("external_vendor_name")).isEqualTo("Lotus Flowers");
        assertThat(row.get("external_vendor_contact")).isNull();
        assertThat(externalCommitments()).isEqualByComparingTo("35000.00");
    }

    @Test
    void externalVendorToNoVendorClearsTheVendor() throws Exception {
        startAs("EXTERNAL_VENDOR", false);

        change(Map.of("status", "NO_VENDOR")).andExpect(status().isOk());

        assertThat(state()).containsEntry("status", "NO_VENDOR").containsEntry("external_vendor_name", null)
                .containsEntry("external_vendor_contact", null).containsEntry("external_price", null);
        assertThat(externalCommitments()).isEqualByComparingTo("0");
    }

    @Test
    void noVendorToCompleted() throws Exception {
        change(Map.of("status", "COMPLETED")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        assertThat(state()).containsEntry("status", "COMPLETED").containsEntry("external_vendor_name", null);
        assertThat(externalCommitments()).isEqualByComparingTo("0");
    }

    @Test
    void externalVendorToCompletedKeepsTheVendorAndItsPrice() throws Exception {
        startAs("EXTERNAL_VENDOR", false);

        change(Map.of("status", "COMPLETED")).andExpect(status().isOk());

        assertThat(state()).containsEntry("status", "COMPLETED")
                .containsEntry("external_vendor_name", "Nimal Flowers")
                .containsEntry("external_vendor_contact", "0771234567");
        assertThat(externalCommitments()).isEqualByComparingTo("40000.00");
    }

    @Test
    void confirmedToCompletedKeepsThePackage() throws Exception {
        startAs("CONFIRMED", true);

        change(Map.of("status", "COMPLETED")).andExpect(status().isOk())
                .andExpect(jsonPath("$.selectedVendorPackageId").value(packageId));

        assertThat(state()).containsEntry("status", "COMPLETED").containsEntry("selected_vendor_package_id", packageId);
        assertThat(taskRepository.sumSelectedPrices(couple)).isEqualByComparingTo("150000.00");
    }

    @Test
    void completedToNoVendorWorksWithoutAPackage() throws Exception {
        startAs("COMPLETED", false);
        assertThat(externalCommitments()).isEqualByComparingTo("40000.00");

        change(Map.of("status", "NO_VENDOR")).andExpect(status().isOk());

        assertThat(state()).containsEntry("status", "NO_VENDOR").containsEntry("external_vendor_name", null);
        assertThat(externalCommitments()).isEqualByComparingTo("0");
    }

    @Test
    void completedToExternalVendorNeedsTheNameAgain() throws Exception {
        startAs("COMPLETED", false);
        Map<String, Object> before = state();

        change(Map.of("status", "EXTERNAL_VENDOR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.EXTERNAL_VENDOR_NAME_REQUIRED));
        assertThat(state()).isEqualTo(before);

        change(Map.of("status", "EXTERNAL_VENDOR", "externalVendorName", "Nimal Flowers", "externalPrice", 42000))
                .andExpect(status().isOk());
        assertThat(state()).containsEntry("status", "EXTERNAL_VENDOR").containsEntry("external_vendor_contact", null);
        assertThat(externalCommitments()).isEqualByComparingTo("42000.00");
    }

    @Test
    void cancelledToNoVendorClearsThePackageAndPrice() throws Exception {
        startAs("CANCELLED", true);

        change(Map.of("status", "NO_VENDOR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.selectedVendorPackageId").doesNotExist())
                .andExpect(jsonPath("$.selectedPrice").doesNotExist());

        assertThat(state()).containsEntry("status", "NO_VENDOR").containsEntry("selected_vendor_package_id", null)
                .containsEntry("selected_price", null);
    }

    // ---- Refused moves ----

    // Every pair not in the doc, from the state booking or the couple would leave it in
    @Test
    void everyOtherMoveIsRefusedAndChangesNothing() throws Exception {
        int refused = 0;
        for (TaskStatus from : TaskStatus.values()) {
            for (TaskStatus to : TaskStatus.values()) {
                if (ALLOWED.contains(from + ">" + to)) {
                    continue;
                }
                startAs(from.name(), hasPackageIn(from));
                Map<String, Object> before = state();

                // A name is sent for EXTERNAL_VENDOR, so only the move itself can be the reason
                Map<String, Object> body = new HashMap<>(Map.of("status", to.name()));
                if (to == TaskStatus.EXTERNAL_VENDOR) {
                    body.put("externalVendorName", "Someone");
                }
                change(body)
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(TaskErrorCodes.TASK_STATUS_CHANGE_NOT_ALLOWED));
                assertThat(state()).as("%s -> %s", from, to).isEqualTo(before);
                refused++;
            }
        }
        assertThat(refused).isEqualTo(49 - 9);
    }

    @Test
    void completedWithAPackageCantBeUndone() throws Exception {
        startAs("COMPLETED", true);
        Map<String, Object> before = state();

        change(Map.of("status", "NO_VENDOR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.TASK_STATUS_CHANGE_NOT_ALLOWED))
                .andExpect(jsonPath("$.message").value("This task has a vendor package"));
        change(Map.of("status", "EXTERNAL_VENDOR", "externalVendorName", "Someone"))
                .andExpect(status().isBadRequest());
        assertThat(state()).isEqualTo(before);
    }

    @Test
    void activePackageTasksRefuseTheCouplesMoves() throws Exception {
        for (String from : List.of("AWAITING_VENDOR", "AWAITING_PAYMENT", "CONFIRMED")) {
            startAs(from, true);
            Map<String, Object> before = state();

            change(Map.of("status", "NO_VENDOR"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(TaskErrorCodes.TASK_STATUS_CHANGE_NOT_ALLOWED));
            change(Map.of("status", "EXTERNAL_VENDOR", "externalVendorName", "Someone"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(TaskErrorCodes.TASK_STATUS_CHANGE_NOT_ALLOWED));
            assertThat(state()).as(from).isEqualTo(before);
        }
    }

    // ---- External fields ----

    @Test
    void blankNameIsRequired() throws Exception {
        Map<String, Object> before = state();

        change(Map.of("status", "EXTERNAL_VENDOR", "externalVendorName", "   ", "externalPrice", 1000))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.EXTERNAL_VENDOR_NAME_REQUIRED));
        assertThat(state()).isEqualTo(before);
    }

    @Test
    void externalFieldsWithAnotherTargetAreRejected() throws Exception {
        startAs("EXTERNAL_VENDOR", false);
        Map<String, Object> before = state();

        change(Map.of("status", "COMPLETED", "externalVendorName", "New name"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.EXTERNAL_VENDOR_FIELDS_NOT_ALLOWED));
        change(Map.of("status", "NO_VENDOR", "externalPrice", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(TaskErrorCodes.EXTERNAL_VENDOR_FIELDS_NOT_ALLOWED));
        assertThat(state()).isEqualTo(before);
    }

    @Test
    void unknownFieldsAreIgnored() throws Exception {
        long otherPackage = insertPackage();

        change(Map.of("status", "COMPLETED", "selectedVendorPackageId", otherPackage, "selectedPrice", 5))
                .andExpect(status().isOk());
        assertThat(state()).containsEntry("status", "COMPLETED").containsEntry("selected_vendor_package_id", null)
                .containsEntry("selected_price", null);
    }

    // ---- Ownership ----

    @Test
    void anotherCouplesTaskIs404AndStaysUnchanged() throws Exception {
        Long other = insertUser("COUPLE");
        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, tokenFor(other))).andExpect(status().isOk());
        long theirs = taskId(other, "Book a florist");

        mockMvc.perform(patch(URL + "/" + theirs + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Task not found"));
        assertThat(jdbc.queryForObject("SELECT status FROM task WHERE id = ?", String.class, theirs))
                .isEqualTo("NO_VENDOR");
    }

    // ---- Helpers ----

    // Booking statuses and CANCELLED come with a package; the couple's own statuses without
    private static boolean hasPackageIn(TaskStatus status) {
        return switch (status) {
            case AWAITING_VENDOR, AWAITING_PAYMENT, CONFIRMED, CANCELLED -> true;
            default -> false;
        };
    }

    // Puts the task into a state with SQL; EXTERNAL_VENDOR and COMPLETED without a package get an outside vendor
    private void startAs(String status, boolean withPackage) {
        boolean external = !withPackage && (status.equals("EXTERNAL_VENDOR") || status.equals("COMPLETED"));
        Long pkg = withPackage ? packageId() : null;
        jdbc.update("""
                UPDATE task SET status = ?, selected_vendor_package_id = ?, selected_price = ?,
                external_vendor_name = ?, external_vendor_contact = ?, external_price = ? WHERE id = ?
                """, status, pkg, withPackage ? new BigDecimal("150000.00") : null,
                external ? "Nimal Flowers" : null, external ? "0771234567" : null,
                external ? new BigDecimal("40000.00") : null, task);
    }

    private ResultActions change(Map<String, Object> body) throws Exception {
        return mockMvc.perform(patch(URL + "/" + task + "/status").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)).header(HttpHeaders.AUTHORIZATION, token));
    }

    private Map<String, Object> state() {
        return jdbc.queryForMap("SELECT " + STATE_COLUMNS + " FROM task WHERE id = ?", task);
    }

    private BigDecimal externalCommitments() {
        return taskRepository.sumExternalPrices(couple);
    }

    private Long packageId() {
        if (packageId == null) {
            packageId = insertPackage();
        }
        return packageId;
    }

    // vendor_package is on dev since SMW-60, so no SN code is needed
    private long insertPackage() {
        Long vendorUser = insertUser("VENDOR");
        long category = jdbc.queryForObject("SELECT id FROM vendor_category WHERE code = 'FLORIST'", Long.class);
        Long vendor = insert("""
                INSERT INTO vendor (user_id, category_id, business_name, district, created_at, updated_at)
                VALUES (?, ?, 'Test Vendor', 'COLOMBO', now(6), now(6))
                """, vendorUser, category);
        createdVendors.add(vendor);
        Long id = insert("""
                INSERT INTO vendor_package (vendor_id, name, price, advance_percent, visibility, created_at, updated_at)
                VALUES (?, 'Test Package', 150000.00, 10, 'PUBLIC', now(6), now(6))
                """, vendor);
        createdPackages.add(id);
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

    private boolean isCouple(Long id) {
        return "COUPLE".equals(jdbc.queryForList("SELECT role FROM users WHERE id = ?", String.class, id)
                .stream().findFirst().orElse(null));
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

    private long taskId(Long coupleId, String title) {
        return jdbc.queryForObject("SELECT id FROM task WHERE couple_user_id = ? AND title = ?",
                Long.class, coupleId, title);
    }
}
