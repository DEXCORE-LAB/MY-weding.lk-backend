package com.startmywedding.modules.support.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * One message in a support ticket, never edited. Table created by V202612231200__support_create_ticket_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "support_message",
        indexes = @Index(name = "idx_support_message_ticket", columnList = "ticket_id"))
public class SupportMessage extends BaseEntity {

    @Column(name = "ticket_id", nullable = false, updatable = false)
    private Long ticketId;

    // The ticket's user or an admin. An admin's id never goes into a response.
    @Column(name = "sender_id", nullable = false, updatable = false)
    private Long senderId;

    // Free text, never logged
    @Column(name = "message", nullable = false, updatable = false, length = 2000)
    private String message;
}
