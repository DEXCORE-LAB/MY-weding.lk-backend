-- SMW-94: couple names and when the terms were accepted. Phone stays in the existing phone column.
-- Nullable: older couples, admins, vendors and (later) Google sign-ups have none.
-- Must match modules/user/entity/User.java (Hibernate validates it at startup).
ALTER TABLE users
    ADD COLUMN bride_name        VARCHAR(60) NULL AFTER full_name,
    ADD COLUMN groom_name        VARCHAR(60) NULL AFTER bride_name,
    ADD COLUMN terms_accepted_at DATETIME(6) NULL AFTER vendor_status,
    -- "Bride & Groom" with two 60-character names is 123 characters
    MODIFY COLUMN full_name      VARCHAR(125) NOT NULL;

-- One-way, like vendor_status: only couples can have bride/groom names
ALTER TABLE users
    ADD CONSTRAINT ck_users_couple_names_only_couples
        CHECK (role = 'COUPLE' OR (bride_name IS NULL AND groom_name IS NULL));
