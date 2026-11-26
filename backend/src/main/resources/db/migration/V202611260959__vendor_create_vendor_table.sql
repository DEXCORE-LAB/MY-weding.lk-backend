-- SMW-59: vendor business profile, one per VENDOR user.
-- Must match modules/vendor/entity/Vendor.java (Hibernate validates it at startup).
CREATE TABLE vendor (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    user_id       BIGINT        NOT NULL,
    category_id   BIGINT        NOT NULL,
    business_name VARCHAR(120)  NOT NULL,
    description   TEXT          NULL,
    district      VARCHAR(30)   NOT NULL,
    address       VARCHAR(255)  NULL,
    latitude      DECIMAL(9, 6) NULL,
    longitude     DECIMAL(9, 6) NULL,
    phone         VARCHAR(20)   NULL,
    email         VARCHAR(120)  NULL,
    website_url   VARCHAR(255)  NULL,
    facebook_url  VARCHAR(255)  NULL,
    instagram_url VARCHAR(255)  NULL,
    status        VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    created_at    DATETIME(6)   NOT NULL,
    updated_at    DATETIME(6)   NOT NULL,
    CONSTRAINT pk_vendor PRIMARY KEY (id),
    CONSTRAINT uk_vendor_user UNIQUE (user_id),
    CONSTRAINT fk_vendor_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_vendor_category FOREIGN KEY (category_id) REFERENCES vendor_category (id),
    INDEX idx_vendor_category (category_id),
    INDEX idx_vendor_district (district),
    INDEX idx_vendor_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
