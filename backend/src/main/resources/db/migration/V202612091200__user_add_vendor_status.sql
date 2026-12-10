-- SMW-90: vendor account status. Only APPROVED vendors can log in. NULL for couples and admins.
-- Must match modules/user/entity/User.java (Hibernate validates it at startup).
ALTER TABLE users
    ADD COLUMN vendor_status VARCHAR(30) NULL AFTER email_verified,
    ADD INDEX idx_users_vendor_status (vendor_status);

-- Existing vendors: a vendor row (only the demo seeder makes them so far) decides the status;
-- without one, it depends on whether the email was verified. vendor is only read here.
UPDATE users u
    LEFT JOIN vendor v ON v.user_id = u.id
SET u.vendor_status = CASE
        WHEN v.status IN ('APPROVED', 'SUSPENDED') THEN 'APPROVED'
        WHEN v.status = 'PENDING' THEN 'PENDING_REVIEW'
        WHEN v.status = 'REJECTED' THEN 'REJECTED'
        WHEN u.email_verified THEN 'APPLICATION_NOT_SUBMITTED'
        ELSE 'EMAIL_NOT_VERIFIED'
    END
WHERE u.role = 'VENDOR';

-- Couples and admins never get a vendor status
ALTER TABLE users
    ADD CONSTRAINT ck_users_vendor_status_only_vendors CHECK (role = 'VENDOR' OR vendor_status IS NULL);
