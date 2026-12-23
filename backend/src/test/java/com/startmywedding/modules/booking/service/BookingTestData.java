package com.startmywedding.modules.booking.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

// Plain SQL rows for booking service tests, so they don't use other modules' entities. Cleans up after itself.
class BookingTestData {

    static final BigDecimal PRICE = new BigDecimal("150000.00");

    private final JdbcTemplate jdbc;
    private final List<Long> users = new ArrayList<>();
    private final List<Long> vendors = new ArrayList<>();

    BookingTestData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Long couple() {
        return user("COUPLE");
    }

    Long coupleWithDate(LocalDate weddingDate) {
        Long couple = couple();
        setWeddingDate(couple, weddingDate);
        return couple;
    }

    void setWeddingDate(Long couple, LocalDate weddingDate) {
        jdbc.update("""
                INSERT INTO wedding_details (couple_user_id, wedding_date, created_at, updated_at)
                VALUES (?, ?, now(6), now(6))
                ON DUPLICATE KEY UPDATE wedding_date = VALUES(wedding_date)
                """, couple, weddingDate);
    }

    Long vendor(String categoryCode) {
        Long id = insert("""
                INSERT INTO vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                VALUES (?, ?, 'Booking Test Studio', 'COLOMBO', 'APPROVED', now(6), now(6))
                """, user("VENDOR"), categoryId(categoryCode));
        vendors.add(id);
        return id;
    }

    // Public and published, 15% booking fee
    Long publishedPackage(Long vendorId) {
        return insert("""
                INSERT INTO vendor_package (vendor_id, name, description, price, advance_percent, visibility,
                                            status, created_at, updated_at)
                VALUES (?, 'Gold Album', 'Two photographers and an album', ?, 15, 'PUBLIC', 'PUBLISHED',
                        now(6), now(6))
                """, vendorId, PRICE);
    }

    Long task(Long couple, String categoryCode) {
        return insert("""
                INSERT INTO task (couple_user_id, title, vendor_category_id, status, display_order, is_default,
                                  created_at, updated_at)
                VALUES (?, 'Book a photographer', ?, 'NO_VENDOR', 1, FALSE, now(6), now(6))
                """, couple, categoryId(categoryCode));
    }

    Map<String, Object> taskRow(Long taskId) {
        return jdbc.queryForMap("SELECT status, selected_vendor_package_id, selected_price FROM task WHERE id = ?",
                taskId);
    }

    Map<String, Object> bookingRow(Long bookingId) {
        return jdbc.queryForMap("SELECT * FROM booking WHERE id = ?", bookingId);
    }

    int bookingCount(Long couple) {
        return jdbc.queryForObject("SELECT count(*) FROM booking WHERE couple_user_id = ?", Integer.class, couple);
    }

    Long vendorUserId(Long vendorId) {
        return jdbc.queryForObject("SELECT user_id FROM vendor WHERE id = ?", Long.class, vendorId);
    }

    void setCoupleNames(Long couple, String bride, String groom) {
        jdbc.update("UPDATE users SET bride_name = ?, groom_name = ? WHERE id = ?", bride, groom, couple);
    }

    int taskCount(Long taskId) {
        return jdbc.queryForObject("SELECT count(*) FROM task WHERE id = ?", Integer.class, taskId);
    }

    // Bookings point at tasks, packages, vendors and users, so they go first
    void cleanUp() {
        users.forEach(id -> jdbc.update("DELETE FROM booking WHERE couple_user_id = ?", id));
        users.forEach(id -> jdbc.update("DELETE FROM task WHERE couple_user_id = ?", id));
        vendors.forEach(id -> jdbc.update("DELETE FROM vendor_package WHERE vendor_id = ?", id));
        vendors.forEach(id -> jdbc.update("DELETE FROM vendor WHERE id = ?", id));
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    private Long user(String role) {
        Long id = insert("""
                INSERT INTO users (email, password_hash, role, full_name, created_at, updated_at)
                VALUES (concat(uuid(), '@booking-test.local'), 'hash', ?, 'Test User', now(6), now(6))
                """, role);
        users.add(id);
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
