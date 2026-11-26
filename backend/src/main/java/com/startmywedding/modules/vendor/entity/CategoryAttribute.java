package com.startmywedding.modules.vendor.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * An extra package field for one category, e.g. table_count for halls.
 * Table created by V202611260947__vendor_create_category_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "category_attribute",
        uniqueConstraints = @UniqueConstraint(name = "uk_category_attribute_category_key",
                columnNames = {"category_id", "attr_key"}))
public class CategoryAttribute extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private VendorCategory category;

    // Unique within the category, e.g. table_count.
    @Column(name = "attr_key", nullable = false, length = 50)
    private String attrKey;

    @Column(name = "label", nullable = false, length = 80)
    private String label;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "data_type", nullable = false, length = 20)
    private AttributeDataType dataType;

    // Optional, e.g. hours.
    @Column(name = "unit", length = 20)
    private String unit;

    @Column(name = "required", nullable = false)
    private boolean required = false;

    @Column(name = "display_order", nullable = false)
    private int displayOrder = 0;
}
