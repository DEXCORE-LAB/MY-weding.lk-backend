package com.startmywedding.modules.booking.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

// Plain SQL rows for booking tests (service and event packages), so they don't use other modules' entities. Cleans up after itself.
public class BookingTestData {

    public static final BigDecimal PRICE = new BigDecimal("150000.00");

    private final JdbcTemplate jdbc;
    private final List<Long> users = new ArrayList<>();
    private final List<Long> vendors = new ArrayList<>();

    public BookingTestData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Long couple() {
        return user("COUPLE");
    }

    public Long coupleWithDate(LocalDate weddingDate) {
        Long couple = couple();
        setWeddingDate(couple, weddingDate);
        return couple;
    }

    public void setWeddingDate(Long couple, LocalDate weddingDate) {
        jdbc.update("""
                INSERT INTO wedding_details (couple_user_id, wedding_date, created_at, updated_at)
                VALUES (?, ?, now(6), now(6))
                ON DUPLICATE KEY UPDATE wedding_date = VALUES(wedding_date)
                """, couple, weddingDate);
    }

    public Long vendor(String categoryCode) {
        Long id = insert("""
                INSERT INTO vendor (user_id, category_id, business_name, district, status, created_at, updated_at)
                VALUES (?, ?, 'Booking Test Studio', 'COLOMBO', 'APPROVED', now(6), now(6))
                """, user("VENDOR"), categoryId(categoryCode));
        vendors.add(id);
        return id;
    }

    // Public and published, 15% booking fee
    public Long publishedPackage(Long vendorId) {
        return insert("""
                INSERT INTO vendor_package (vendor_id, name, description, price, advance_percent, visibility,
                                            status, created_at, updated_at)
                VALUES (?, 'Gold Album', 'Two photographers and an album', ?, 15, 'PUBLIC', 'PUBLISHED',
                        now(6), now(6))
                """, vendorId, PRICE);
    }

    // SMW-134: private package for one couple, 10% booking fee; status PUBLISHED, UNPUBLISHED or DRAFT
    public Long privatePackage(Long vendorId, Long couple, BigDecimal price, String status) {
        return insert("""
                INSERT INTO vendor_package (vendor_id, name, description, price, advance_percent, visibility,
                                            custom_for_couple_id, status, created_at, updated_at)
                VALUES (?, 'Just for you', 'Made for one couple', ?, 10, 'PRIVATE', ?, ?, now(6), now(6))
                """, vendorId, price, couple, status);
    }

    public Long task(Long couple, String categoryCode) {
        return insert("""
                INSERT INTO task (couple_user_id, title, vendor_category_id, status, display_order, is_default,
                                  created_at, updated_at)
                VALUES (?, 'Book a photographer', ?, 'NO_VENDOR', 1, FALSE, now(6), now(6))
                """, couple, categoryId(categoryCode));
    }

    public Map<String, Object> taskRow(Long taskId) {
        return jdbc.queryForMap("SELECT status, selected_vendor_package_id, selected_price FROM task WHERE id = ?",
                taskId);
    }

    public Map<String, Object> bookingRow(Long bookingId) {
        return jdbc.queryForMap("SELECT * FROM booking WHERE id = ?", bookingId);
    }

    public int bookingCount(Long couple) {
        return jdbc.queryForObject("SELECT count(*) FROM booking WHERE couple_user_id = ?", Integer.class, couple);
    }

    public Long vendorUserId(Long vendorId) {
        return jdbc.queryForObject("SELECT user_id FROM vendor WHERE id = ?", Long.class, vendorId);
    }

    public void setCoupleNames(Long couple, String bride, String groom) {
        jdbc.update("UPDATE users SET bride_name = ?, groom_name = ? WHERE id = ?", bride, groom, couple);
    }

    public int taskCount(Long taskId) {
        return jdbc.queryForObject("SELECT count(*) FROM task WHERE id = ?", Integer.class, taskId);
    }

    // Bookings point at tasks, packages, vendors and users, so they go first
    public void cleanUp() {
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
