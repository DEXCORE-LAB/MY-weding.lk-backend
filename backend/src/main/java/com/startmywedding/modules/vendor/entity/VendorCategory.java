package com.startmywedding.modules.vendor.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * A vendor category, e.g. RECEPTION_HALL. Table created by V202611260947__vendor_create_category_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "vendor_category",
        uniqueConstraints = @UniqueConstraint(name = "uk_vendor_category_code", columnNames = "code"))
public class VendorCategory extends BaseEntity {

    // Stable key used by the API and the frontend.
    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "display_order", nullable = false)
    private int displayOrder = 0;

    // Inactive categories are hidden from the public list.
    @Column(name = "active", nullable = false)
    private boolean active = true;
}
