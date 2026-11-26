package com.startmywedding.modules.vendor.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * The value of one category field for one package. Table created by V202611261003__vendor_create_package_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "package_attribute_value",
        uniqueConstraints = @UniqueConstraint(name = "uk_package_attribute_value_package_attribute",
                columnNames = {"package_id", "attribute_id"}))
public class PackageAttributeValue extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "package_id", nullable = false, updatable = false)
    private VendorPackage vendorPackage;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attribute_id", nullable = false, updatable = false)
    private CategoryAttribute attribute;

    // Stored as text; the service checks it matches the attribute's data type.
    @Column(name = "attr_value", nullable = false, length = 255)
    private String attrValue;
}
