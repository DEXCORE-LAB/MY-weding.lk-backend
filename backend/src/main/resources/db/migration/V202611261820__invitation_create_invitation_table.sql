-- SMW-75: one invitation (RSVP link) per household (see docs/design/guest-model.md).
-- Must match modules/invitation/entity/Invitation.java (Hibernate validates it at startup).
CREATE TABLE invitation (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    household_id       BIGINT       NOT NULL,
    -- Binary collation so the token lookup is case-sensitive
    token              VARCHAR(64)  CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    status             VARCHAR(10)  NOT NULL DEFAULT 'DRAFT',
    sent_at            DATETIME(6)  NULL,
    rsvp_deadline      DATE         NULL,
    rsvp_message       VARCHAR(500) NULL,
    first_responded_at DATETIME(6)  NULL,
    last_responded_at  DATETIME(6)  NULL,
    created_at         DATETIME(6)  NOT NULL,
    updated_at         DATETIME(6)  NOT NULL,
    CONSTRAINT pk_invitation PRIMARY KEY (id),
    -- Also serves the household_id FK
    CONSTRAINT uk_invitation_household UNIQUE (household_id),
    CONSTRAINT uk_invitation_token UNIQUE (token),
    CONSTRAINT fk_invitation_household FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT chk_invitation_sent CHECK (
        (status = 'DRAFT' AND sent_at IS NULL)
        OR (status = 'SENT' AND sent_at IS NOT NULL)
    ),
    CONSTRAINT chk_invitation_responded CHECK (
        (first_responded_at IS NULL AND last_responded_at IS NULL)
        OR (first_responded_at IS NOT NULL AND last_responded_at IS NOT NULL
            AND first_responded_at <= last_responded_at)
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
