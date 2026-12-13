package com.startmywedding.modules.vendor.entity;

import java.time.Instant;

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
 * One submitted vendor application (SMW-96). Table created by V202612101843__vendor_add_application_table.sql.
 * A re-apply adds a new row; old rows are kept as history.
 */
@Getter
@Setter
@Entity
@Table(name = "vendor_application",
        indexes = {
                @Index(name = "idx_vendor_application_vendor", columnList = "vendor_id, submitted_at"),
                @Index(name = "idx_vendor_application_status", columnList = "status, submitted_at")
        })
public class VendorApplication extends BaseEntity {

    // Plain id, the FK is in the database
    @Column(name = "vendor_id", nullable = false)
    private Long vendorId;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    // Opaque key from the private storage, never a URL
    @Column(name = "proof_document_key", length = 255)
    private String proofDocumentKey;

    @Column(name = "social_link", length = 500)
    private String socialLink;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private VendorApplicationStatus status = VendorApplicationStatus.PENDING;

    // Review columns, filled by the admin review (SMW-105). Comma-separated RejectionReason codes
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    // Optional text from the admin
    @Column(name = "rejection_note", length = 500)
    private String rejectionNote;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    // Admin user id, plain Long like other user links
    @Column(name = "reviewed_by")
    private Long reviewedBy;
}
