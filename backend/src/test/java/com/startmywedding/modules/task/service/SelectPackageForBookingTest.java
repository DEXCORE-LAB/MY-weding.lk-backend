package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.task.dto.response.TaskResponse;
import com.startmywedding.modules.task.entity.TaskStatus;
import com.startmywedding.modules.task.repository.TaskRepository;
import com.startmywedding.modules.vendor.service.PackageLookupService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// selectPackageForBooking with the real package lookup on a real MySQL (task-model.md section 3).
// No test transaction: each call commits, like it will when booking calls it.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ JpaConfig.class, TaskService.class, TaskPackageValidator.class, VendorQueryService.class,
        PackageLookupService.class })
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SelectPackageForBookingTest {

    private static final BigDecimal PRICE = new BigDecimal("150000.00");

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private TaskService taskService;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    private final List<Long> createdUsers = new ArrayList<>();
    private final List<Long> createdVendors = new ArrayList<>();
    private JdbcTemplate jdbc;
    private Long couple;
    private Long vendor;
    private Long task;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        couple = insertUser("COUPLE");
        vendor = insertVendor("FLORIST");
        task = insertTask(couple, "FLORIST");
    }

    // Tasks point at packages, and private packages point at couples, so the order matters
    @AfterEach
    void cleanUp() {
        jdbc.update("UPDATE vendor_category SET active = TRUE WHERE code = 'FLORIST'");
        createdUsers.forEach(id -> jdbc.update("DELETE FROM task WHERE couple_user_id = ?", id));
        createdVendors.forEach(id -> jdbc.update("DELETE FROM vendor_package WHERE vendor_id = ?", id));
        createdVendors.forEach(id -> jdbc.update("DELETE FROM vendor WHERE id = ?", id));
        createdUsers.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    // ---- Allowed ----

    @Test
    void savesThePackageAndPriceAndLeavesTheStatus() {
        Long packageId = insertPackage(vendor, null);

        TaskResponse response = taskService.selectPackageForBooking(couple, task, packageId);

        assertThat(response.selectedVendorPackageId()).isEqualTo(packageId);
        assertSelected(task, packageId, PRICE);
        assertThat(taskRepository.sumSelectedPrices(couple)).isEqualByComparingTo(PRICE);
    }

    @Test
    void privatePackageMadeForThisCoupleIsAllowed() {
        Long packageId = insertPackage(vendor, couple);

        taskService.selectPackageForBooking(couple, task, packageId);

        assertSelected(task, packageId, PRICE);
    }

    // Left to booking on purpose (LP, 15 Dec)
    @Test
    void samePackageOnTwoTasksIsAllowed() {
        Long packageId = insertPackage(vendor, null);
        Long secondTask = insertTask(couple, "FLORIST");

        taskService.selectPackageForBooking(couple, task, packageId);
        taskService.selectPackageForBooking(couple, secondTask, packageId);

        assertSelected(task, packageId, PRICE);
        assertSelected(secondTask, packageId, PRICE);
    }

    @Test
    void priceIsASnapshotUntilAPackageIsSelectedAgain() {
        Long packageId = insertPackage(vendor, null);
        taskService.selectPackageForBooking(couple, task, packageId);

        jdbc.update("UPDATE vendor_package SET price = 180000.00 WHERE id = ?", packageId);
        assertSelected(task, packageId, PRICE);

        taskService.selectPackageForBooking(couple, task, packageId);
        assertSelected(task, packageId, new BigDecimal("180000.00"));
    }

    @Test
    void selectionStaysWhenThePackageIsLaterUnavailable() {
        Long packageId = insertPackage(vendor, null);
        taskService.selectPackageForBooking(couple, task, packageId);

        jdbc.update("UPDATE vendor_package SET status = 'DRAFT', deleted_at = now(6) WHERE id = ?", packageId);
        jdbc.update("UPDATE vendor SET status = 'PENDING' WHERE id = ?", vendor);

        assertSelected(task, packageId, PRICE);
        assertThat(taskRepository.sumSelectedPrices(couple)).isEqualByComparingTo(PRICE);
    }

    // ---- Not found ----

    @Test
    void anotherCouplesTaskIs404() {
        Long packageId = insertPackage(vendor, null);
        Long otherTask = insertTask(insertUser("COUPLE"), "FLORIST");

        assertNotFound(otherTask, packageId, "Task not found");
        assertNothingSelected(otherTask);
    }

    @Test
    void unknownPackageIs404() {
        assertNotFound(task, Long.MAX_VALUE, "Package not found");
        assertNothingSelected(task);
    }

    // Same answer as an unknown id, so nobody learns that it exists
    @Test
    void privatePackageForAnotherCoupleIsTheSame404() {
        Long packageId = insertPackage(vendor, insertUser("COUPLE"));

        assertNotFound(task, packageId, "Package not found");
        assertNothingSelected(task);
    }

    // ---- Refused ----

    @ParameterizedTest
    @EnumSource(value = TaskStatus.class, names = "NO_VENDOR", mode = EnumSource.Mode.EXCLUDE)
    void onlyANoVendorTaskCanTakeAPackage(TaskStatus status) {
        Long packageId = insertPackage(vendor, null);
        jdbc.update("UPDATE task SET status = ?, external_vendor_name = ? WHERE id = ?", status.name(),
                status == TaskStatus.EXTERNAL_VENDOR ? "Nimal Flowers" : null, task);

        assertRefused(packageId, TaskErrorCodes.TASK_PACKAGE_CHANGE_NOT_ALLOWED,
                "The package can't be changed at this stage");
        assertThat(row(task)).containsEntry("status", status.name())
                .containsEntry("selected_vendor_package_id", null).containsEntry("selected_price", null);
    }

    // The deleted one is still marked PUBLISHED
    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE vendor_package SET status = 'DRAFT' WHERE id = ?",
            "UPDATE vendor_package SET deleted_at = now(6) WHERE id = ?",
            "UPDATE vendor SET status = 'PENDING' WHERE id = (SELECT vendor_id FROM vendor_package WHERE id = ?)" })
    void unavailablePackageIsRefusedAndTheOldOneStays(String makeUnavailable) {
        Long oldPackage = insertPackage(vendor, null);
        taskService.selectPackageForBooking(couple, task, oldPackage);
        Long newPackage = insertPackage(insertVendor("FLORIST"), null);
        assertThat(jdbc.update(makeUnavailable, newPackage)).isEqualTo(1);

        assertRefused(newPackage, TaskErrorCodes.PACKAGE_NOT_AVAILABLE, "This package isn't available");
        assertSelected(task, oldPackage, PRICE);
    }

    @Test
    void packageFromAnotherCategoryIsRefused() {
        Long packageId = insertPackage(insertVendor("PHOTOGRAPHER"), null);

        assertRefused(packageId, TaskErrorCodes.PACKAGE_CATEGORY_MISMATCH,
                "This package is for a different vendor category");
        assertNothingSelected(task);
    }

    @Test
    void taskWithoutACategoryIsRefusedAndNotFilledIn() {
        Long packageId = insertPackage(vendor, null);
        jdbc.update("UPDATE task SET vendor_category_id = NULL WHERE id = ?", task);

        assertRefused(packageId, TaskErrorCodes.PACKAGE_CATEGORY_MISMATCH,
                "Choose a vendor category for this task first");
        assertNothingSelected(task);
        assertThat(row(task)).containsEntry("vendor_category_id", null);
    }

    @Test
    void switchedOffCategoryIsRefused() {
        Long packageId = insertPackage(vendor, null);
        jdbc.update("UPDATE vendor_category SET active = FALSE WHERE code = 'FLORIST'");

        assertRefused(packageId, TaskErrorCodes.PACKAGE_CATEGORY_MISMATCH,
                "This package is for a different vendor category");
        assertNothingSelected(task);
    }

    // ---- Inside booking's own transaction ----

    @Test
    void joinsTheCallersTransaction() {
        Long packageId = insertPackage(vendor, null);
        TransactionTemplate booking = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> booking.executeWithoutResult(status -> {
            taskService.selectPackageForBooking(couple, task, packageId);
            // Proves the selection was really written before the failure
            taskRepository.flush();
            assertSelected(task, packageId, PRICE);
            throw new IllegalStateException("booking failed");
        })).isInstanceOf(IllegalStateException.class).hasMessage("booking failed");

        assertNothingSelected(task);
    }

    // ---- Helpers ----

    private void assertNotFound(Long taskId, Long packageId, String message) {
        assertThatThrownBy(() -> taskService.selectPackageForBooking(couple, taskId, packageId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(message);
    }

    private void assertRefused(Long packageId, String code, String message) {
        BadRequestException refused = catchThrowableOfType(BadRequestException.class,
                () -> taskService.selectPackageForBooking(couple, task, packageId));
        assertThat(refused).isNotNull().hasMessage(message);
        assertThat(refused.getCode()).isEqualTo(code);
    }

    private void assertSelected(Long taskId, Long packageId, BigDecimal price) {
        assertThat(row(taskId)).containsEntry("selected_vendor_package_id", packageId)
                .containsEntry("selected_price", price)
                .containsEntry("status", "NO_VENDOR");
    }

    private void assertNothingSelected(Long taskId) {
        assertThat(row(taskId)).containsEntry("selected_vendor_package_id", null)
                .containsEntry("selected_price", null)
                .containsEntry("status", "NO_VENDOR");
    }

    private Map<String, Object> row(Long taskId) {
        return jdbc.queryForMap("""
                SELECT status, vendor_category_id, selected_vendor_package_id, selected_price
                FROM task WHERE id = ?
                """, taskId);
    }

    private Long insertTask(Long coupleId, String categoryCode) {
        return insert("""
                INSERT INTO task (couple_user_id, title, vendor_category_id, status, display_order, is_default,
                                  created_at, updated_at)
                VALUES (?, 'Book a florist', ?, 'NO_VENDOR', 1, FALSE, now(6), now(6))
                """, coupleId, categoryId(categoryCode));
    }

    private Long insertVendor(String categoryCode) {
        Long id = insert("""
                INSERT INTO vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                VALUES (?, ?, 'Test Vendor', 'COLOMBO', 'APPROVED', now(6), now(6))
                """, insertUser("VENDOR"), categoryId(categoryCode));
        createdVendors.add(id);
        return id;
    }

    // Published; private when it's made for a couple
    private Long insertPackage(Long vendorId, Long forCouple) {
        return insert("""
                INSERT INTO vendor_package (vendor_id, name, price, advance_percent, visibility,
                                            custom_for_couple_id, status, created_at, updated_at)
                VALUES (?, 'Test Package', ?, 10, ?, ?, 'PUBLISHED', now(6), now(6))
                """, vendorId, PRICE, forCouple == null ? "PUBLIC" : "PRIVATE", forCouple);
    }

    private Long insertUser(String role) {
        Long id = insert("""
                INSERT INTO users (email, password_hash, role, full_name, created_at, updated_at)
                VALUES (concat(uuid(), '@example.com'), 'hash', ?, 'Test User', now(6), now(6))
                """, role);
        createdUsers.add(id);
        return id;
    }

    private Long categoryId(String code) {
        return jdbc.queryForObject("SELECT id FROM vendor_category WHERE code = ?", Long.class, code);
    }

    private Long insert(String sql, Object... args) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, new String[] { "id" });
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, key);
        return key.getKey().longValue();
    }
}
