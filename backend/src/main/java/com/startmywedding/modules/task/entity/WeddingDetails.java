package com.startmywedding.modules.task.entity;

import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;
import com.startmywedding.modules.vendor.entity.District;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * A couple's wedding date and venue (SMW-119), one row per couple. Table created by
 * V202612221200__task_add_wedding_details.sql. Every field is optional until the couple sets it.
 */
@Getter
@Setter
@Entity
@Table(name = "wedding_details",
        uniqueConstraints = @UniqueConstraint(name = "uk_wedding_details_couple", columnNames = "couple_user_id"))
public class WeddingDetails extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;

    // Date only, no time part
    @Column(name = "wedding_date")
    private LocalDate weddingDate;

    @Column(name = "venue_name", length = 100)
    private String venueName;

    // Vendor module's enum, used read-only (LP, 22 Dec 2026): it's only the list of district codes
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "district", length = 30)
    private District district;
}
