package com.startmywedding.modules.vendor.entity;

import java.math.BigDecimal;
import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A vendor's package, public or private. Table created by V202611261003__vendor_create_package_tables.sql.
 * Soft deleted: rows with deleted_at set are hidden from every normal query.
 */
@Getter
@Setter
@Entity
@Table(name = "vendor_package", indexes = @Index(name = "idx_vendor_package_vendor", columnList = "vendor_id"))
@SQLRestriction("deleted_at IS NULL")
public class VendorPackage extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vendor_id", nullable = false, updatable = false)
    private Vendor vendor;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    // One total price in LKR.
    @Column(name = "price", nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    // 10 to 20, also checked by the database.
    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "advance_percent", nullable = false)
    private Integer advancePercent;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "visibility", nullable = false, length = 10)
    private PackageVisibility visibility;

    // Only for private packages. Plain id, the FK to users is in the database.
    @Column(name = "custom_for_couple_id")
    private Long customForCoupleId;

    // Public package a private one was copied from. Plain id so a deleted base doesn't break loading.
    @Column(name = "base_package_id")
    private Long basePackageId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private PackageStatus status = PackageStatus.DRAFT;

    // Set by the booking module when a booking is confirmed.
    @Column(name = "locked", nullable = false)
    private boolean locked = false;

    @Column(name = "display_order", nullable = false)
    private int displayOrder = 0;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
