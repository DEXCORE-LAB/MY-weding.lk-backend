-- SMW-96: vendor application history (one row per submission) and the verified-document flag.
-- Must match modules/vendor/entity/Vendor.java and VendorApplication.java (Hibernate validates them at startup).

-- True only when the latest application came with a PDF
ALTER TABLE vendor
    ADD COLUMN verified_document BOOLEAN NOT NULL DEFAULT FALSE AFTER instagram_url;

-- Rows are never deleted; the review columns are filled by the admin review (SMW-105)
CREATE TABLE vendor_application (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    vendor_id          BIGINT       NOT NULL,
    submitted_at       DATETIME(6)  NOT NULL,
    proof_document_key VARCHAR(255) NULL,
    social_link        VARCHAR(500) NULL,
    status             VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    rejection_reason   VARCHAR(500) NULL,
    reviewed_at        DATETIME(6)  NULL,
    reviewed_by        BIGINT       NULL,
    created_at         DATETIME(6)  NOT NULL,
    updated_at         DATETIME(6)  NOT NULL,
    CONSTRAINT pk_vendor_application PRIMARY KEY (id),
    CONSTRAINT fk_vendor_application_vendor FOREIGN KEY (vendor_id) REFERENCES vendor (id),
    CONSTRAINT fk_vendor_application_reviewed_by FOREIGN KEY (reviewed_by) REFERENCES users (id),
    -- Every application needs a PDF or a social link
    CONSTRAINT ck_vendor_application_proof CHECK (proof_document_key IS NOT NULL OR social_link IS NOT NULL),
    INDEX idx_vendor_application_vendor (vendor_id, submitted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
