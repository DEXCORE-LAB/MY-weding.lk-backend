-- SMW-119: the couple's wedding date and venue, one row per couple. Everything nullable: not set yet.
-- No row = nothing saved. Must match modules/task/entity/WeddingDetails.java (Hibernate validates it at startup).
CREATE TABLE wedding_details (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    couple_user_id BIGINT       NOT NULL,
    wedding_date   DATE         NULL,
    venue_name     VARCHAR(100) NULL,
    -- Same codes as vendor.district (vendor module's District enum)
    district       VARCHAR(30)  NULL,
    created_at     DATETIME(6)  NOT NULL,
    updated_at     DATETIME(6)  NOT NULL,
    CONSTRAINT pk_wedding_details PRIMARY KEY (id),
    CONSTRAINT uk_wedding_details_couple UNIQUE (couple_user_id),
    CONSTRAINT fk_wedding_details_couple FOREIGN KEY (couple_user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
