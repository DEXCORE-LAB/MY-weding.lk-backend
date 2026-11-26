-- SMW-75: a couple's households and their guests (see docs/design/guest-model.md).
-- Must match modules/guest/entity/Household.java and Guest.java (Hibernate validates it at startup).
CREATE TABLE household (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    couple_user_id BIGINT       NOT NULL,
    name           VARCHAR(100) NOT NULL,
    side           VARCHAR(10)  NOT NULL,
    contact_email  VARCHAR(255) NULL,
    contact_phone  VARCHAR(20)  NULL,
    notes          VARCHAR(500) NULL,
    created_at     DATETIME(6)  NOT NULL,
    updated_at     DATETIME(6)  NOT NULL,
    CONSTRAINT pk_household PRIMARY KEY (id),
    CONSTRAINT fk_household_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_household_couple (couple_user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE guest (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    household_id    BIGINT       NOT NULL,
    full_name       VARCHAR(100) NOT NULL,
    phone           VARCHAR(20)  NULL,
    email           VARCHAR(255) NULL,
    side            VARCHAR(10)  NOT NULL,
    rsvp_status     VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    rsvp_updated_by VARCHAR(10)  NULL,
    rsvp_updated_at DATETIME(6)  NULL,
    table_label     VARCHAR(30)  NULL,
    created_at      DATETIME(6)  NOT NULL,
    updated_at      DATETIME(6)  NOT NULL,
    CONSTRAINT pk_guest PRIMARY KEY (id),
    CONSTRAINT fk_guest_household FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    -- Only confirmed guests get a table
    CONSTRAINT chk_guest_table CHECK (table_label IS NULL OR rsvp_status = 'ACCEPTED'),
    CONSTRAINT chk_guest_rsvp_updated CHECK (
        (rsvp_updated_by IS NULL AND rsvp_updated_at IS NULL)
        OR (rsvp_updated_by IS NOT NULL AND rsvp_updated_at IS NOT NULL)
    ),
    -- Also serves the household_id FK
    INDEX idx_guest_household_status (household_id, rsvp_status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
