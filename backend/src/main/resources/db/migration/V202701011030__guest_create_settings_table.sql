-- SMW-159: the couple's own guest list settings, one row per couple. No row = nothing saved yet.
-- Must match modules/guest/entity/GuestSettings.java (Hibernate validates it at startup).
CREATE TABLE guest_settings (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    couple_user_id BIGINT      NOT NULL,
    -- Chairs in the hall, typed in by the couple. NULL = not set
    total_chairs   INT         NULL,
    created_at     DATETIME(6) NOT NULL,
    updated_at     DATETIME(6) NOT NULL,
    CONSTRAINT pk_guest_settings PRIMARY KEY (id),
    CONSTRAINT uk_guest_settings_couple UNIQUE (couple_user_id),
    CONSTRAINT fk_guest_settings_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_guest_settings_chairs CHECK (total_chairs BETWEEN 1 AND 5000)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
