package com.startmywedding.modules.guest.entity;

import java.time.Instant;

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
import lombok.Getter;
import lombok.Setter;

/**
 * One person on the guest list. Table created by V202611261639__guest_create_household_and_guest_tables.sql.
 * The database only allows a table_label while rsvp_status is ACCEPTED.
 */
@Getter
@Setter
@Entity
@Table(name = "guest", indexes = @Index(name = "idx_guest_household_status", columnList = "household_id, rsvp_status"))
public class Guest extends BaseEntity {

    // Same module, so a real link. Deleting the household deletes its guests (in the database).
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "email", length = 255)
    private String email;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "side", nullable = false, length = 10)
    private GuestSide side;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "rsvp_status", nullable = false, length = 10)
    private RsvpStatus rsvpStatus = RsvpStatus.PENDING;

    // Set on every status change, so the latest change wins.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "rsvp_updated_by", length = 10)
    private RsvpUpdatedBy rsvpUpdatedBy;

    @Column(name = "rsvp_updated_at")
    private Instant rsvpUpdatedAt;

    // e.g. "Table 7". Clear it when the guest stops being ACCEPTED.
    @Column(name = "table_label", length = 30)
    private String tableLabel;
}
