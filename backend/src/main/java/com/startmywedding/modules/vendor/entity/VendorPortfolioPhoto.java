package com.startmywedding.modules.vendor.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * One photo in a vendor's portfolio (SMW-122). Table created by
 * V202612261000__vendor_create_portfolio_photo_table.sql. Only the storage key is saved: URLs expire.
 */
@Getter
@Setter
@Entity
@Table(name = "vendor_portfolio_photo",
        indexes = @Index(name = "idx_vendor_portfolio_photo_vendor", columnList = "vendor_id, created_at"))
public class VendorPortfolioPhoto extends BaseEntity {

    // Plain id, the FK is in the database
    @Column(name = "vendor_id", nullable = false, updatable = false)
    private Long vendorId;

    @Column(name = "storage_key", nullable = false, length = 255, updatable = false)
    private String storageKey;

    // Null when there is no caption, never an empty string
    @Column(name = "caption", length = 100)
    private String caption;
}
