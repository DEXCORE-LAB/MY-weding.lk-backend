-- SMW-105: the admin's note for a rejection. rejection_reason now holds the reason codes, comma-separated.
-- Must match modules/vendor/entity/VendorApplication.java (Hibernate validates it at startup).
ALTER TABLE vendor_application
    ADD COLUMN rejection_note VARCHAR(500) NULL AFTER rejection_reason,
    -- For the admin list: one status, newest first
    ADD INDEX idx_vendor_application_status (status, submitted_at);
