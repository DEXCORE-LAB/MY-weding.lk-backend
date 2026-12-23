package com.startmywedding.modules.support.entity;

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
 * A couple's or vendor's support ticket (SMW-138). updatedAt moves with every message, so lists sort by it.
 * Table created by V202612231200__support_create_ticket_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "support_ticket", indexes = {
        @Index(name = "idx_support_ticket_user", columnList = "user_id, updated_at"),
        @Index(name = "idx_support_ticket_status", columnList = "status, updated_at")
})
public class SupportTicket extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "category", nullable = false, length = 20)
    private SupportCategory category;

    // Free text from the user, never logged
    @Column(name = "subject", nullable = false, length = 120)
    private String subject;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private SupportTicketStatus status = SupportTicketStatus.OPEN;
}
