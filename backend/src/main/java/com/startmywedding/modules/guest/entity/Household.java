package com.startmywedding.modules.guest.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A family or group of guests. Table created by V202611261639__guest_create_household_and_guest_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "household", indexes = @Index(name = "idx_household_couple", columnList = "couple_user_id"))
public class Household extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    // Column added by V202701011000__guest_add_household_type.sql
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "type", nullable = false, length = 10)
    private HouseholdType type = HouseholdType.HOUSEHOLD;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "side", nullable = false, length = 10)
    private GuestSide side;

    // Where the invitation email goes.
    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Column(name = "contact_phone", length = 20)
    private String contactPhone;

    @Column(name = "notes", length = 500)
    private String notes;
}
