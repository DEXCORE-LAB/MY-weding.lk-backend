package com.startmywedding.modules.booking.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A couple's booking request for one vendor package (SMW-133). Table created by
 * V202612231300__booking_create_table.sql. The package, price, fee, vendor and date are copies
 * from request time, so later vendor edits don't change them.
 */
@Getter
@Setter
@Entity
@Table(name = "booking")
public class Booking extends BaseEntity {

    // Plain ids, not entity links: modules don't share entities. The FKs are in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;

    // Becomes null if the task is deleted (ON DELETE SET NULL)
    @Column(name = "task_id")
    private Long taskId;

    @Column(name = "package_id", nullable = false, updatable = false)
    private Long packageId;

    @Column(name = "vendor_id", nullable = false, updatable = false)
    private Long vendorId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private BookingStatus status = BookingStatus.PENDING;

    @Column(name = "package_name", nullable = false, length = 120, updatable = false)
    private String packageName;

    @Column(name = "package_description", columnDefinition = "TEXT", updatable = false)
    private String packageDescription;

    @Column(name = "price", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal price;

    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "booking_fee_percent", nullable = false, updatable = false)
    private Integer bookingFeePercent;

    @Column(name = "booking_fee", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal bookingFee;

    @Column(name = "vendor_business_name", nullable = false, length = 120, updatable = false)
    private String vendorBusinessName;

    @Column(name = "category_code", nullable = false, length = 40, updatable = false)
    private String categoryCode;

    // Follows the couple's wedding date while the booking is active
    @Column(name = "wedding_date", nullable = false)
    private LocalDate weddingDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "cancelled_by", length = 10)
    private BookingParty cancelledBy;

    // When the vendor accepted or rejected it
    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;
}
