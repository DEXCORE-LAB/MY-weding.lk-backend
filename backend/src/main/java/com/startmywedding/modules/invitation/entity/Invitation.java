package com.startmywedding.modules.invitation.entity;

import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * A household's invitation and RSVP link. Table created by V202611261820__invitation_create_invitation_table.sql.
 * The token is a secret: never log it or put it in an error message.
 */
@Getter
@Setter
@Entity
@Table(name = "invitation", uniqueConstraints = {
        @UniqueConstraint(name = "uk_invitation_household", columnNames = "household_id"),
        @UniqueConstraint(name = "uk_invitation_token", columnNames = "token")
})
public class Invitation extends BaseEntity {

    // Plain id, not a Household link: household is in the guest module. The FK is in the database.
    @Column(name = "household_id", nullable = false, updatable = false)
    private Long householdId;

    // Stored as is so the couple can copy the link; "regenerate link" replaces it.
    @Column(name = "token", nullable = false, length = 64)
    private String token;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 10)
    private InvitationStatus status = InvitationStatus.DRAFT;

    // Set together with status SENT (the database checks it).
    @Column(name = "sent_at")
    private Instant sentAt;

    // Link closes at the end of this day, Asia/Colombo. Null means no deadline.
    @Column(name = "rsvp_deadline")
    private LocalDate rsvpDeadline;

    @Column(name = "rsvp_message", length = 500)
    private String rsvpMessage;

    @Column(name = "first_responded_at")
    private Instant firstRespondedAt;

    @Column(name = "last_responded_at")
    private Instant lastRespondedAt;
}
