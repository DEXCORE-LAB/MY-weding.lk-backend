package com.startmywedding.modules.vendor.entity;

import java.math.BigDecimal;

import org.hibernate.annotations.JdbcTypeCode;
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
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * A vendor's business profile. Table created by V202611260959__vendor_create_vendor_table.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "vendor",
        uniqueConstraints = @UniqueConstraint(name = "uk_vendor_user", columnNames = "user_id"),
        indexes = {
                @Index(name = "idx_vendor_category", columnList = "category_id"),
                @Index(name = "idx_vendor_district", columnList = "district"),
                @Index(name = "idx_vendor_status", columnList = "status")
        })
public class Vendor extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "user_id", nullable = false)
    private Long userId;

    // Set once on create, never changed.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false, updatable = false)
    private VendorCategory category;

    @Column(name = "business_name", nullable = false, length = 120)
    private String businessName;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "district", nullable = false, length = 30)
    private District district;

    @Column(name = "address", length = 255)
    private String address;

    // Map pin, optional.
    @Column(name = "latitude", precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "email", length = 120)
    private String email;

    @Column(name = "website_url", length = 255)
    private String websiteUrl;

    @Column(name = "facebook_url", length = 255)
    private String facebookUrl;

    @Column(name = "instagram_url", length = 255)
    private String instagramUrl;

    // True only when the latest application came with a PDF
    @Column(name = "verified_document", nullable = false)
    private boolean verifiedDocument = false;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private VendorStatus status = VendorStatus.PENDING;
}
