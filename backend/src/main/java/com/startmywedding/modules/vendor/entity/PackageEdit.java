package com.startmywedding.modules.vendor.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * One row per package edit, for the 2 edits per month rule. createdAt is the edit time.
 * Table created by V202611261003__vendor_create_package_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "package_edit",
        indexes = @Index(name = "idx_package_edit_package_created", columnList = "package_id, created_at"))
public class PackageEdit extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "package_id", nullable = false, updatable = false)
    private VendorPackage vendorPackage;
}
