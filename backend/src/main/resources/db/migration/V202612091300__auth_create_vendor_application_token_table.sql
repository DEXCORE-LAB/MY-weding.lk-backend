-- SMW-90: one-time token that lets a verified vendor submit the application form (SMW-96)
-- without logging in. Only a SHA-256 hash is stored, never the token itself.
-- Must match modules/auth/entity/VendorApplicationToken.java (Hibernate validates it at startup).
-- used_at is set when the application is submitted, or when a newer token / a re-apply replaces it.
CREATE TABLE vendor_application_token (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    user_id     BIGINT      NOT NULL,
    token_hash  VARCHAR(64) NOT NULL,
    expires_at  DATETIME(6) NOT NULL,
    used_at     DATETIME(6) NULL,
    created_at  DATETIME(6) NOT NULL,
    updated_at  DATETIME(6) NOT NULL,
    CONSTRAINT pk_vendor_application_token PRIMARY KEY (id),
    CONSTRAINT uk_vendor_application_token_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_vendor_application_token_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
