package com.startmywedding.modules.guest.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * A couple's guest list settings (SMW-159), one row per couple.
 * Table created by V202701011030__guest_create_settings_table.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "guest_settings",
        uniqueConstraints = @UniqueConstraint(name = "uk_guest_settings_couple", columnNames = "couple_user_id"))
public class GuestSettings extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;

    // Null until the couple enters it
    @Column(name = "total_chairs")
    private Integer totalChairs;
}
