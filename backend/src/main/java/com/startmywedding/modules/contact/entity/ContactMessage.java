package com.startmywedding.modules.contact.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A message sent through the public contact form.
 * Table created by V202611291242__contact_create_contact_message_table.sql.
 */
// No @ToString on purpose, so the visitor's text can't end up in a log
@Getter
@Setter
@Entity
@Table(name = "contact_message")
public class ContactMessage extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "subject", nullable = false, length = 150)
    private String subject;

    @Column(name = "message", nullable = false, length = 2000)
    private String message;
}
